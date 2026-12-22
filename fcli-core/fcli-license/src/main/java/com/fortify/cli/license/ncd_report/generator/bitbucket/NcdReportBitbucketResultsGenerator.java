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

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fortify.cli.common.ci.bitbucket.BitbucketDcPagingHelper.PagedItemAction;
import com.fortify.cli.common.ci.bitbucket.BitbucketDcRestHelper;
import com.fortify.cli.common.ci.bitbucket.BitbucketUnirestInstanceSupplier;
import com.fortify.cli.common.exception.FcliSimpleException;
import com.fortify.cli.common.json.JsonHelper;
import com.fortify.cli.common.util.Break;
import com.fortify.cli.license.ncd_report.collector.INcdReportRepositoryBranchCommitCollector;
import com.fortify.cli.license.ncd_report.collector.NcdReportContext;
import com.fortify.cli.license.ncd_report.config.NcdReportBitbucketProjectConfig;
import com.fortify.cli.license.ncd_report.config.NcdReportBitbucketSourceConfig;
import com.fortify.cli.license.ncd_report.config.NcdReportCombinedRepoSelectorConfig;
import com.fortify.cli.license.ncd_report.descriptor.NcdReportBranchCommitDescriptor;
import com.fortify.cli.license.ncd_report.generator.AbstractNcdReportResultsGenerator;

/**
 * This class is responsible for loading repository, branch, commit and author
 * data from Bitbucket Data Center (formerly Bitbucket Server/Stash).
 *
 * <p>Contrary to other sources, the Bitbucket Data Center commits API doesn't
 * support filtering by date. Commits are returned newest-first (git log order),
 * so we filter on committer timestamp and stop loading further pages once a number
 * of consecutive commits older than the report start date have been seen. The
 * remainder of the current (already loaded) page is still processed, so in-range
 * commits below a run of older-dated commits (rebased or imported history, clock
 * skew) on that page are still reported, at no extra network cost.</p>
 */
public class NcdReportBitbucketResultsGenerator extends AbstractNcdReportResultsGenerator<NcdReportBitbucketSourceConfig> {
    /** Number of consecutive commits older than start date after which we stop loading further commit pages for a branch */
    private static final int OLD_COMMITS_THRESHOLD = 10;
    private final BitbucketDcRestHelper restHelper;

    public NcdReportBitbucketResultsGenerator(NcdReportBitbucketSourceConfig sourceConfig, NcdReportContext reportContext) {
        super(sourceConfig, reportContext);
        this.restHelper = createRestHelper(sourceConfig, reportContext);
    }

    /**
     * Process all configured projects, or all accessible projects if
     * no projects have been configured.
     */
    @Override
    protected void generateResults() {
        var projects = sourceConfig().getProjects();
        if ( projects==null || projects.length==0 ) {
            generateResultsForAllProjects();
        } else {
            Stream.of(projects).forEach(this::generateResults);
        }
    }

    private void generateResultsForAllProjects() {
        try {
            reportContext().progressWriter().writeI18nProgress("fcli.license.ncd-report.loading.bitbucket-projects", sourceConfig().getBaseUrl());
            restHelper.processProjects(projectNode -> {
                var projectConfig = new NcdReportBitbucketProjectConfig();
                projectConfig.setKey(projectNode.path("key").asText());
                generateResults(projectConfig);
                return Break.FALSE;
            });
        } catch ( Exception e ) {
            reportContext().logger().error(String.format("Error loading projects (%s)", sourceConfig().getBaseUrl()), e);
        }
    }

    private void generateResults(NcdReportBitbucketProjectConfig projectConfig) {
        var projectKey = projectConfig.getKey();
        var sourceKey = "bitbucket:"+projectKey;
        try {
            reportContext().progressWriter().writeI18nProgress("fcli.license.ncd-report.loading.bitbucket-repositories", projectKey);
            restHelper.project(projectKey).processRepositories(repo -> {
                var result = reportContext().repositoryProcessor().processRepository(
                    sourceKey,
                    new NcdReportCombinedRepoSelectorConfig(sourceConfig(), projectConfig),
                    JsonHelper.treeToValue(repo, NcdReportBitbucketRepositoryDescriptor.class),
                    this::generateCommitData);
                return result.sourceLimitReached() ? Break.TRUE : Break.FALSE;
            });
        } catch ( Exception e ) {
            reportContext().logger().error(String.format("Error processing project: %s (%s)", projectKey, sourceConfig().getBaseUrl()), e);
        }
    }

