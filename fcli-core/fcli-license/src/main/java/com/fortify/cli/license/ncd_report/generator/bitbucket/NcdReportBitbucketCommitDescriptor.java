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

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.formkiq.graalvm.annotations.Reflectable;
import com.fortify.cli.common.json.JsonNodeHolder;
import com.fortify.cli.license.ncd_report.descriptor.INcdReportCommitDescriptor;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * Bitbucket Data Center-specific implementation of {@link INcdReportCommitDescriptor}.
 * Bitbucket returns author and committer timestamps as epoch milliseconds; the
 * reported commit date is based on the author timestamp (consistent with other
 * sources), whereas the committer timestamp is used by the generator for
 * date range filtering.
 */
@Reflectable @NoArgsConstructor
@Data @EqualsAndHashCode(callSuper = false)
public class NcdReportBitbucketCommitDescriptor extends JsonNodeHolder implements INcdReportCommitDescriptor {
    private String id;
    private String message;
    private long authorTimestamp;
    private long committerTimestamp;

    @Override @JsonIgnore
    public LocalDateTime getDate() {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(authorTimestamp), ZoneOffset.UTC);
    }
}
