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

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BitbucketDcPagingHelperTest {
    @Test
    void addsStartParamWhenAbsent() {
        assertEquals("http://h/rest?limit=100&start=25", BitbucketDcPagingHelper.withStartParam("http://h/rest?limit=100", "25"));
        assertEquals("http://h/rest?start=25", BitbucketDcPagingHelper.withStartParam("http://h/rest", "25"));
    }

    @Test
    void replacesExistingStartParam() {
        assertEquals("http://h/rest?limit=100&start=50", BitbucketDcPagingHelper.withStartParam("http://h/rest?limit=100&start=25", "50"));
        assertEquals("http://h/rest?limit=100&start=50", BitbucketDcPagingHelper.withStartParam("http://h/rest?start=25&limit=100", "50"));
        assertEquals("http://h/rest?start=50", BitbucketDcPagingHelper.withStartParam("http://h/rest?start=25", "50"));
    }

    @Test
    void doesNotTouchSimilarlyNamedParams() {
        assertEquals("http://h/rest?restart=1&start=50", BitbucketDcPagingHelper.withStartParam("http://h/rest?restart=1", "50"));
    }
}
