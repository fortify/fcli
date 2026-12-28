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
import static org.junit.jupiter.api.Assertions.assertThrows;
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

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fortify.cli.aviator._common.exception.AviatorSimpleException;
import com.fortify.cli.aviator.config.IAviatorLogger;
import com.fortify.cli.aviator.config.TagMappingConfig;
import com.fortify.cli.aviator.util.ResourceUtil;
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
    private static final String CUSTOM_PRIMARY_GUID = "eff11785-369a-4b8f-9c6a-eb1e388c17b1";

    private TestSscServer server;
    private UnirestInstance unirest;

    @Test
    void olderVersionMasterAttrGuidRequiresAnAssignedConsistentTag() throws Exception {
        server = new TestSscServer().withTags(customTag(CUSTOM_PRIMARY_GUID, "Renamed primary"));
        server.server.createContext("/api/v1/projectVersions/" + VERSION_ID, exchange -> {
            byte[] response = ("{\"data\":{\"masterAttrGuid\":\"" + CUSTOM_PRIMARY_GUID + "\"}}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (var output = exchange.getResponseBody()) { output.write(response); }
        });
        unirest = newUnirest(server);
        assertEquals(CUSTOM_PRIMARY_GUID, requirePrimaryTag());
        server.withTags(customTag(CUSTOM_PRIMARY_GUID, "Renamed primary").put("primaryTag", false));
        assertThrows(AviatorSimpleException.class, this::requirePrimaryTag);
        server.withTags(customTag(ANALYSIS_GUID, "Analysis"));
        assertThrows(AviatorSimpleException.class, this::requirePrimaryTag);
    }

    @Test
    void explicitlyMappedTextTagDoesNotNeedDefaultAnalysisValues() throws Exception {
        server = new TestSscServer().withTags(
                customTag(CUSTOM_PRIMARY_GUID, "Do Not Set").put("primaryTag", true),
                customTag(ANALYSIS_GUID, "Developer Status").put("valueType", "TEXT"));
        unirest = newUnirest(server);
        requireValidSastOutput(ANALYSIS_GUID, Set.of("Custom result"));
    }

    @Test
    void resolvesVersionPrimaryRegardlessOfRenamedOrDeletedAnalysis() throws Exception {
        server = new TestSscServer().withTags(
                customTag(CUSTOM_PRIMARY_GUID, "Do Not Set").put("primaryTag", true),
                customTag(ANALYSIS_GUID, "Developer Status").put("primaryTag", false));
        unirest = newUnirest(server);
        assertEquals(CUSTOM_PRIMARY_GUID, requirePrimaryTag());
        server.withTags(customTag(CUSTOM_PRIMARY_GUID, "Renamed primary").put("primaryTag", true));
        assertEquals(CUSTOM_PRIMARY_GUID, requirePrimaryTag());
    }

    @Test
    void stopsForMissingAmbiguousInvalidOrUnavailableVersionPrimary() throws Exception {
        server = new TestSscServer();
        unirest = newUnirest(server);
        assertThrows(AviatorSimpleException.class, this::requirePrimaryTag);
        server.withTags(customTag(ANALYSIS_GUID, "Analysis").put("primaryTag", true),
                customTag(CUSTOM_PRIMARY_GUID, "Custom").put("primaryTag", true));
        assertThrows(AviatorSimpleException.class, this::requirePrimaryTag);
        server.withTags(customTag("invalid", "Analysis").put("primaryTag", true));
        assertThrows(AviatorSimpleException.class, this::requirePrimaryTag);
        assertThrows(AviatorSimpleException.class, () -> AviatorSSCTagValidator.requirePrimaryTag(unirest, VERSION_ID, null));
    }

    @Test
    void noneMappingSkipsOutputTagChecksButDefaultMappingStillFails() throws Exception {
        server = new TestSscServer().withTags(customTag(CUSTOM_PRIMARY_GUID, "Do Not Set").put("primaryTag", true));
        unirest = newUnirest(server);
        ArrayNode tags = AviatorSSCTagValidator.fetchCustomTags(unirest, VERSION_ID);
        TagMappingConfig none = defaultMapping();
        none.setTag_id("none");

        AviatorSSCTagValidator.requireValidSastOutput(unirest, VERSION_ID, none.resolveForSast(), tags);
        assertThrows(AviatorSimpleException.class, () -> AviatorSSCTagValidator.requireValidSastOutput(
                unirest, VERSION_ID, defaultMapping().resolveForSast(), tags));
    }

    private static TagMappingConfig defaultMapping() {
        return ResourceUtil.loadYamlResource("default_tag_mapping.yaml", TagMappingConfig.class);
    }

    @Test
    void rejectsMissingOutputTargetRatherThanRedirectingToPrimary() throws Exception {
        server = new TestSscServer().withTags(customTag(CUSTOM_PRIMARY_GUID, "Do Not Set").put("primaryTag", true));
        unirest = newUnirest(server);
        assertThrows(AviatorSimpleException.class, () -> requireValidSastOutput(ANALYSIS_GUID, Set.of("Exploitable")));
    }

    @Test
    void rejectsCustomerDeveloperStatusWithoutDefaultMappedValues() throws Exception {
        server = new TestSscServer().withTags(
                customTag(CUSTOM_PRIMARY_GUID, "Do Not Set").put("primaryTag", true),
                customTag(ANALYSIS_GUID, "Developer Status").put("primaryTag", false).put("valueType", "LIST").put("id", "1"));
        server.server.createContext("/api/v1/customTags/1", exchange -> {
            byte[] response = "{\"data\":{\"name\":\"Developer Status\",\"valueList\":[]}}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (var output = exchange.getResponseBody()) { output.write(response); }
        });
        unirest = newUnirest(server);
        assertThrows(AviatorSimpleException.class, () -> requireValidSastOutput(ANALYSIS_GUID, Set.of("Exploitable")));
    }

    @Test
    void wrapsRestFailuresInRequireValidSastOutput() throws Exception {
        server = new TestSscServer().withTags(
                customTag(CUSTOM_PRIMARY_GUID, "Do Not Set").put("primaryTag", true),
                customTag(ANALYSIS_GUID, "Developer Status").put("primaryTag", false).put("id", "99"));
        server.server.createContext("/api/v1/customTags/99", exchange -> {
            byte[] response = "{\"message\":\"forbidden\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(403, response.length);
            try (var output = exchange.getResponseBody()) { output.write(response); }
        });
        unirest = newUnirest(server);
        assertThrows(AviatorSimpleException.class, () -> requireValidSastOutput(ANALYSIS_GUID, Set.of("Exploitable")));
        assertThrows(AviatorSimpleException.class, () -> AviatorSSCTagValidator.requireValidSastOutput(
                unirest, VERSION_ID, ANALYSIS_GUID, Set.of("Exploitable"), null));
    }

    @Test
    void reusesPrefetchedCustomTagsAcrossValidationCalls() throws Exception {
        server = new TestSscServer().withTags(
                customTag(CUSTOM_PRIMARY_GUID, "Do Not Set").put("primaryTag", true),
                customTag(ANALYSIS_GUID, "Developer Status").put("primaryTag", false).put("valueType", "TEXT"),
                customTag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction"),
                customTag(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status"));
        unirest = newUnirest(server);
        ArrayNode prefetched = AviatorSSCTagValidator.fetchCustomTags(unirest, VERSION_ID);
        assertEquals(CUSTOM_PRIMARY_GUID, AviatorSSCTagValidator.requirePrimaryTag(unirest, VERSION_ID, prefetched));
        AviatorSSCTagValidator.requireValidSastOutput(unirest, VERSION_ID, ANALYSIS_GUID, Set.of("Custom result"), prefetched);
        List<String> warnings = AviatorSSCTagValidator.validatePreUpload(
                unirest, VERSION_ID, null, null, new CollectingLogger(), prefetched);
        assertTrue(warnings.isEmpty());
        assertEquals(1, server.includeAllRequests);
    }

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
                customTag(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status"));
        unirest = newUnirest(server);

        List<String> warnings = validate();

        assertTrue(warnings.isEmpty());
        assertTrue(server.includeAllRequests == 1);
        assertTrue(server.plainRequests == 0);
        assertTrue(server.internalCatalogRequests == 0);
    }

    @Test
    @DisplayName("built-in AVIATOR tags in the includeall response do not warn")
    void builtInAviatorTagsDoNotWarn() throws IOException {
        server = new TestSscServer()
            .withTags(
                customTag(ANALYSIS_GUID, "Analysis"),
                aviatorTag(AviatorSSCTagDefs.AVIATOR_PREDICTION_TAG.getGuid(), "Aviator prediction"),
                aviatorTag(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status"));
        unirest = newUnirest(server);

        List<String> warnings = validate();

        assertTrue(warnings.isEmpty(), warnings.toString());
        assertTrue(server.includeAllRequests == 1);
        assertTrue(server.plainRequests == 0);
        assertTrue(server.internalCatalogRequests == 0);
    }

    @Test
    @DisplayName("SSC 26.2+ missing Aviator tags say to enable Aviator")
    void ssc26MissingAviatorTagsSayEnableAviator() throws IOException {
        server = new TestSscServer()
            .withBuiltInAviatorCatalog()
            .withTags(customTag(ANALYSIS_GUID, "Analysis"));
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
                aviatorTag(AviatorSSCTagDefs.AVIATOR_STATUS_TAG.getGuid(), "Aviator status"));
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

    private String requirePrimaryTag() {
        return AviatorSSCTagValidator.requirePrimaryTag(
                unirest, VERSION_ID, AviatorSSCTagValidator.fetchCustomTags(unirest, VERSION_ID));
    }

    private void requireValidSastOutput(String tagId, Set<String> values) {
        AviatorSSCTagValidator.requireValidSastOutput(
                unirest, VERSION_ID, tagId, values, AviatorSSCTagValidator.fetchCustomTags(unirest, VERSION_ID));
    }

    private List<String> validate() {
        return validate(null, Set.of());
    }

    private List<String> validate(String analysisTagId, Set<String> analysisTagValues) {
        CollectingLogger logger = new CollectingLogger();
        List<String> warnings = AviatorSSCTagValidator.validatePreUpload(
            unirest, VERSION_ID, analysisTagId, analysisTagValues, logger);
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
        return tag(guid, name, "AVIATOR");
    }

    private static ObjectNode tag(String guid, String name, String customTagType) {
        return JsonHelper.getObjectMapper().createObjectNode()
            .put("guid", guid)
            .put("name", name)
            .put("customTagType", customTagType);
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
        private boolean failIncludeAll;
        private boolean internalCatalogPresent;
        private int includeAllRequests;
        private int plainRequests;
        private int internalCatalogRequests;

        private TestSscServer() throws IOException {
            this.server = HttpServer.create(new InetSocketAddress(0), 0);
            server.createContext("/api/v1/projectVersions/" + VERSION_ID + "/customTags", this::handleCustomTags);
            server.createContext("/api/v1/internalCustomTags", this::handleInternalCustomTags);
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

        private void writeJson(HttpExchange exchange, ArrayNode data) throws IOException {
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
