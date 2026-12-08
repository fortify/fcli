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
package com.fortify.cli.aviator.util;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.fortify.cli.common.fpr.util.FprConstants;

public class Constants {

    // Audit Result Values
    public static final String NOT_AN_ISSUE = "Not an Issue";
    public static final String EXPLOITABLE = "Exploitable";
    public static final String PENDING_REVIEW = FprConstants.PENDING_REVIEW;
    public static final String FALSE_POSITIVE = "False Positive";
    public static final String SUSPICIOUS = "Suspicious";
    public static final String SANITIZED = "Sanitized";
    public static final String RELIABILITY_ISSUE = "Reliability Issue";
    public static final String BAD_PRACTICE = "Bad Practice";

    // Aviator Specific Audit Values
    public static final String AVIATOR_NOT_AN_ISSUE = "AVIATOR:Not an Issue";
    public static final String AVIATOR_REMEDIATION_REQUIRED = "AVIATOR:Remediation Required";
    public static final String AVIATOR_UNSURE = "AVIATOR:Unsure";
    public static final String AVIATOR_EXCLUDED = "AVIATOR:Excluded due to Limiting";
    public static final String AVIATOR_LIKELY_TP = "AVIATOR:Suspicious";
    public static final String AVIATOR_LIKELY_FP = "AVIATOR:Proposed Not an Issue";
    public static final String PROCESSED_BY_AVIATOR = "PROCESSED_BY_AVIATOR";
    public static final String PROCESSED_BY_AVIATOR_WITH_REMEDIATION = "PROCESSED_BY_AVIATOR_WITH_REMEDIATION";
    /** All values of the Aviator status tag, in display order. */
    public static final List<String> AVIATOR_STATUS_VALUES = List.of(
            PROCESSED_BY_AVIATOR, PROCESSED_BY_AVIATOR_WITH_REMEDIATION);
    public static final String REMEDIATION_REQUIRED = "Remediation Required";
    public static final String PROPOSED_NOT_AN_ISSUE = "Proposed Not an Issue";
    public static final String UNSURE = "Unsure";

    // Tag IDs
    public static final String AVIATOR_PREDICTION_TAG_ID = "C2D6EC66-CCB3-4FB9-9EE0-0BB02F51008F";
    public static final String AVIATOR_STATUS_TAG_ID = "FB7B0462-2C2E-46D9-811A-DCC1F3C83051";
    public static final String AVIATOR_EXPECTED_OUTCOME_TAG_ID = "013cc66f-8651-4e39-bacb-beb918c5ef65";
    public static final String ANALYSIS_TAG_ID = FprConstants.ANALYSIS_TAG_ID;
    public static final String SUPPRESSED_TAG_ID = "22222222-2222-2222-2222-222222222222";
    public static final String AUDITOR_STATUS_TAG_ID = FprConstants.AUDITOR_STATUS_TAG_ID;
    public static final String FOD_TAG_ID = FprConstants.FOD_TAG_ID;
    public static final String AVIATOR_SOURCE_FINGERPRINT_TAG_ID = "2F049165-CC3C-4FF0-ACFC-6FF251461E25";
    public static final String AVIATOR_SOURCE_FINGERPRINT_TAG_NAME = "Aviator source fingerprint";

    // User Names written into audit.xml TagHistory / comments
    public static final String USER_NAME = "Fortify Remediation Aviator";
    public static final String USER_NAME_LEGACY_FORTIFY_AVIATOR = "Fortify Aviator";
    public static final String USER_NAME_LEGACY_CORE_SAST_AVIATOR = "Core SAST Aviator";
    private static final Set<String> AVIATOR_AUDIT_USERNAMES = Set.of(
            USER_NAME.toLowerCase(Locale.ROOT),
            USER_NAME_LEGACY_FORTIFY_AVIATOR.toLowerCase(Locale.ROOT),
            USER_NAME_LEGACY_CORE_SAST_AVIATOR.toLowerCase(Locale.ROOT)
    );

