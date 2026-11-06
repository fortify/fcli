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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fortify.cli.aviator.config.IAviatorLogger;
import com.fortify.cli.common.json.JsonHelper;
import com.fortify.cli.common.rest.unirest.UnirestHelper;
import com.fortify.cli.common.rest.unirest.config.UnirestJsonHeaderConfigurer;
import com.fortify.cli.common.rest.unirest.config.UnirestUnexpectedHttpResponseConfigurer;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import kong.unirest.UnirestInstance;

/**
 * Pre-upload checks for Aviator prediction, Aviator status, and Analysis values.
 * One {@code includeall=true} response supplies assigned {@code CUSTOM} tags and built-in
 * {@code AVIATOR} tags. A missing tag uses the internal catalog to choose enable-Aviator
 * or prepare guidance.
 */
class AviatorSSCTagValidatorTest {

    private static final String VERSION_ID = "15";
    private static final String ANALYSIS_GUID = "87f2364f-dcd4-49e6-861d-f8d3f351686b";

    private TestSscServer server;
    private UnirestInstance unirest;

    @AfterEach
    void tearDown() {
        if (unirest != null) {
            unirest.close();
        }
        if (server != null) {
            server.close();
        }
    }

    @Test
    @DisplayName("assigned CUSTOM Aviator tags in the includeall response pass")
    void assignedCustomTagsDoNotWarn() throws IOException {
        server = new TestSscServer()
            .withTags(customTag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction"),
                customTag(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status"),
                customTag(AviatorSSCTagDefs.AVIATOR_SOURCE_FINGERPRINT_TAG.getGuid(), "Aviator source fingerprint"))
            .withCustomTagDetails(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(),
                tagDetails(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "PROCESSED_BY_AVIATOR",
                    "PROCESSED_BY_AVIATOR_WITH_REMEDIATION"));
        unirest = newUnirest(server);

        List<String> warnings = validate();

        assertTrue(warnings.isEmpty());
        assertTrue(server.includeAllRequests == 1);
        assertTrue(server.statusTagDetailsRequests == 1);
        assertTrue(server.plainRequests == 0);
        assertTrue(server.internalCatalogRequests == 0);
    }

    @Test
    @DisplayName("user-managed status tag missing the remediation value warns to prepare SSC")
    void userManagedStatusTagMissingRemediationValueWarns() throws IOException {
        String statusGuid = AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid();
        server = new TestSscServer()
            .withTags(
                customTag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction"),
                customTag(statusGuid, "Aviator status"))
            .withCustomTagDetails(statusGuid, tagDetails(statusGuid, "PROCESSED_BY_AVIATOR"));
        unirest = newUnirest(server);

        List<String> warnings = validate();

        assertTrue(warnings.stream().anyMatch(w -> w.contains("PROCESSED_BY_AVIATOR_WITH_REMEDIATION")));
        assertTrue(warnings.stream().anyMatch(w -> w.contains("fcli aviator ssc prepare")));
    }

    @Test
    @DisplayName("system-managed status tag missing the remediation value warns to configure SSC")
    void systemManagedStatusTagMissingRemediationValueWarns() throws IOException {
        ObjectNode statusTag = aviatorTag(
            AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status");
        ArrayNode values = statusTag.putArray("valueList");
        values.add(JsonHelper.getObjectMapper().createObjectNode().put("lookupValue", "PROCESSED_BY_AVIATOR"));
        server = new TestSscServer()
            .withTags(
                aviatorTag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction"),
                statusTag);
        unirest = newUnirest(server);

        List<String> warnings = validate();

        assertTrue(warnings.stream().anyMatch(w -> w.contains("PROCESSED_BY_AVIATOR_WITH_REMEDIATION")));
        assertTrue(warnings.stream().anyMatch(w -> w.contains("Configure the system-managed tag through SSC")));
        assertFalse(warnings.stream().anyMatch(w -> w.contains("fcli aviator ssc prepare")));
    }

    @Test
    @DisplayName("DAST validation does not warn about the SAST remediation status value")
    void dastValidationDoesNotWarnForMissingRemediationStatusValue() throws IOException {
        String statusGuid = AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid();
        server = new TestSscServer()
            .withTags(
                customTag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction"),
                customTag(statusGuid, "Aviator status"))
            .withCustomTagDetails(statusGuid, tagDetails(statusGuid, "PROCESSED_BY_AVIATOR"));
        unirest = newUnirest(server);

        List<String> warnings = validate(false);

        assertFalse(warnings.stream().anyMatch(w -> w.contains("PROCESSED_BY_AVIATOR_WITH_REMEDIATION")));
        assertEquals(0, server.statusTagDetailsRequests);
    }

    @Test
    @DisplayName("built-in AVIATOR tags in the includeall response do not warn")
    void builtInAviatorTagsDoNotWarn() throws IOException {
        server = new TestSscServer()
            .withTags(
                customTag(ANALYSIS_GUID, "Analysis"),
                aviatorTag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction"),
                aviatorTag(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status"),
                customTag(AviatorSSCTagDefs.AVIATOR_SOURCE_FINGERPRINT_TAG.getGuid(), "Aviator source fingerprint"));
        unirest = newUnirest(server);

        List<String> warnings = validate();

        assertTrue(warnings.isEmpty(), warnings.toString());
        assertTrue(server.includeAllRequests == 1);
        assertTrue(server.plainRequests == 0);
        assertTrue(server.internalCatalogRequests == 0);
    }

    @Test
    @DisplayName("system-managed status values are checked from the internal catalog")
    void systemManagedStatusValuesUseInternalCatalogWhenVersionTagOmitsValueList() throws IOException {
        server = new TestSscServer()
            .withTags(
                tag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction", "AVIATOR"),
                tag(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status", "AVIATOR"))
            .withBuiltInAviatorCatalog();
        unirest = newUnirest(server);

        List<String> warnings = validate();

        assertTrue(warnings.isEmpty(), warnings.toString());
        assertEquals(1, server.internalCatalogRequests);
    }

    @Test
    @DisplayName("missing system-managed status value in the internal catalog warns")
    void systemManagedStatusValueMissingFromInternalCatalogWarns() throws IOException {
        ObjectNode statusTag = tag(
            AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status", "AVIATOR");
        statusTag.putArray("valueList")
            .add(JsonHelper.getObjectMapper().createObjectNode().put("lookupValue", "PROCESSED_BY_AVIATOR"));
        server = new TestSscServer()
            .withTags(
                tag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction", "AVIATOR"),
                tag(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status", "AVIATOR"))
            .withInternalCatalog(
                tag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction", "AVIATOR"),
                statusTag);
        unirest = newUnirest(server);

        List<String> warnings = validate();

        assertTrue(warnings.stream().anyMatch(w -> w.contains("PROCESSED_BY_AVIATOR_WITH_REMEDIATION")));
        assertTrue(warnings.stream().anyMatch(w -> w.contains("Configure the system-managed tag through SSC")));
    }

    @Test
    @DisplayName("unavailable system-managed status value list warns and continues")
    void unavailableSystemManagedStatusValueListWarns() throws IOException {
        server = new TestSscServer()
            .withTags(
                tag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction", "AVIATOR"),
                tag(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status", "AVIATOR"))
            .withInternalCatalog(
                tag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction", "AVIATOR"),
                tag(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status", "AVIATOR"));
        unirest = newUnirest(server);

        List<String> warnings = validate();

        assertTrue(warnings.stream().anyMatch(w -> w.contains("Could not verify the value list for 'Aviator status'")));
        assertEquals(1, server.internalCatalogRequests);
    }

    @Test
    @DisplayName("SSC 26.2+ missing Aviator tags say to enable Aviator")
    void ssc26MissingAviatorTagsSayEnableAviator() throws IOException {
        server = new TestSscServer()
            .withBuiltInAviatorCatalog()
            .withTags(customTag(ANALYSIS_GUID, "Analysis"),
                customTag(AviatorSSCTagDefs.AVIATOR_SOURCE_FINGERPRINT_TAG.getGuid(), "Aviator source fingerprint"));
        unirest = newUnirest(server);

        List<String> warnings = validate();

        assertTrue(warnings.stream().anyMatch(w -> w.contains("Aviator prediction")));
        assertTrue(warnings.stream().anyMatch(w -> w.contains("Aviator status")));
        assertTrue(warnings.stream().allMatch(w -> w.contains("Enable Aviator in SSC")));
        assertFalse(warnings.stream().anyMatch(w -> w.contains("fcli aviator ssc prepare")));
        assertTrue(server.includeAllRequests == 1);
        assertTrue(server.plainRequests == 0);
    }

    @Test
    @DisplayName("internal catalog without Aviator tags keeps the prepare warning")
    void internalCatalogWithoutAviatorTagsKeepsPrepare() throws IOException {
        server = new TestSscServer()
            .withInternalCatalog(customTag(ANALYSIS_GUID, "Analysis"))
            .withTags(customTag(ANALYSIS_GUID, "Analysis"));
        unirest = newUnirest(server);

        List<String> warnings = validate();

        assertTrue(warnings.stream().anyMatch(w -> w.contains("Aviator prediction")));
        assertTrue(warnings.stream().anyMatch(w -> w.contains("Aviator status")));
        assertTrue(warnings.stream().allMatch(w -> w.contains("fcli aviator ssc prepare")));
        assertFalse(warnings.stream().anyMatch(w -> w.contains("Enable Aviator")));
        assertTrue(server.plainRequests == 0);
    }

    @Test
    @DisplayName("Analysis in the includeall response is accepted")
    void analysisTagInIncludeAllDoesNotWarn() throws IOException {
        server = new TestSscServer()
            .withTags(
                customTag(ANALYSIS_GUID, "Analysis"),
                aviatorTag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction"),
                aviatorTag(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status"),
                customTag(AviatorSSCTagDefs.AVIATOR_SOURCE_FINGERPRINT_TAG.getGuid(), "Aviator source fingerprint"));
        unirest = newUnirest(server);

        List<String> warnings = validate(ANALYSIS_GUID, Set.of("Not an Issue"));

        assertTrue(warnings.isEmpty(), warnings.toString());
        assertTrue(server.includeAllRequests == 1);
        assertTrue(server.plainRequests == 0);
    }

    @Test
    @DisplayName("missing Analysis tag warns while built-in Aviator tags pass")
    void missingAnalysisTagWarns() throws IOException {
        server = new TestSscServer()
            .withTags(
                aviatorTag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction"),
                aviatorTag(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status"));
        unirest = newUnirest(server);

        List<String> warnings = validate(ANALYSIS_GUID, Set.of("Not an Issue"));

        assertTrue(warnings.stream().anyMatch(w -> w.contains("Analysis tag")));
        assertFalse(warnings.stream().anyMatch(w -> w.contains("Aviator prediction")));
        assertFalse(warnings.stream().anyMatch(w -> w.contains("Aviator status")));
        assertTrue(server.plainRequests == 0);
    }

    @Test
    @DisplayName("missing source fingerprint tag warns with prepare guidance and nothing else")
    void missingSourceFingerprintTagWarns() throws IOException {
        server = new TestSscServer()
            .withTags(customTag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction"),
                customTag(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status"));
        unirest = newUnirest(server);

        List<String> warnings = validate();

        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("Aviator source fingerprint"));
        assertTrue(warnings.get(0).contains(AviatorSSCTagDefs.AVIATOR_SOURCE_FINGERPRINT_TAG.getGuid()));
        assertTrue(warnings.get(0).contains("fcli aviator ssc prepare"));
    }

    @Test
    @DisplayName("includeall failure reports that validation failed")
    void includeAllFailureReportsValidationFailed() throws IOException {
        server = new TestSscServer().failIncludeAll();
        unirest = newUnirest(server);

        List<String> warnings = validate();

        assertTrue(warnings.stream().anyMatch(w -> w.contains("Pre-upload tag validation failed")));
        assertFalse(warnings.stream().anyMatch(w -> w.contains("fcli aviator ssc prepare")));
        assertFalse(warnings.stream().anyMatch(w -> w.contains("Enable Aviator")));
        assertTrue(server.includeAllRequests == 1);
        assertTrue(server.plainRequests == 0);
    }

    private List<String> validate() {
        return validate(null, Set.of());
    }

    private List<String> validate(String analysisTagId, Set<String> analysisTagValues) {
        return validate(true, analysisTagId, analysisTagValues);
    }

    private List<String> validate(boolean validateSastStatusValues) {
        return validate(validateSastStatusValues, null, Set.of());
    }

    private List<String> validate(boolean validateSastStatusValues, String analysisTagId,
            Set<String> analysisTagValues) {
        CollectingLogger logger = new CollectingLogger();
        List<String> warnings = AviatorSSCTagValidator.validatePreUpload(
            unirest, VERSION_ID, analysisTagId, analysisTagValues, validateSastStatusValues, logger);
        assertEquals(warnings, logger.warnings);
        return warnings;
    }

    private static UnirestInstance newUnirest(TestSscServer server) {
        return UnirestHelper.createUnirestInstance(unirest -> {
            UnirestJsonHeaderConfigurer.configure(unirest);
            UnirestUnexpectedHttpResponseConfigurer.configure(unirest);
            unirest.config().defaultBaseUrl(server.getBaseUrl());
        });
    }

    private static ObjectNode customTag(String guid, String name) {
        return tag(guid, name, "CUSTOM");
    }

    private static ObjectNode aviatorTag(String guid, String name) {
        ObjectNode result = tag(guid, name, "AVIATOR");
        if (AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid().equalsIgnoreCase(guid)) {
            ArrayNode values = result.putArray("valueList");
            values.add(JsonHelper.getObjectMapper().createObjectNode().put("lookupValue", "PROCESSED_BY_AVIATOR"));
            values.add(JsonHelper.getObjectMapper().createObjectNode()
                .put("lookupValue", "PROCESSED_BY_AVIATOR_WITH_REMEDIATION"));
        }
        return result;
    }

    private static ObjectNode tag(String guid, String name, String customTagType) {
        return JsonHelper.getObjectMapper().createObjectNode()
            .put("id", guid)
            .put("guid", guid)
            .put("name", name)
            .put("customTagType", customTagType);
    }

    private static ObjectNode tagDetails(String id, String... values) {
        ObjectNode details = JsonHelper.getObjectMapper().createObjectNode()
            .put("id", id)
            .put("name", "Aviator status")
            .put("guid", AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid())
            .put("customTagType", "CUSTOM")
            .put("valueType", "LIST");
        ArrayNode valueList = details.putArray("valueList");
        for (String value : values) {
            valueList.add(JsonHelper.getObjectMapper().createObjectNode().put("lookupValue", value));
        }
        return details;
    }

    private static final class CollectingLogger implements IAviatorLogger {
        private final List<String> warnings = new ArrayList<>();

        @Override public void progress(String format, Object... args) {}
        @Override public void info(String format, Object... args) {}
        @Override public void warn(String format, Object... args) {
            warnings.add(String.format(format, args));
        }
        @Override public void error(String format, Object... args) {}
    }

    private static final class TestSscServer implements AutoCloseable {
        private final HttpServer server;
        private final ArrayNode tags = JsonHelper.getObjectMapper().createArrayNode();
        private final ArrayNode internalCatalog = JsonHelper.getObjectMapper().createArrayNode();
        private final java.util.Map<String, ObjectNode> customTagDetails = new java.util.HashMap<>();
        private boolean failIncludeAll;
        private boolean internalCatalogPresent;
        private int includeAllRequests;
        private int plainRequests;
        private int internalCatalogRequests;
        private int statusTagDetailsRequests;

        private TestSscServer() throws IOException {
            this.server = HttpServer.create(new InetSocketAddress(0), 0);
            server.createContext("/api/v1/projectVersions/" + VERSION_ID + "/customTags", this::handleCustomTags);
            server.createContext("/api/v1/internalCustomTags", this::handleInternalCustomTags);
            server.createContext("/api/v1/customTags/", this::handleCustomTagDetails);
            server.start();
        }

        private TestSscServer withBuiltInAviatorCatalog() {
            return withInternalCatalog(
                aviatorTag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction"),
                aviatorTag(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status"));
        }

        private TestSscServer withInternalCatalog(ObjectNode... tags) {
            this.internalCatalogPresent = true;
            internalCatalog.removeAll();
            for (ObjectNode tag : tags) {
                internalCatalog.add(tag);
            }
            return this;
        }

        private String getBaseUrl() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        private TestSscServer withTags(ObjectNode... versionTags) {
            tags.removeAll();
            for (ObjectNode tag : versionTags) {
                tags.add(tag);
            }
            return this;
        }

        private TestSscServer withCustomTagDetails(String id, ObjectNode details) {
            customTagDetails.put(id, details);
            return this;
        }

        private TestSscServer failIncludeAll() {
            this.failIncludeAll = true;
            return this;
        }

        private void handleInternalCustomTags(HttpExchange exchange) throws IOException {
            internalCatalogRequests++;
            if (!internalCatalogPresent) {
                byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(404, body.length);
                try (OutputStream outputStream = exchange.getResponseBody()) {
                    outputStream.write(body);
                }
                return;
            }
            writeJson(exchange, internalCatalog);
        }

        private void handleCustomTags(HttpExchange exchange) throws IOException {
            String query = exchange.getRequestURI().getRawQuery();
            boolean includeAllRequest = query != null && query.contains("includeall=true");
            if (includeAllRequest) {
                includeAllRequests++;
                if (failIncludeAll) {
                    byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(500, body.length);
                    try (OutputStream outputStream = exchange.getResponseBody()) {
                        outputStream.write(body);
                    }
                    return;
                }
                writeJson(exchange, tags);
                return;
            }
            plainRequests++;
            writeJson(exchange, JsonHelper.getObjectMapper().createArrayNode());
        }

        private void handleCustomTagDetails(HttpExchange exchange) throws IOException {
            statusTagDetailsRequests++;
            String id = exchange.getRequestURI().getPath().substring("/api/v1/customTags/".length());
            ObjectNode details = customTagDetails.get(id);
            if (details == null) {
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
                return;
            }
            writeJson(exchange, details);
        }

        private void writeJson(HttpExchange exchange, JsonNode data) throws IOException {
            ObjectNode wrapper = JsonHelper.getObjectMapper().createObjectNode();
            wrapper.set("data", data);
            byte[] response = JsonHelper.getObjectMapper()
                .writeValueAsString(wrapper)
                .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream outputStream = exchange.getResponseBody()) {
                outputStream.write(response);
            }
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
