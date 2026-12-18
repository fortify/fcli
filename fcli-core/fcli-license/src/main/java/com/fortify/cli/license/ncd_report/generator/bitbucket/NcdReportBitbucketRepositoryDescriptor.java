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

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.formkiq.graalvm.annotations.Reflectable;
import com.fortify.cli.common.json.JsonNodeHolder;
import com.fortify.cli.license.ncd_report.descriptor.INcdReportRepositoryDescriptor;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * Bitbucket Data Center-specific implementation of {@link INcdReportRepositoryDescriptor}.
 */
@Reflectable @NoArgsConstructor
@Data @EqualsAndHashCode(callSuper = false)
public class NcdReportBitbucketRepositoryDescriptor extends JsonNodeHolder implements INcdReportRepositoryDescriptor {
    private String slug;
    private String name;
    private String projectKey;
    private String url;
    private String visibility = "private";
    private boolean fork;

    @JsonProperty("project")
    public void setProject(ObjectNode project) {
        this.projectKey = project.path("key").asText(null);
    }

    @JsonProperty("public")
    public void setPublic(boolean isPublic) {
        this.visibility = isPublic ? "public" : "private";
    }

    /** Bitbucket only includes the 'origin' property for forked repositories */
    @JsonProperty("origin")
    public void setOrigin(ObjectNode origin) {
        this.fork = origin!=null && !origin.isEmpty();
    }

    @JsonProperty("links")
    public void setLinks(ObjectNode links) {
        this.url = links.path("self").path(0).path("href").asText(null);
    }

    @Override
    public String getFullName() {
        return projectKey + "/" + slug;
    }
}
