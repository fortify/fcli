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
package com.fortify.cli.common.ci.bitbucket;

import java.util.function.Function;

import com.fasterxml.jackson.databind.JsonNode;
import com.formkiq.graalvm.annotations.Reflectable;
import com.fortify.cli.common.ci.bitbucket.BitbucketDcPagingHelper.PagedItemAction;
import com.fortify.cli.common.util.Break;

import kong.unirest.UnirestInstance;
import lombok.RequiredArgsConstructor;

/**
 * Bitbucket Data Center (formerly Bitbucket Server/Stash) REST API helper,
 * providing read-only access to projects, repositories, branches and commits
 * through the {@code /rest/api/1.0} API. The configured base URL should point
 * to the Bitbucket Data Center root URL (including context path, if any),
 * for example {@code https://bitbucket.example.com}.
 *
 * <p>Usage examples:
 * <pre>{@code
 * restHelper.processProjects(project -> ...);
 * restHelper.project("PROJ").processRepositories(repo -> ...);
 * var repo = restHelper.repository("PROJ", "my-repo");
 * repo.processBranches(branch -> ...);
 * repo.processCommits("refs/heads/main", commit -> ...);
 * }</pre>
 */
@Reflectable
@RequiredArgsConstructor
public class BitbucketDcRestHelper {
    private static final String API_PATH = "/rest/api/1.0";
    private static final int PAGE_SIZE = 100;
    private final BitbucketUnirestInstanceSupplier unirestInstanceSupplier;

    /**
     * Process all projects accessible by the configured credentials.
     * Note that personal projects (~username) are not included.
     *
     * @param processor Function that returns Break.TRUE to stop processing
     */
    public void processProjects(Function<JsonNode, Break> processor) {
        var unirest = getUnirest();
        var request = unirest.get(API_PATH + "/projects")
            .queryString("limit", PAGE_SIZE);
        BitbucketDcPagingHelper.processPagedItems(unirest, request, processor);
    }

    /**
     * Create a project-scoped API client.
     *
     * @param projectKey Project key, or ~username for personal repositories
     */
    public BitbucketDcProject project(String projectKey) {
        return new BitbucketDcProject(getUnirest(), projectKey);
    }

    /**
     * Create a repository-scoped API client.
     *
     * @param projectKey Project key, or ~username for personal repositories
     * @param repoSlug Repository slug
     */
    public BitbucketDcRepository repository(String projectKey, String repoSlug) {
        return new BitbucketDcRepository(getUnirest(), projectKey, repoSlug);
    }

    private UnirestInstance getUnirest() {
        return unirestInstanceSupplier.getUnirestInstance();
    }

    /**
     * Project-scoped Bitbucket Data Center REST API operations.
     */
    @Reflectable
    @RequiredArgsConstructor
    public static final class BitbucketDcProject {
        private final UnirestInstance unirest;
        private final String projectKey;

        /**
         * Process all repositories in this project.
         *
         * @param processor Function that returns Break.TRUE to stop processing
         */
        public void processRepositories(Function<JsonNode, Break> processor) {
            var request = unirest.get(API_PATH + "/projects/{projectKey}/repos")
                .routeParam("projectKey", projectKey)
                .queryString("limit", PAGE_SIZE);
            BitbucketDcPagingHelper.processPagedItems(unirest, request, processor);
        }
    }

    /**
     * Repository-scoped Bitbucket Data Center REST API operations.
     */
    @Reflectable
    @RequiredArgsConstructor
    public static final class BitbucketDcRepository {
        private final UnirestInstance unirest;
        private final String projectKey;
        private final String repoSlug;

        /**
         * Process all branches in this repository. Each branch object contains
         * (amongst others) {@code id} (full ref name), {@code displayId} (short
         * branch name) and {@code latestCommit} (commit id).
         *
         * @param processor Function that returns Break.TRUE to stop processing
         */
        public void processBranches(Function<JsonNode, Break> processor) {
            var request = unirest.get(API_PATH + "/projects/{projectKey}/repos/{repoSlug}/branches")
                .routeParam("projectKey", projectKey)
                .routeParam("repoSlug", repoSlug)
                .queryString("limit", PAGE_SIZE);
            BitbucketDcPagingHelper.processPagedItems(unirest, request, processor);
        }

        /**
         * Process commits reachable from the given ref, in the order returned
         * by Bitbucket (newest first). Bitbucket Data Center doesn't support
         * date-based filtering, so callers are responsible for filtering on
         * commit dates and for stopping iteration once older commits are reached.
         * As commit dates aren't strictly ordered, the processor may return
         * {@link PagedItemAction#STOP_AFTER_PAGE} to process the remaining commits
         * on the current (already loaded) page without loading any further pages.
         *
         * @param untilRef Ref (branch id or commit id) to list commits for
         * @param processor Function that returns the {@link PagedItemAction} to take
         */
        public void processCommits(String untilRef, Function<JsonNode, PagedItemAction> processor) {
            var request = unirest.get(API_PATH + "/projects/{projectKey}/repos/{repoSlug}/commits")
                .routeParam("projectKey", projectKey)
                .routeParam("repoSlug", repoSlug)
                .queryString("until", untilRef)
                .queryString("limit", PAGE_SIZE);
            BitbucketDcPagingHelper.processPagedItemsWithPageControl(unirest, request, processor);
        }
    }
}
