/*
 * Copyright 2021-2026 Open Text.
 *
 * The only warranties for products and services of Open Text
 * and its affiliates and licensors ("Open Text") are as may
 * be set forth in the express warranty statements accompanying
 * such products and services. Nothing herein should be construed
 * as constituting an additional warranty. Open Text shall not be
 * liable for technical or editorial errors or omissions contained
 * herein. The information contained herein is subject to change
 * without notice.
 */
package com.fortify.cli.common.cli.util;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.fortify.cli.common.crypto.helper.EncryptionHelper;
import com.fortify.cli.common.log.LogMaskContext;
import com.fortify.cli.common.rest.unirest.UnirestContext;
import com.fortify.cli.common.util.EnvHelper;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Per-invocation execution frame holding the three components of execution state:
 *
 * <ul>
 *   <li><b>{@link UnirestContext}</b> — always fresh for every external entry point (plain CLI
 *       command, MCP tool call, RPC method call). A fresh context ensures that Unirest
 *       connection pools created in one invocation are shut down before the next one begins,
 *       so that any session changes made between invocations (login/logout, credential rotation,
 *       URL change) are always picked up rather than silently reused from a stale connection.
 *       Inner sub-commands executed via {@code run.fcli} reuse the parent's UnirestContext
 *       because they run within the same execution frame.</li>
 *
 *   <li><b>{@link FcliActionState}</b> — holds {@code global.*} action variables. Isolation
 *       rules vary by call site:
 *       <ul>
 *         <li>Each external CLI invocation and each top-level MCP/RPC tool call starts with a
 *             fresh {@code FcliActionState}, so {@code global.*} variables never leak between
 *             independent calls.</li>
         *         <li>Imported functions in MCP stdio / RPC stdio share the same {@code FcliActionState}
 *             across all calls within the lifetime of the same server instance, so that one function
 *             can set a variable that a later function call reads back.</li>
 *         <li>Imported functions in the MCP HTTP server use a per-credentials-hash
 *             {@code FcliActionState} stored in the per-auth-scope {@link FcliIsolationScope},
 *             so {@code global.*} variables persist across calls from the same authenticated
 *             identity but are isolated from other users.</li>
 *         <li>Inner action invocations triggered via {@code run.fcli} inherit the parent frame's
 *             {@code FcliActionState}, giving them read/write access to the same
 *             {@code global.*} map as their caller.</li>
 *       </ul></li>
 *
 *   <li><b>{@link FcliIsolationScope}</b> — groups related invocations that share the same
 *       auth/session boundary. See {@link FcliIsolationScope} for details.
 * </ul>
 *
 * <p>The context also holds environment variable overrides that apply to the command that is
 * currently being executed within this frame, like overrides defined through {@code run.fcli::env}.
 * These overrides are consulted by {@link com.fortify.cli.common.util.EnvHelper#scopedEnv(String)} and
 * passed to tool subprocesses, and are copied to child frames created through {@link #createChild()}.</p>
 *
 * <p>The preferred way to manage context lifetime is through
 * {@link FcliExecutionContextHolder#push} / {@link FcliExecutionContextHolder#pushNew},
 * which return a {@link FcliExecutionContextHolder.ContextFrame} that can be used with
 * try-with-resources. Closing the frame pops the context from the stack and calls
 * {@link #close()}, which shuts down the owned {@link UnirestContext}.</p>
 */
public final class FcliExecutionContext implements AutoCloseable {
    @Getter private final FcliIsolationScope isolationScope;
    @Getter private final FcliActionState actionState;
    @Getter private final LogMaskContext logMaskContext;
    @Getter private final UnirestContext unirestContext = new UnirestContext();
    // Ephemeral encryption state; shared with children created through createCleanupChild()
    private final EncryptionState encryptionState;
    // Environment variable overrides; a null value indicates that the environment variable is removed
    private volatile Map<String, String> envOverrides = Map.of();

    public FcliExecutionContext() {
        this(new FcliIsolationScope(), new FcliActionState(), new LogMaskContext());
    }

    public FcliExecutionContext(FcliIsolationScope isolationScope, FcliActionState actionState) {
        this(isolationScope, actionState, new LogMaskContext());
    }

    public FcliExecutionContext(FcliIsolationScope isolationScope, FcliActionState actionState, LogMaskContext logMaskContext) {
        this(isolationScope, actionState, logMaskContext, new EncryptionState());
    }

    private FcliExecutionContext(FcliIsolationScope isolationScope, FcliActionState actionState, LogMaskContext logMaskContext, EncryptionState encryptionState) {
        this.isolationScope = Objects.requireNonNull(isolationScope, "isolationScope");
        this.actionState = Objects.requireNonNull(actionState, "actionState");
        this.logMaskContext = Objects.requireNonNull(logMaskContext, "logMaskContext");
        this.encryptionState = encryptionState;
    }

    /**
     * Create a child execution frame that inherits the current isolation scope but
     * starts with a <em>fresh</em> {@link FcliActionState}.
     *
     * <p>Used when the child must share the same auth/session boundary as its parent
     * (e.g. worker threads in {@code MCPJobManager} and {@code AsyncJobManager}) but
     * must not see or mutate the parent's {@code global.*} action variables.</p>
     *
     * <p>The child copies the env overrides that are active when this method is called.
     * Callers that create the child later on another thread should capture
     * {@link #getEnvOverrides()} when submitting the work, and apply them to the child
     * through {@link #setEnvOverrides(Map)}.</p>
     */
    public FcliExecutionContext createChild() {
        return createChild(new EncryptionState());
    }

    /**
     * Like {@link #createChild()}, but the child also shares this context's {@link FcliActionState}
     * and ephemeral encryption state, so cleanup sees the same {@code global.*} action variables
     * as normal processing, and can read and update data (like session descriptors) that was saved
     * using ephemeral encryption within this context. The child still has its own
     * {@link UnirestContext}. Used for cleanup on behalf of this context, like session logout from
     * shutdown hooks.
     */
    public FcliExecutionContext createCleanupChild() {
        return createChild(actionState, encryptionState);
    }

    private FcliExecutionContext createChild(EncryptionState childEncryptionState) {
        return createChild(new FcliActionState(), childEncryptionState);
    }

    private FcliExecutionContext createChild(FcliActionState childActionState, EncryptionState childEncryptionState) {
        var child = new FcliExecutionContext(isolationScope, childActionState, logMaskContext, childEncryptionState);
        child.envOverrides = envOverrides;
        return child;
    }

    /**
     * Return the current environment variable overrides. Keys are environment variable names; a
     * {@code null} value indicates that the environment variable should be treated as not set.
     */
    public Map<String, String> getEnvOverrides() {
        return envOverrides;
    }

    /**
     * Add the given environment variable overrides on top of the current overrides, until the
     * returned scope is closed. A {@code null} value indicates that the environment variable
     * should be treated as not set. Scopes must be closed in reverse order of creation.
     */
    public EnvOverridesScope addEnvOverrides(Map<String, String> overrides) {
        if ( overrides==null || overrides.isEmpty() ) { return setEnvOverrides(envOverrides); }
        var merged = EnvHelper.newEnvVarMap();
        merged.putAll(envOverrides);
        // Remove before putting, as the case-insensitive map would otherwise retain the outer
        // override's name spelling, which is the name applied to subprocess environments
        overrides.forEach((name, value)->{ merged.remove(name); merged.put(name, value); });
        return setEnvOverrides(merged);
    }

    /**
     * Replace the current environment variable overrides with the given overrides, until the
     * returned scope is closed. Scopes must be closed in reverse order of creation.
     */
    public EnvOverridesScope setEnvOverrides(Map<String, String> overrides) {
        var scope = new EnvOverridesScope(this, envOverrides);
        if ( overrides==null || overrides.isEmpty() ) {
            envOverrides = Map.of();
        } else {
            var copy = EnvHelper.newEnvVarMap();
            copy.putAll(overrides);
            envOverrides = Collections.unmodifiableMap(copy);
        }
        return scope;
    }

    /** Restores the previous environment variable overrides when closed. */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class EnvOverridesScope implements AutoCloseable {
        private final FcliExecutionContext context;
        private final Map<String, String> previous;
        @Override public void close() { context.envOverrides = previous; }
    }

    /**
     * Releases resources held by this execution context, specifically shutting down
     * all cached {@link UnirestContext} connections. Should be called by the entry
     * point that pushed this context once execution is complete.
     */
    @Override
    public void close() {
        unirestContext.close();
    }

    public String info() {
        return String.format("FcliExecutionContext@%s(%d) isolationScope@%s actionState@%s actionGlobalValues@%s(%d) unirestContext@%s(%s) transientSessions=%d authScope=%s",
                Integer.toHexString(System.identityHashCode(this)),
                FcliExecutionContextHolder.stackDepth(),
                Integer.toHexString(System.identityHashCode(isolationScope)),
                Integer.toHexString(System.identityHashCode(actionState)),
                Integer.toHexString(System.identityHashCode(actionState.getGlobalActionValues())),
                actionState.getGlobalActionValues().size(),
                Integer.toHexString(System.identityHashCode(unirestContext)),
                unirestContext.getCachedInstanceCount(),
                isolationScope.getTransientSessionDescriptors().size(),
                isolationScope.getMcpRequestAuthScopeKey() != null ? "set" : "unset");
    }

    /**
     * Enable ephemeral encryption for this execution. If already enabled, this is a no-op.
     * Generates a secure random password and configures an EncryptionHelper instance for this context.
     * @return true if ephemeral encryption is enabled (either already or newly)
     */
    public boolean enableEphemeralEncryption() {
        var state = encryptionState;
        if ( state.helper!=EncryptionHelper.DEFAULT ) { return true; }
        synchronized(state) {
            if ( state.helper!=EncryptionHelper.DEFAULT ) { return true; }
            var rnd = new byte[32];
            new SecureRandom().nextBytes(rnd);
            String pwd = Base64.getUrlEncoder().withoutPadding().encodeToString(rnd);
            state.helper = new EncryptionHelper(pwd);
        }
        return true;
    }

    public boolean isEphemeralEncryptionEnabled() { return encryptionState.helper!=EncryptionHelper.DEFAULT; }
    public EncryptionHelper getEncryptionHelper() { return encryptionState.helper; }

    public void registerEphemeralEncryptedFile(Path absolutePath) { if ( absolutePath!=null ) { encryptionState.files.add(absolutePath); } }
    public boolean isEphemeralEncryptedFile(Path absolutePath) { return absolutePath!=null && encryptionState.files.contains(absolutePath); }

    /**
     * Save encrypted contents to the given absolute path using the appropriate EncryptionHelper for this context.
     * If ephemeral encryption is enabled for this context, the file will be registered as ephemeral-encrypted.
     */
    public void saveEncrypted(Path absolutePath, String plainContents) {
        // Use the context's configured helper (either DEFAULT or ephemeral instance)
        getEncryptionHelper().save(plainContents, absolutePath);
        if ( isEphemeralEncryptionEnabled() ) { registerEphemeralEncryptedFile(absolutePath); }
    }

    /**
     * Read and decrypt the contents of the given absolute path using the appropriate EncryptionHelper for this path.
     */
    public String readEncrypted(Path absolutePath) {
        if ( absolutePath==null ) { return null; }
        var helper = isEphemeralEncryptedFile(absolutePath) ? getEncryptionHelper() : EncryptionHelper.DEFAULT;
        return helper.read(absolutePath);
    }

    /** Ephemeral encryption helper and the files that were saved using it. */
    private static final class EncryptionState {
        // Encryption helper used for encrypt/decrypt in this execution. Default to global DEFAULT.
        private volatile EncryptionHelper helper = EncryptionHelper.DEFAULT;
        // Set of absolute file paths that were saved using ephemeral encryption during this execution
        private final Set<Path> files = ConcurrentHashMap.newKeySet();
    }
}
