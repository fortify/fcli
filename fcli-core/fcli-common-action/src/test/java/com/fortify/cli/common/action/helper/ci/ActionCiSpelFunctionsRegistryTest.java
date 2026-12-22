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
package com.fortify.cli.common.action.helper.ci;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fortify.cli.common.action.model.Action;
import com.fortify.cli.common.action.runner.ActionRunner;
import com.fortify.cli.common.action.runner.ActionRunnerConfig;
import com.fortify.cli.common.cli.util.FcliExecutionContextHolder;
import com.fortify.cli.common.progress.helper.IProgressWriterI18n;
import com.fortify.cli.common.rest.unirest.UnirestContext;
import com.fortify.cli.common.spel.wrapper.TemplateExpressionKeyDeserializer;
import com.sun.net.httpserver.HttpServer;

public class ActionCiSpelFunctionsRegistryTest {
    @Test
    void testActionRunnerConfigRegistersCiInfoVariablesForCliDefaults() {
        var config = ActionRunnerConfig.builder()
            .action(new Action())
            .progressWriter(NoOpProgressWriterI18n.INSTANCE)
            .onValidationErrors(r -> new RuntimeException("validation"))
            .actionContextConfigurers(Collections.emptyList())
            .actionConfigSpelEvaluatorConfigurers(Collections.emptyList())
            .actionContextSpelEvaluatorConfigurers(Collections.emptyList())
            .defaultFcliRunOptions(Collections.emptyMap())
            .build();

        var spelEvaluator = config.getSpelEvaluator();
        assertEquals("ado", spelEvaluator.evaluate("#ado.type", null, String.class));
        assertEquals("github", spelEvaluator.evaluate("#github.type", null, String.class));
        assertEquals("gitlab", spelEvaluator.evaluate("#gitlab.type", null, String.class));
        assertEquals("bitbucket", spelEvaluator.evaluate("#bitbucket.type", null, String.class));

        // Should be safe to evaluate during CLI option parsing even when no CI env is detected.
        assertNull(spelEvaluator.evaluate("#ado.env?.project", null, String.class));
    }