    /**
     * Generate commit data for all branches of the given repository. If no commits
     * are found within the configured date range, the most recent commit older than
     * the date range is reported as a dormant commit.
     */
    private void generateCommitData(NcdReportBitbucketRepositoryDescriptor repoDescriptor, INcdReportRepositoryBranchCommitCollector branchCommitCollector) {
        var branchDescriptors = getBranchDescriptors(repoDescriptor);
        boolean commitsFound = generateCommitDataForBranches(branchCommitCollector, repoDescriptor, branchDescriptors);
        if ( !commitsFound ) {
            generateMostRecentCommitData(branchCommitCollector, repoDescriptor, branchDescriptors);
        }
    }

    private boolean generateCommitDataForBranches(INcdReportRepositoryBranchCommitCollector branchCommitCollector,
            NcdReportBitbucketRepositoryDescriptor repoDescriptor, List<NcdReportBitbucketBranchDescriptor> branchDescriptors)
    {
        long since = reportContext().reportConfig().getCommitStartDateTime().toInstant().toEpochMilli();
        long until = reportContext().reportConfig().getCommitEndDateTime().toInstant().toEpochMilli();
        boolean commitsFound = false;
        for ( var branchDescriptor : branchDescriptors ) {
            reportContext().progressWriter().writeI18nProgress("fcli.license.ncd-report.loading.branch-commits", repoDescriptor.getFullName(), branchDescriptor.getName());
            var state = new BranchCommitState();
            repository(repoDescriptor).processCommits(branchDescriptor.getRefId(), commit -> {
                var commitDescriptor = JsonHelper.treeToValue(commit, NcdReportBitbucketCommitDescriptor.class);
                long timestamp = getFilterTimestamp(commitDescriptor);
                if ( timestamp < since ) {
                    // Finish the already loaded page, as it may still contain in-range
                    // commits below a run of older-dated commits, but don't load more pages
                    return ++state.consecutiveOldCommits >= OLD_COMMITS_THRESHOLD
                            ? PagedItemAction.STOP_AFTER_PAGE
                            : PagedItemAction.CONTINUE;
                }
                state.consecutiveOldCommits = 0;
                if ( timestamp <= until ) {
                    state.found = true;
                    addCommit(branchCommitCollector, repoDescriptor, branchDescriptor, commit, false);
                }
                return PagedItemAction.CONTINUE;
            });
            commitsFound |= state.found;
        }
        return commitsFound;
    }

    /**
     * Find the most recent commit before the report end date across all branches,
     * and report it as a dormant commit.
     */
    private void generateMostRecentCommitData(INcdReportRepositoryBranchCommitCollector branchCommitCollector,
            NcdReportBitbucketRepositoryDescriptor repoDescriptor, List<NcdReportBitbucketBranchDescriptor> branchDescriptors)
    {
        long until = reportContext().reportConfig().getCommitEndDateTime().toInstant().toEpochMilli();
        JsonNode mostRecentCommit = null;
        NcdReportBitbucketCommitDescriptor mostRecentCommitDescriptor = null;
        NcdReportBitbucketBranchDescriptor mostRecentBranchDescriptor = null;
        for ( var branchDescriptor : branchDescriptors ) {
            var latest = getLatestCommit(repoDescriptor, branchDescriptor, until);
            if ( latest!=null ) {
                var commitDescriptor = JsonHelper.treeToValue(latest, NcdReportBitbucketCommitDescriptor.class);
                if ( mostRecentCommitDescriptor==null || getFilterTimestamp(commitDescriptor) > getFilterTimestamp(mostRecentCommitDescriptor) ) {
                    mostRecentCommit = latest;
                    mostRecentCommitDescriptor = commitDescriptor;
                    mostRecentBranchDescriptor = branchDescriptor;
                }
            }
        }
        if ( mostRecentCommit!=null ) {
            addCommit(branchCommitCollector, repoDescriptor, mostRecentBranchDescriptor, mostRecentCommit, true);
        }
    }

