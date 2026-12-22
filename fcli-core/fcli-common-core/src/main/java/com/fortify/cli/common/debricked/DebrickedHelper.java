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
package com.fortify.cli.common.debricked;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.StringUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.util.RawValue;
import com.fortify.cli.common.debricked.DebrickedLoginOptions.DebrickedAccessTokenCredentialOptions;
import com.fortify.cli.common.debricked.DebrickedLoginOptions.DebrickedAuthOptions;
import com.fortify.cli.common.debricked.DebrickedLoginOptions.DebrickedUserCredentialOptions;
import com.fortify.cli.common.exception.FcliSimpleException;
import com.fortify.cli.common.http.proxy.helper.ProxyHelper;
import com.fortify.cli.common.rest.unirest.HttpHeader;
import com.fortify.cli.common.rest.unirest.RestResponseBodyHelper;
import com.fortify.cli.common.rest.unirest.config.UnirestJsonHeaderConfigurer;
import com.fortify.cli.common.rest.unirest.config.UnirestUnexpectedHttpResponseConfigurer;
import com.fortify.cli.common.rest.unirest.config.UnirestUrlConfigConfigurer;

import kong.unirest.UnirestInstance;
import lombok.SneakyThrows;
public final class DebrickedHelper  {
    
    private DebrickedLoginOptions debrickedLoginOptions;
    private String repository;
    private String branch;

    public DebrickedHelper(DebrickedLoginOptions debrickedLoginOptions, String repository, String branch) {
        this.debrickedLoginOptions = debrickedLoginOptions;
        this.repository = repository;
        this.branch = branch;
    }

    public final void downloadSbom(UnirestInstance debrickedUnirest, File file) {
        configureDebrickedUnirest(debrickedUnirest);
        String reportUuid = startSbomGeneration(debrickedUnirest);
        waitSbomGeneration(debrickedUnirest, reportUuid, file);
    }

    public final void configureDebrickedUnirest(UnirestInstance debrickedUnirest) {
        UnirestUnexpectedHttpResponseConfigurer.configure(debrickedUnirest);
        DebrickedUrlConfigOptions debrickedUrlConfig = debrickedLoginOptions.getUrlConfigOptions();
        UnirestUrlConfigConfigurer.configure(debrickedUnirest, debrickedUrlConfig);
        ProxyHelper.configureProxy(debrickedUnirest, "debricked", debrickedUrlConfig.getUrl());
        String debrickedJwtToken = getDebrickedJwtToken(debrickedUnirest);
        UnirestJsonHeaderConfigurer.configure(debrickedUnirest);
        String authHeader = String.format("Bearer %s", debrickedJwtToken);
        debrickedUnirest.config().setDefaultHeader("Authorization", authHeader);
    }

    public final String getDebrickedJwtToken(UnirestInstance debrickedUnirest) {
        DebrickedAuthOptions authOptions = debrickedLoginOptions.getAuthOptions();
        DebrickedUserCredentialOptions userCredentialsOptions = authOptions.getUserCredentialsOptions();
        DebrickedAccessTokenCredentialOptions tokenOptions = authOptions.getTokenOptions();
        if ( userCredentialsOptions!=null && StringUtils.isNotBlank(userCredentialsOptions.getUser()) ) {
            return getDebrickedJwtToken(debrickedUnirest, userCredentialsOptions);
        } else if ( tokenOptions!=null && tokenOptions.getAccessToken()!=null ) {
            return getDebrickedJwtToken(debrickedUnirest, tokenOptions);
        } else {
            throw new FcliSimpleException("Either Debricked user credentials or access token need to be specified");
        }
    }

    public final String getDebrickedJwtToken(UnirestInstance debrickedUnirest, DebrickedAccessTokenCredentialOptions tokenOptions) {
        return debrickedUnirest.post("/api/login_refresh")
                // Use headerReplace to replace rather than add the Content-Type header (avoid duplicates with defaults)
                .headerReplace(HttpHeader.CONTENT_TYPE, "application/x-www-form-urlencoded")
                .field("refresh_token", new String(tokenOptions.getAccessToken()))
                .asObject(JsonNode.class)
                .getBody()
                .get("token")
                .asText();
    }

    public final String getDebrickedJwtToken(UnirestInstance debrickedUnirest, DebrickedUserCredentialOptions userCredentialsOptions) {
        return debrickedUnirest.post("/api/login_check")
                // Use headerReplace to replace rather than add the Content-Type header (avoid duplicates with defaults)
                .headerReplace(HttpHeader.CONTENT_TYPE, "application/x-www-form-urlencoded")
                .field("_username", userCredentialsOptions.getUser())
                .field("_password", new String(userCredentialsOptions.getPassword()))
                .asObject(JsonNode.class)
                .getBody()
                .get("token")
                .asText();
    }
    
    public final String getRepositoryId(UnirestInstance debrickedUnirest) {
        try {
            Integer.parseInt(repository);
            return repository;
        } catch ( NumberFormatException e ) {
            ArrayNode data = debrickedUnirest.get("/api/1.0/open/repositories/get-repositories-names-links")
                .asObject(ArrayNode.class)
                .getBody();
            return findRepositoryId(data, repository);
        }
    }

    static String findRepositoryId(ArrayNode repositories, String repositoryName) {
        List<String> repositoryIds = new ArrayList<>();
        if ( repositories!=null ) {
            for ( JsonNode repositoryNode : repositories ) {
                var nameNode = repositoryNode.get("name");
                var idNode = repositoryNode.get("id");
                if ( nameNode!=null && nameNode.isTextual() && nameNode.asText().equals(repositoryName)
                        && idNode!=null && !idNode.isNull() ) {
                    repositoryIds.add(idNode.asText());
                }
            }
        }
        switch ( repositoryIds.size() ) {
            case 0: throw new FcliSimpleException(String.format("Debricked repository with name %s not found; please use full repository name like <org>/<repo>", repositoryName));
            case 1: return repositoryIds.get(0);
            default: throw new FcliSimpleException(String.format("Multiple debricked repositories with name %s found; please use repository id instead", repositoryName));
        }
    }
    
    public final String startSbomGeneration(UnirestInstance debrickedUnirest) {
        ObjectNode body = new ObjectMapper().createObjectNode()
            // TODO generate a proper ArrayNode
            .putRawValue("repositoryIds", new RawValue("["+getRepositoryId(debrickedUnirest)+"]"))
            .put("branch", branch)
            .put("locale", "en")
            .put("vulnerabilities", true)
            .put("licenses", true)
            .put("sendEmail", false);
        return debrickedUnirest.post("/api/1.0/open/sbom/generate-cyclonedx-sbom")
            .body(body)
            .asObject(JsonNode.class)
            .getBody()
            .get("reportUuid")
            .asText();
    }

    @SneakyThrows
    public final void waitSbomGeneration(UnirestInstance debrickedUnirest, String reportUuid, File outputFile) {
        var request = debrickedUnirest.get("/api/1.0/open/sbom/download-generated-cyclonedx-sbom")
                .queryString("reportUuid", reportUuid);
        RestResponseBodyHelper.saveToFileWhenReady(request, outputFile.toPath(), null, Duration.ofSeconds(5), Duration.ofSeconds(5));
    }
}
