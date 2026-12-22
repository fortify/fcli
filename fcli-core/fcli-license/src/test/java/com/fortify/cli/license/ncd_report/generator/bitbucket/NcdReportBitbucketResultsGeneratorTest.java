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
package com.fortify.cli.license.ncd_report.generator.bitbucket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.StringWriter;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fortify.cli.common.json.JsonHelper;
import com.fortify.cli.common.output.writer.record.IRecordWriter;
import com.fortify.cli.common.output.writer.record.RecordWriterFactory;
import com.fortify.cli.common.progress.helper.IProgressWriterI18n;
import com.fortify.cli.common.report.writer.IReportWriter;
import com.fortify.cli.common.rest.unirest.UnirestContext;
import com.fortify.cli.license.ncd_report.collector.NcdReportContext;
import com.fortify.cli.license.ncd_report.config.NcdReportBitbucketProjectConfig;
import com.fortify.cli.license.ncd_report.config.NcdReportBitbucketSourceConfig;
import com.fortify.cli.license.ncd_report.config.NcdReportConfig;
import com.fortify.cli.license.ncd_report.config.NcdReportSourcesConfig;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Runs {@link NcdReportBitbucketResultsGenerator} against a fake Bitbucket Data Center
 * server, verifying paging, authentication, fork exclusion, date range filtering and
 * dormant repository handling.
 */
class NcdReportBitbucketResultsGeneratorTest {
    private static final String API = "/rest/api/1.0/projects/PROJ/repos";
    private static final OffsetDateTime END = OffsetDateTime.of(2026, 6, 30, 0, 0, 0, 0, ZoneOffset.UTC);
    private static final long IN_RANGE = END.minusDays(10).toInstant().toEpochMilli();
    private static final long AFTER_END = END.plusDays(1).toInstant().toEpochMilli();
    private static final long BEFORE_START = END.minusDays(200).toInstant().toEpochMilli();

    private HttpServer server;
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final List<String> authHeaders = new CopyOnWriteArrayList<>();
    private final Map<String, String> responses = new HashMap<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
        registerResponses();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void generatesExpectedCommitsAndRepositories() {
        var reportWriter = new CapturingReportWriter();
        try ( var unirestContext = new UnirestContext() ) {
            var config = createConfig("PROJ");
            try ( var ctx = new NcdReportContext(config, reportWriter, new NoOpProgressWriter(), unirestContext) ) {
                config.getSourceConfigs().forEach(c -> {
                    try ( var generator = c.generator(ctx) ) { generator.run(); }
                });
            }
        }
        assertEquals("", reportWriter.log.toString(), "No errors/warnings expected in report log");
        assertTrue(authHeaders.stream().allMatch("Bearer secret-token"::equals), "All requests must use bearer token");

        // Paging: second page of repositories must have been requested with start=2
        assertTrue(requests.stream().anyMatch(r -> r.startsWith(API+"?") && r.contains("start=2")), requests::toString);

        var repos = reportWriter.records("repositories.csv").stream()
            .collect(Collectors.toMap(r -> r.get("repositoryName").asText(), r -> r));
        assertEquals("included", repos.get("PROJ/active").get("status").asText());
        assertEquals("false", repos.get("PROJ/active").get("dormant").asText());
        assertEquals("http://bitbucket/projects/PROJ/repos/active/browse", repos.get("PROJ/active").get("repositoryUrl").asText());
        assertEquals("public", repos.get("PROJ/active").get("visibility").asText());
        assertEquals("excluded", repos.get("PROJ/forked").get("status").asText());
        assertEquals("true", repos.get("PROJ/forked").get("fork").asText());
        assertEquals("included", repos.get("PROJ/dormant").get("status").asText());
        assertEquals("true", repos.get("PROJ/dormant").get("dormant").asText());
        assertEquals("private", repos.get("PROJ/dormant").get("visibility").asText());

        var commits = reportWriter.records("details/commits-by-branch.csv").stream()
            .map(r -> r.get("repositoryName").asText()+":"+r.get("branchName").asText()+":"+r.get("commitId").asText())
            .sorted().toList();
        assertEquals(List.of("PROJ/active:feature:f1", "PROJ/active:main:m1", "PROJ/active:main:m2", "PROJ/dormant:main:d1",
                "PROJ/rebased:main:r1"), commits);
        assertEquals("false", repos.get("PROJ/rebased").get("dormant").asText());

        var contributors = reportWriter.records("contributors.csv").toString();
        assertTrue(contributors.contains("alice@example.com") && contributors.contains("\"Alice\""), contributors);
        assertTrue(contributors.contains("bob@example.com"), contributors);
        assertTrue(!contributors.contains("old@example.com"), contributors);

        // Commit loading for main branch must stop after threshold of old commits, i.e. not request the next page
        assertTrue(requests.stream().noneMatch(r -> r.contains("/active/commits") && r.contains("start=")), requests::toString);
        assertTrue(requests.stream().noneMatch(r -> r.contains("/rebased/commits") && r.contains("start=")), requests::toString);
    }

