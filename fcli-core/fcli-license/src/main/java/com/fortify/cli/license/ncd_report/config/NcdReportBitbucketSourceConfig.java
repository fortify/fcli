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
package com.fortify.cli.license.ncd_report.config;

import java.util.ArrayList;
import java.util.List;

import com.formkiq.graalvm.annotations.Reflectable;
import com.fortify.cli.common.report.generator.IReportResultsGenerator;
import com.fortify.cli.common.rest.unirest.config.IUrlConfig;
import com.fortify.cli.license.ncd_report.collector.NcdReportContext;
import com.fortify.cli.license.ncd_report.generator.bitbucket.NcdReportBitbucketResultsGenerator;

import kong.unirest.Config;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * This Bitbucket Data Center-specific configuration class defines a Bitbucket
 * Data Center (formerly Bitbucket Server/Stash) source configuration, holding
 * Bitbucket base URL, credentials and an optional list of projects to be processed,
 * and providing a {@link NcdReportBitbucketResultsGenerator} instance based on
 * this configuration. If no projects are configured, all projects accessible by
 * the configured credentials will be processed.
 */
@Reflectable @NoArgsConstructor
@Data @EqualsAndHashCode(callSuper = true)
public class NcdReportBitbucketSourceConfig extends AbstractNcdReportRepoSelectorConfig implements INcdReportSourceConfig, IUrlConfig {
    private String baseUrl;
    /** Expression for HTTP access token or password */
    private String tokenExpression;
    /** Optional expression for username; if specified, basic authentication is used instead of bearer token */
    private String usernameExpression;
    private List<String> headers = new ArrayList<>();
    private int connectTimeoutInMillis = Config.DEFAULT_CONNECT_TIMEOUT;
    private int socketTimeoutInMillis = Config.DEFAULT_SOCKET_TIMEOUT;
    private Boolean insecureModeEnabled;
    private NcdReportBitbucketProjectConfig[] projects;

    @Override
    public String getUrl() {
        return baseUrl;
    }

    public boolean hasUrlConfig() {
        return baseUrl!=null;
    }

    @Override
    public IReportResultsGenerator generator(NcdReportContext reportContext) {
        return new NcdReportBitbucketResultsGenerator(this, reportContext);
    }
}
