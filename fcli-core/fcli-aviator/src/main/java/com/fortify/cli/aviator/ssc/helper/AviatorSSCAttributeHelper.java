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
package com.fortify.cli.aviator.ssc.helper;

import java.time.Instant;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fortify.cli.aviator.ssc.helper.AviatorSSCAttributeDefinitions.AttributeDefinition;
import com.fortify.cli.common.exception.FcliSimpleException;
import com.fortify.cli.common.json.JSONDateTimeConverter;
import com.fortify.cli.common.json.JsonHelper;
import com.fortify.cli.common.rest.unirest.UnexpectedHttpResponseException;
import com.fortify.cli.ssc._common.rest.ssc.SSCUrls;
import com.fortify.cli.ssc.attribute.helper.SSCAttributeUpdateBuilder;

import kong.unirest.UnirestException;
import kong.unirest.UnirestInstance;
import lombok.RequiredArgsConstructor;

/**
 * Manages SSC application-version attributes used by Aviator workflows.
 *
 * <p>The attribute definition is created by {@code aviator ssc prepare} (admin-only).
 * The attribute value is written per application version by
 * {@code aviator ssc correlate-sast-dast} and {@code aviator ssc audit-dast} (non-admin).
 *
 * <p>This is distinct from the generic SSC attribute helpers in the SSC module
 * ({@code SSCAttributeHelper}, {@code SSCAttributeDefinitionHelper}) which
 * handle reading/updating existing attributes. This class also handles
 * <em>creating</em> attribute definitions specific to Aviator workflows.
 */
@RequiredArgsConstructor
public class AviatorSSCAttributeHelper {

    private static final Logger LOG = LoggerFactory.getLogger(AviatorSSCAttributeHelper.class);
    private final UnirestInstance unirest;
    private final AttributeDefinition attrDef;

    /**
     * Ensures the attribute definition exists on the SSC instance.
     * Called by {@code aviator ssc prepare} which requires admin privileges.
     *
     * <ul>
     *   <li>If already present (matched by name): logs VERIFIED and returns.
     *   <li>If absent: creates it via {@code POST /api/v1/attributeDefinitions}.
     * </ul>
     *
     * @param result sink for user-visible status entries
     */
    public void synchronize(AviatorSSCPrepareHelper.PrepareResult result) {
        try {
            LOG.debug("Searching for SSC attribute definition '{}'", attrDef.name());
            if (findDefinition() != null) {
                LOG.info("Attribute definition '{}' is already present.", attrDef.name());
                result.addEntry("Attribute Definition", "VERIFIED",
                    "'" + attrDef.name() + "' is already present on this SSC instance.");
            } else {
                createDefinition();
                LOG.info("Attribute definition '{}' created successfully.", attrDef.name());
                result.addEntry("Attribute Definition", "CREATED",
                    "Attribute definition '" + attrDef.name() + "' created successfully.");
            }
        } catch (UnexpectedHttpResponseException | FcliSimpleException e) {
            LOG.error("Error synchronizing attribute definition '{}': {}", attrDef.name(), e.getMessage());
            result.addEntry("Attribute Definition", "WARNING",
                "Failed to synchronize attribute definition '" + attrDef.name() + "': " + e.getMessage()
                    + ". Run 'fcli aviator ssc prepare' with admin privileges to create it.");
        }
    }

    /** Writes the current UTC timestamp to the {@code last_correlation} attribute. */
    public static void writeLastCorrelationTimestamp(UnirestInstance unirest, String versionId) {
        writeTimestamp(unirest, versionId, AviatorSSCAttributeDefinitions.LAST_CORRELATION_ATTR);
    }

    /**
     * Returns whether the {@code last_correlation} value is not older than the given artifact
     * upload date, that is, whether the run that produced the artifact finished without failures.
     * A run with failed requests leaves {@code last_correlation} unchanged, so this returns
     * {@code false} and the next run retries the failed work.
     *
     * <p>Returns {@code true} when this cannot be determined (attribute definition missing,
     * SSC request failed, unparseable dates), so callers keep the artifact-based check alone.
     */
    public static boolean isLastCorrelationOnOrAfter(UnirestInstance unirest, String versionId, String artifactUploadDate) {
        var attrDef = AviatorSSCAttributeDefinitions.LAST_CORRELATION_ATTR;
        try {
            JsonNode definition = new AviatorSSCAttributeHelper(unirest, attrDef).findDefinition();
            if (definition == null) {
                LOG.debug("Attribute definition '{}' not found; relying on artifact check only", attrDef.name());
                return true;
            }
            String value = readAttributeValue(unirest, versionId, definition.path("id").asText());
            if (value == null || value.isBlank()) {
                LOG.info("No {} value on app version {}; the previous correlation did not finish cleanly", attrDef.name(), versionId);
                return false;
            }
            Instant lastCorrelation = Instant.parse(value.trim());
            Instant uploaded = new JSONDateTimeConverter().parseZonedDateTime(artifactUploadDate).toInstant();
            return !lastCorrelation.isBefore(uploaded);
        } catch (RuntimeException e) {
            LOG.warn("Could not compare {} with artifact upload date {}; relying on artifact check only: {}",
                attrDef.name(), artifactUploadDate, e.getMessage());
            return true;
        }
    }