    private NcdReportConfig createConfig(String projectKey) {
        var sourceConfig = new NcdReportBitbucketSourceConfig();
        sourceConfig.setBaseUrl("http://127.0.0.1:"+server.getAddress().getPort()+"/");
        sourceConfig.setTokenExpression("'secret-token'");
        var projectConfig = new NcdReportBitbucketProjectConfig();
        projectConfig.setKey(projectKey);
        sourceConfig.setProjects(new NcdReportBitbucketProjectConfig[] {projectConfig});
        var sources = new NcdReportSourcesConfig();
        sources.setBitbucket(Optional.of(new NcdReportBitbucketSourceConfig[] {sourceConfig}));
        var config = new NcdReportConfig();
        config.setSources(sources);
        config.setContributor(Optional.empty());
        config.setCommitEndDate(END);
        return config;
    }

    private void registerResponses() {
        responses.put(API, page(false, 2, repo("active", true, false), repo("forked", false, true)));
        responses.put(API+"&start=2", page(true, null, repo("dormant", false, false), repo("rebased", false, false)));
        responses.put(API+"/rebased/branches", page(true, null, branch("main")));
        // In-range commit below a run of 10 older-dated commits (for example rebased or
        // imported history) on the same page; this must still be reported, but the next
        // page must not be loaded.
        var rebasedCommits = new ArrayList<ObjectNode>();
        for ( int i=0; i<10; i++ ) {
            rebasedCommits.add(commit("rold"+i, "Old", "old@example.com", BEFORE_START-i));
        }
        rebasedCommits.add(commit("r1", "Dan", "dan@example.com", IN_RANGE));
        rebasedCommits.add(commit("rold10", "Old", "old@example.com", BEFORE_START-10));
        responses.put(API+"/rebased/commits?until=refs/heads/main", page(false, 12, rebasedCommits.toArray(ObjectNode[]::new)));
        responses.put(API+"/active/branches", page(true, null, branch("main"), branch("feature")));
        responses.put(API+"/dormant/branches", page(true, null, branch("main")));
        var mainCommits = new ArrayList<ObjectNode>();
        mainCommits.add(commit("future", "Alice", "alice@example.com", AFTER_END));
        mainCommits.add(commit("m1", "Alice", "alice@example.com", IN_RANGE));
        mainCommits.add(commit("m2", "Bob", "bob@example.com", IN_RANGE-1000));
        for ( int i=0; i<12; i++ ) {
            mainCommits.add(commit("old"+i, "Old", "old@example.com", BEFORE_START-i));
        }
        responses.put(API+"/active/commits?until=refs/heads/main", page(false, 15, mainCommits.toArray(ObjectNode[]::new)));
        responses.put(API+"/active/commits?until=refs/heads/feature", page(true, null, commit("f1", "Bob", "bob@example.com", IN_RANGE)));
        responses.put(API+"/dormant/commits?until=refs/heads/main", page(true, null,
            commit("d1", "Carol", "carol@example.com", BEFORE_START), commit("d0", "Carol", "carol@example.com", BEFORE_START-1000)));
    }

