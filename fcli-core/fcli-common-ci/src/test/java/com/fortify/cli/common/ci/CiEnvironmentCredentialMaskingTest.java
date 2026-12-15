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
package com.fortify.cli.common.ci;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.lang.reflect.Field;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fortify.cli.common.ci.bitbucket.BitbucketEnvironment;
import com.fortify.cli.common.ci.github.GitHubEnvironment;
import com.fortify.cli.common.ci.gitlab.GitLabEnvironment;
import com.fortify.cli.common.cli.util.FcliExecutionContextHolder;
import com.fortify.cli.common.log.LogMaskHelper;
import com.fortify.cli.common.log.LogMaskLevel;
import com.fortify.cli.common.log.LogMessageType;

class CiEnvironmentCredentialMaskingTest {
    private Field maskLevelField;
    private LogMaskLevel previousMaskLevel;

    @BeforeEach
    void setUp() throws Exception {
        CiEnvironmentTestHelper.clearAllCiEnvironmentVariables();
        maskLevelField = LogMaskHelper.class.getDeclaredField("logMaskLevel");
        maskLevelField.setAccessible(true);
        previousMaskLevel = (LogMaskLevel) maskLevelField.get(LogMaskHelper.INSTANCE);
        LogMaskHelper.INSTANCE.setLogMaskLevel(LogMaskLevel.high);
    }

    @AfterEach
    void tearDown() {
        CiEnvironmentTestHelper.clearAllCiEnvironmentVariables();
        LogMaskHelper.INSTANCE.setLogMaskLevel(previousMaskLevel);
    }

    @Test
    void detectedGitHubTokenIsMasked() {
        var token = "githubTokenForMasking98765";
        System.setProperty("fcli.env.GITHUB_REPOSITORY", "owner/repo");
        System.setProperty("fcli.env.GITHUB_TOKEN", token);

        assertDetectedCredentialsAreMasked(GitHubEnvironment::detect, token);
    }

    @Test
    void detectedGitLabTokenIsMasked() {
        var token = "gitlabTokenForMasking98765";
        System.setProperty("fcli.env.GITLAB_CI", "true");
        System.setProperty("fcli.env.CI_PROJECT_ID", "123");
        System.setProperty("fcli.env.GITLAB_API_TOKEN", token);

        assertDetectedCredentialsAreMasked(GitLabEnvironment::detect, token);
    }

    @Test
    void detectedBitbucketCredentialsAreMasked() {
        var token = "bitbucketTokenForMasking98765";
        var stepToken = "bitbucketStepTokenForMasking98765";
        var appPassword = "bitbucketAppPasswordForMasking98765";
        System.setProperty("fcli.env.BITBUCKET_REPO_SLUG", "repo");
        System.setProperty("fcli.env.BITBUCKET_TOKEN", token);
        System.setProperty("fcli.env.BITBUCKET_STEP_OAUTH_ACCESS_TOKEN", stepToken);
        System.setProperty("fcli.env.BITBUCKET_APP_PASSWORD", appPassword);

        assertDetectedCredentialsAreMasked(BitbucketEnvironment::detect, token, stepToken, appPassword);
    }

    private void assertDetectedCredentialsAreMasked(Supplier<?> environmentDetector, String... credentials) {
        try (var frame = FcliExecutionContextHolder.pushNew()) {
            assertNotNull(frame.context());
            assertNotNull(environmentDetector.get());
            for (var credential : credentials) {
                assertFalse(LogMaskHelper.INSTANCE.mask(LogMessageType.FCLI, credential).contains(credential));
            }
        }
    }
}