    @ParameterizedTest
    @CsvSource({"/organization/, Bearer test-token", "/organization, Basic dGVzdA=="})
    void postsToExplicitAdoTargetWithItsConfiguredAuthorization(String basePath, String authorization) throws Exception {
        var request = new AtomicReference<JsonNode>();
        var mapper = new ObjectMapper();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                request.set(mapper.createObjectNode()
                    .put("method", exchange.getRequestMethod())
                    .put("path", exchange.getRequestURI().getRawPath())
                    .put("query", exchange.getRequestURI().getRawQuery())
                    .put("authorization", exchange.getRequestHeaders().getFirst("Authorization"))
                    .set("body", mapper.readTree(exchange.getRequestBody())));
                var body = "{\"id\":17}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(201, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        try (var execution = FcliExecutionContextHolder.pushNew(); var unirest = new UnirestContext()) {
            var yaml = """
                usage:
                  header: Test
                  description: Test
                steps:
                  - rest.target:
                      ado:
                        baseUrl: "http://127.0.0.1:%d%s"
                        headers:
                          Authorization: %s
                  - var.set:
                      thread: ${#ado.projectFromTarget('ado', 'My Project').addPrThreadTo('repo#1', '42', 'Fortify summary')}
                  - if: ${thread.id != 17}
                    throw: Expected the thread returned by Azure DevOps.
                """.formatted(server.getAddress().getPort(), basePath, authorization);
            var yamlMapper = TemplateExpressionKeyDeserializer.registerOn(new ObjectMapper(new YAMLFactory()));
            var action = yamlMapper.readValue(yaml, Action.class);
            action.postLoad(Action.ActionMetadata.create(true));
            var config = ActionRunnerConfig.builder()
                .action(action)
                .progressWriter(NoOpProgressWriterI18n.INSTANCE)
                .onValidationErrors(r -> new IllegalArgumentException("Invalid action arguments"))
                .unirestContext(unirest)
                .build();

            assertEquals(0, new ActionRunner(config)._run(new String[0]));
            assertEquals(mapper.readTree("""
                {
                  "method": "POST",
                  "path": "/organization/My%%20Project/_apis/git/repositories/repo%%231/pullRequests/42/threads",
                  "query": "api-version=7.0",
                  "authorization": "%s",
                  "body": {"comments":[{"content":"Fortify summary"}]}
                }
                """.formatted(authorization)), request.get());
        } finally {
            server.stop(0);
        }
    }

    @ParameterizedTest
    @CsvSource({"/organization/, Bearer test-token, 201", "/organization, Basic dGVzdA==, 201", "/organization, Bearer test-token, 400"})
    void createsPullRequestUsingExplicitAdoTarget(String basePath, String authorization, int status) throws Exception {
        var request = new AtomicReference<JsonNode>();
        var mapper = new ObjectMapper();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                request.set(mapper.createObjectNode()
                    .put("method", exchange.getRequestMethod())
                    .put("path", exchange.getRequestURI().getRawPath())
                    .put("query", exchange.getRequestURI().getRawQuery())
                    .put("authorization", exchange.getRequestHeaders().getFirst("Authorization"))
                    .set("body", mapper.readTree(exchange.getRequestBody())));
                var response = (status == 201 ? "{\"pullRequestId\":42}" : "{\"message\":\"rejected\"}").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, response.length);
                exchange.getResponseBody().write(response);
            }
        });
        server.start();
        try (var execution = FcliExecutionContextHolder.pushNew(); var unirest = new UnirestContext()) {
            var yaml = """
                usage:
                  header: Test
                  description: Test
                steps:
                  - rest.target:
                      ado:
                        baseUrl: "http://127.0.0.1:%d%s"
                        headers:
                          Authorization: %s
                  - var.set:
                      prRequestBody: {fmt: prRequestBody}
                  - var.set:
                      createPR: ${#ado.projectFromTarget('ado', 'My Project').createPullRequest('repo#1', prRequestBody)}
                    on.fail:
                      - throw:
                          msg: Failed to create Azure DevOps pull request
                          cause: ${lastException}
                  - if: ${createPR.pullRequestId != 42}
                    throw: Expected the pull request returned by Azure DevOps.
                formatters:
                  prRequestBody:
                    sourceRefName: refs/heads/fix
                    targetRefName: refs/heads/main
                    title: Fix issues
                    description: Remediations
                """.formatted(server.getAddress().getPort(), basePath, authorization);
            var yamlMapper = TemplateExpressionKeyDeserializer.registerOn(new ObjectMapper(new YAMLFactory()));
            var action = yamlMapper.readValue(yaml, Action.class);
            action.postLoad(Action.ActionMetadata.create(true));
            var config = ActionRunnerConfig.builder()
                .action(action)
                .progressWriter(NoOpProgressWriterI18n.INSTANCE)
                .onValidationErrors(r -> new IllegalArgumentException("Invalid action arguments"))
                .unirestContext(unirest)
                .build();

            if (status == 201) {
                assertEquals(0, new ActionRunner(config)._run(new String[0]));
            } else {
                var error = assertThrows(RuntimeException.class, () -> new ActionRunner(config)._run(new String[0]));
                assertTrue(error.getMessage().contains("Failed to create Azure DevOps pull request"), error.getMessage());
            }
            assertEquals(mapper.readTree("""
                {
                  "method": "POST",
                  "path": "/organization/My%%20Project/_apis/git/repositories/repo%%231/pullrequests",
                  "query": "api-version=7.1",
                  "authorization": "%s",
                  "body": {
                    "sourceRefName": "refs/heads/fix",
                    "targetRefName": "refs/heads/main",
                    "title": "Fix issues",
                    "description": "Remediations"
                  }
                }
                """.formatted(authorization)), request.get());
        } finally {
            server.stop(0);
        }
    }

    private enum NoOpProgressWriterI18n implements IProgressWriterI18n {
        INSTANCE;

        @Override
        public boolean isMultiLineSupported() {
            return false;
        }

        @Override
        public void writeProgress(String message, Object... args) {}

        @Override
        public void writeInfo(String message, Object... args) {}

        @Override
        public void writeInfoWithException(String message, Throwable cause, Object... args) {}

        @Override
        public void writeWarning(String message, Object... args) {}

        @Override
        public void writeWarningWithException(String message, Throwable cause, Object... args) {}

        @Override
        public void clearProgress() {}

        @Override
        public void close() {}

        @Override
        public void writeI18nProgress(String keySuffix, Object... args) {}

        @Override
        public void writeI18nWarning(String keySuffix, Object... args) {}

        @Override
        public String type() {
            return "test";
        }
    }
}