    private void handle(HttpExchange exchange) throws IOException {
        var uri = exchange.getRequestURI();
        var query = uri.getRawQuery()==null ? "" : uri.getRawQuery();
        requests.add(uri.getPath()+"?"+query);
        authHeaders.add(exchange.getRequestHeaders().getFirst("Authorization"));
        var params = new ArrayList<String>();
        for ( var p : query.split("&") ) {
            if ( p.startsWith("until=") ) { params.add(0, java.net.URLDecoder.decode(p, StandardCharsets.UTF_8)); }
            else if ( p.startsWith("start=") ) { params.add(p); }
        }
        var key = uri.getPath() + (params.isEmpty() ? "" : (uri.getPath().endsWith("/commits") ? "?" : "&") + String.join("&", params));
        var body = responses.get(key);
        var status = body==null ? 404 : 200;
        var bytes = (body==null ? "{\"errors\":[{\"message\":\"Not found: "+key+"\"}]}" : body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try ( var os = exchange.getResponseBody() ) { os.write(bytes); }
    }

    private static String page(boolean isLastPage, Integer nextPageStart, ObjectNode... values) {
        var result = JsonHelper.getObjectMapper().createObjectNode()
            .put("size", values.length).put("limit", 100).put("isLastPage", isLastPage).put("start", 0);
        if ( nextPageStart!=null ) { result.put("nextPageStart", nextPageStart); }
        ArrayNode array = result.putArray("values");
        for ( var v : values ) { array.add(v); }
        return result.toString();
    }

    private static ObjectNode repo(String slug, boolean isPublic, boolean isFork) {
        var result = JsonHelper.getObjectMapper().createObjectNode()
            .put("slug", slug).put("name", slug).put("public", isPublic);
        result.putObject("project").put("key", "PROJ");
        result.putObject("links").putArray("self").addObject().put("href", "http://bitbucket/projects/PROJ/repos/"+slug+"/browse");
        if ( isFork ) { result.putObject("origin").put("slug", "upstream"); }
        return result;
    }

    private static ObjectNode branch(String name) {
        return JsonHelper.getObjectMapper().createObjectNode()
            .put("id", "refs/heads/"+name).put("displayId", name).put("latestCommit", "sha-"+name);
    }

    private static ObjectNode commit(String id, String name, String email, long timestamp) {
        var result = JsonHelper.getObjectMapper().createObjectNode()
            .put("id", id).put("message", "Commit "+id+"\n\nDetails")
            .put("authorTimestamp", timestamp).put("committerTimestamp", timestamp);
        result.putObject("author").put("name", name.toLowerCase()).put("displayName", name).put("emailAddress", email);
        return result;
    }

    private static final class CapturingReportWriter implements IReportWriter {
        private final ObjectNode summary = JsonHelper.getObjectMapper().createObjectNode();
        private final Map<String, List<ObjectNode>> records = new HashMap<>();
        private final StringWriter log = new StringWriter();

        List<ObjectNode> records(String fileName) { return records.getOrDefault(fileName, List.of()); }

        @Override public Path absoluteOutputPath() { return Path.of(".").toAbsolutePath(); }
        @Override public ObjectNode summary() { return summary; }
        @Override public BufferedWriter bufferedWriter(String fileName) {
            return new BufferedWriter("report.log".equals(fileName) ? log : new StringWriter());
        }
        @Override public IRecordWriter recordWriter(RecordWriterFactory factory, String fileName, boolean isSingular, String options) {
            var list = records.computeIfAbsent(fileName, k -> new ArrayList<>());
            return new IRecordWriter() {
                @Override public void append(ObjectNode node) { list.add(node.deepCopy()); }
                @Override public void close() {}
            };
        }
        @Override public void copyTextFile(Path source, String targetEntryName) {}
        @Override public void close() {}
    }

    private static final class NoOpProgressWriter implements IProgressWriterI18n {
        @Override public boolean isMultiLineSupported() { return false; }
        @Override public void writeProgress(String message, Object... args) {}
        @Override public void writeInfo(String message, Object... args) {}
        @Override public void writeInfoWithException(String message, Throwable cause, Object... args) {}
        @Override public void writeWarning(String message, Object... args) {}
        @Override public void writeWarningWithException(String message, Throwable cause, Object... args) {}
        @Override public void clearProgress() {}
        @Override public void close() {}
        @Override public String type() { return "none"; }
        @Override public void writeI18nProgress(String keySuffix, Object... args) {}
        @Override public void writeI18nWarning(String keySuffix, Object... args) {}
    }
}