    /**
     * Get the first commit on the given branch with a timestamp not later than the given until timestamp.
     */
    private JsonNode getLatestCommit(NcdReportBitbucketRepositoryDescriptor repoDescriptor, NcdReportBitbucketBranchDescriptor branchDescriptor, long until) {
        var result = new ArrayList<JsonNode>(1);
        repository(repoDescriptor).processCommits(branchDescriptor.getRefId(), commit -> {
            var commitDescriptor = JsonHelper.treeToValue(commit, NcdReportBitbucketCommitDescriptor.class);
            if ( getFilterTimestamp(commitDescriptor) <= until ) {
                result.add(commit);
                return PagedItemAction.STOP;
            }
            return PagedItemAction.CONTINUE;
        });
        return result.isEmpty() ? null : result.get(0);
    }

    private void addCommit(INcdReportRepositoryBranchCommitCollector branchCommitCollector, NcdReportBitbucketRepositoryDescriptor repoDescriptor,
            NcdReportBitbucketBranchDescriptor branchDescriptor, JsonNode commit, boolean dormant)
    {
        var commitDescriptor = JsonHelper.treeToValue(commit, NcdReportBitbucketCommitDescriptor.class);
        var authorDescriptor = JsonHelper.treeToValue(commit, NcdReportBitbucketAuthorDescriptor.class);
        branchCommitCollector.reportBranchCommit(new NcdReportBranchCommitDescriptor(repoDescriptor, branchDescriptor, commitDescriptor, authorDescriptor, dormant));
    }

    private List<NcdReportBitbucketBranchDescriptor> getBranchDescriptors(NcdReportBitbucketRepositoryDescriptor repoDescriptor) {
        List<NcdReportBitbucketBranchDescriptor> result = new ArrayList<>();
        repository(repoDescriptor).processBranches(branch -> {
            result.add(JsonHelper.treeToValue(branch, NcdReportBitbucketBranchDescriptor.class));
            return Break.FALSE;
        });
        return result;
    }

    private BitbucketDcRestHelper.BitbucketDcRepository repository(NcdReportBitbucketRepositoryDescriptor repoDescriptor) {
        return restHelper.repository(repoDescriptor.getProjectKey(), repoDescriptor.getSlug());
    }

    /**
     * Commits are listed in committer date order, so we use committer timestamp
     * for date range filtering, falling back to author timestamp if not available.
     */
    private static long getFilterTimestamp(NcdReportBitbucketCommitDescriptor commitDescriptor) {
        return commitDescriptor.getCommitterTimestamp()>0
                ? commitDescriptor.getCommitterTimestamp()
                : commitDescriptor.getAuthorTimestamp();
    }

    /**
     * Create and configure BitbucketDcRestHelper based on the given source configuration.
     * If a username expression is configured, basic authentication is used with the
     * token as password; otherwise, the token is passed as a bearer token (HTTP access
     * token or personal access token).
     */
    private static BitbucketDcRestHelper createRestHelper(NcdReportBitbucketSourceConfig sourceConfig, NcdReportContext reportContext) {
        if ( !sourceConfig.hasUrlConfig() || StringUtils.isBlank(sourceConfig.getBaseUrl()) ) {
            throw new FcliSimpleException("Bitbucket source configuration must specify baseUrl");
        }
        var supplierBuilder = BitbucketUnirestInstanceSupplier.builder(reportContext.unirestContext())
                .urlConfig(sourceConfig);
        var token = evaluateExpression(sourceConfig.getTokenExpression(), "token");
        var username = evaluateExpression(sourceConfig.getUsernameExpression(), "username");
        if ( username!=null ) {
            if ( token==null ) {
                throw new FcliSimpleException("Bitbucket source configuration specifies usernameExpression but no tokenExpression");
            }
            supplierBuilder.username(username).appPassword(token);
        } else if ( token!=null ) {
            supplierBuilder.token(token);
        }
        return new BitbucketDcRestHelper(supplierBuilder.build());
    }

    private static String evaluateExpression(String expression, String type) {
        if ( StringUtils.isBlank(expression) ) { return null; }
        var value = JsonHelper.evaluateSpelExpression(null, expression, String.class);
        if ( StringUtils.isBlank(value) ) {
            throw new FcliSimpleException("No "+type+" found from expression: " + expression);
        }
        return value;
    }

    @Override
    protected String getType() {
        return "bitbucket";
    }

    private static final class BranchCommitState {
        private int consecutiveOldCommits = 0;
        private boolean found = false;
    }
}