    public static boolean isAviatorAuditUsername(String username) {
        return username != null && AVIATOR_AUDIT_USERNAMES.contains(username.trim().toLowerCase(Locale.ROOT));
    }

    /** Returns whether {@code status} is any Aviator status value, ignoring case. */
    public static boolean isAviatorStatus(String status) {
        return status != null && AVIATOR_STATUS_VALUES.stream().anyMatch(status::equalsIgnoreCase);
    }

    // Other Constants
    public static final String AUDIT_NAMESPACE_URI = "xmlns://www.fortify.com/schema/audit";
    public static final String RESEARCH_TAG_NAME = "LlmAudit";
    public static final String FOD_TAG_NAME = "Auditor Status";

    //Limiting Constants
    public static final int MAX_PER_CATEGORY = 500;
    public static final int MAX_TOTAL = 2500;
    public static final String MAX_PER_CATEGORY_EXCEEDED = "Fortify detected {issues_new_in_category} new issues in this (sub)category. Fortify Remediation Aviator auditing was limited to the first {MAX_PER_CATEGORY}.";
    public static final String MAX_TOTAL_EXCEEDED = "Fortify detected {issues_new_total} new issues. Fortify Remediation Aviator auditing was limited to {MAX_TOTAL} issues in total, while ensuring that representative issues in each category were audited.";

    // File size protection — prevent zip bomb and decompression DOS attacks
    public static final long MAX_SOURCE_FILE_SIZE = FprConstants.MAX_SOURCE_FILE_SIZE;

    // Operation constants for error messages
    public static final String OP_CREATE_APP = "application creation";
    public static final String OP_ADD_APP_ENTITLEMENT = "application entitlement increment";
    public static final String OP_REDUCE_APP_ENTITLEMENT = "application entitlement reduction";
    public static final String OP_GET_SERVER_CAPABILITIES = "retrieving server capabilities";
    public static final String OP_UPDATE_APP = "application update";
    public static final String OP_DELETE_APP = "application deletion";
    public static final String OP_GET_APP = "retrieving application";
    public static final String OP_GET_APP_BY_NAME = "retrieving application by name";
    public static final String OP_LIST_APPS = "listing applications";
    public static final String OP_GENERATE_TOKEN = "token generation";
    public static final String OP_LIST_TOKENS = "listing tokens";
    public static final String OP_LIST_TOKENS_BY_DEVELOPER = "list tokens by developer";
    public static final String OP_REVOKE_TOKEN = "revoking token";
    public static final String OP_DELETE_TOKEN = "deleting token";
    public static final String OP_VALIDATE_TOKEN = "validating token";
    public static final String OP_VALIDATE_USER_TOKEN = "validating user token";
    public static final String OP_VALIDATE_ADMIN_SESSION = "admin session validation";
    public static final String OP_LIST_ENTITLEMENTS = "listing entitlements";
    public static final String OP_LIST_DAST_ENTITLEMENTS = "listing DAST entitlements";
    public static final String OP_GET_APP_BY_TOKEN = "retrieving application by token";
    public static final String OP_GET_DEFAULT_QUOTA = "retrieving default quota";

    public static final long DEFAULT_PING_INTERVAL_SECONDS = 30;
    public static final int DEFAULT_TIMEOUT_SECONDS = 30;
    public static final int MAX_MESSAGE_SIZE = 16 * 1024 * 1024;
    public static final int INITIAL_REQUEST_WINDOW = 10;
    public static final int MAX_RETRIES = 10;
    public static final long BASE_DELAY_MS = 500;
    public static final long MAX_DELAY_MS = 5000;
    public static final int MAX_STREAM_RETRIES = 5;
    public static final long STREAM_RETRY_BASE_DELAY_MS = 2000;
    public static final long STREAM_RETRY_MAX_DELAY_MS = 30000;
    // How often a stream refused at start (SERVER_BUSY) is re-opened before giving up
    public static final int MAX_BUSY_STREAM_START_RETRIES = 60;
}