    private static String readAttributeValue(UnirestInstance unirest, String versionId, String attributeDefinitionId) {
        JsonNode data = unirest.get(SSCUrls.PROJECT_VERSION_ATTRIBUTES(versionId))
            .asObject(JsonNode.class).getBody().get("data");
        if (data == null || !data.isArray()) return null;
        return JsonHelper.stream((ArrayNode) data)
            .filter(n -> attributeDefinitionId.equals(n.path("attributeDefinitionId").asText()))
            .map(n -> n.path("value"))
            .filter(v -> !v.isMissingNode() && !v.isNull())
            .map(JsonNode::asText)
            .findFirst().orElse(null);
    }

    /**
     * Writes the current UTC timestamp to the {@code last_dast_audit} attribute.
     * Same value shape as {@link #writeLastCorrelationTimestamp}: {@code Instant.now()}.
     */
    public static void writeLastDastAuditTimestamp(UnirestInstance unirest, String versionId) {
        writeTimestamp(unirest, versionId, AviatorSSCAttributeDefinitions.LAST_DAST_AUDIT_ATTR);
    }

    /**
     * Writes the current UTC timestamp to the {@code last_sast_audit} attribute.
     * Same value shape as {@link #writeLastCorrelationTimestamp}: {@code Instant.now()}.
     */
    public static void writeLastSastAuditTimestamp(UnirestInstance unirest, String versionId) {
        writeTimestamp(unirest, versionId, AviatorSSCAttributeDefinitions.LAST_SAST_AUDIT_ATTR);
    }

    /**
     * Writes the current UTC timestamp to the given attribute on the application version.
     *
     * <p>A rejected update is logged and swallowed so the completed audit or correlation
     * stays successful and bulk selection can retry the version.
     */
    private static void writeTimestamp(
            UnirestInstance unirest, String versionId, AttributeDefinition attributeDefinition) {
        String timestamp = Instant.now().toString();
        LOG.debug("Writing {} timestamp to app version {}", attributeDefinition.name(), versionId);
        try {
            new SSCAttributeUpdateBuilder(unirest)
                .add(Map.of(attributeDefinition.category() + ":" + attributeDefinition.name(), timestamp))
                .buildRequest(versionId)
                .asObject(JsonNode.class);
            LOG.info("{} timestamp written to app version {}", attributeDefinition.name(), versionId);
        } catch (FcliSimpleException | UnirestException e) {
            LOG.warn("WARN: Could not write {} timestamp; the audit result remains successful but bulk selection may retry this version. "
                    + "Run 'fcli aviator ssc prepare' if the attribute definition is missing.", attributeDefinition.name(), e);
        }
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    /**
     * Returns the attribute definition node matched by name, or {@code null} if absent.
     */
    private JsonNode findDefinition() {
        JsonNode responseBody = unirest.get(SSCUrls.ATTRIBUTE_DEFINITIONS + "?limit=-1")
            .asObject(JsonNode.class).getBody();
        JsonNode data = responseBody.get("data");
        if (data == null || !data.isArray()) return null;
        return JsonHelper.stream((ArrayNode) data)
            .filter(n -> attrDef.name().equals(n.path("name").asText())
                && attrDef.category().equals(n.path("category").asText())
                && attrDef.type().equals(n.path("type").asText()))
            .findFirst().orElse(null);
    }

    /** Creates the attribute definition via {@code POST /api/v1/attributeDefinitions}. */
    private void createDefinition() {
        ObjectNode payload = buildCreatePayload();
        LOG.debug("Creating attribute definition '{}': {}", attrDef.name(), payload.toPrettyString());
        unirest.post(SSCUrls.ATTRIBUTE_DEFINITIONS)
            .body(payload)
            .asObject(JsonNode.class)
            .getBody();
    }

    private ObjectNode buildCreatePayload() {
        ObjectNode node = JsonHelper.getObjectMapper().createObjectNode();
        node.put("name",          attrDef.name());
        node.put("description",   attrDef.description());
        node.put("category",      attrDef.category());
        node.put("type",          attrDef.type());
        node.put("appEntityType", "PROJECT_VERSION");
        return node;
    }
}
