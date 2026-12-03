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
package com.fortify.cli.aviator.audit.processor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fortify.cli.aviator.audit.model.AuditResponse;
import com.fortify.cli.aviator.audit.model.AuditResult;
import com.fortify.cli.aviator.audit.model.Autoremediation;
import com.fortify.cli.aviator.audit.model.Change;

class SupersedeGraphTest {
    private static Change change(String file, int from, int to) {
        return Change.builder().file(file).fromLine(String.valueOf(from)).toLine(String.valueOf(to)).replaceWith("x").build();
    }

    private static AuditResponse fix(String id, List<String> supersedes, Change... changes) {
        return AuditResponse.builder()
                .issueId(id)
                .status("SUCCESS")
                .auditResult(AuditResult.builder()
                        .comment("fix " + id)
                        .autoremediation(Autoremediation.builder()
                                .changes(List.of(changes))
                                .supersededIssueIds(supersedes)
                                .build())
                        .build())
                .build();
    }

    private static Map<String, String> resolve(AuditResponse... responses) {
        Map<String, AuditResponse> byId = new LinkedHashMap<>();
        for (AuditResponse response : responses) {
            byId.put(response.getIssueId(), response);
        }
        return SupersedeGraph.resolveDirectSupersededBy(byId, id -> true);
    }

    @Test
    void aFixThatContainsAllChangesOfAMultiFileFixSupersedesIt() {
        AuditResponse earlier = fix("D", List.of(), change("A.java", 40, 50), change("B.java", 10, 12));
        AuditResponse wider = fix("W", List.of("D"), change("A.java", 38, 55), change("B.java", 9, 13));

        assertEquals(Map.of("D", "W"), resolve(earlier, wider));
    }

    @Test
    void aFixThatLeavesAFileOfAMultiFileFixUncoveredDoesNotSupersedeIt() {
        AuditResponse earlier = fix("D", List.of(), change("A.java", 40, 50), change("B.java", 10, 12));
        AuditResponse onlyA = fix("W", List.of("D"), change("A.java", 38, 55));

        assertEquals(Map.of(), resolve(earlier, onlyA));
    }

    @Test
    void aFixThatContainsTheRangeOnEveryFileButNotTheWholeRangeDoesNotSupersede() {
        AuditResponse earlier = fix("D", List.of(), change("A.java", 40, 50), change("B.java", 10, 12));
        AuditResponse narrowerOnB = fix("W", List.of("D"), change("A.java", 38, 55), change("B.java", 11, 12));

        assertEquals(Map.of(), resolve(earlier, narrowerOnB));
    }

    @Test
    void differentSpellingsOfThePathAreTheSameFile() {
        AuditResponse earlier = fix("D", List.of(), change("src/A.java", 40, 50));
        AuditResponse wider = fix("W", List.of("D"), change(".\\src\\A.java", 38, 55));

        assertEquals(Map.of("D", "W"), resolve(earlier, wider));
    }

    @Test
    void anUnreadableRangeDoesNotSupersede() {
        AuditResponse earlier = fix("D", List.of(), change("A.java", 40, 50));
        Change unreadable = Change.builder().file("A.java").fromLine("x").toLine("55").replaceWith("x").build();
        AuditResponse wider = fix("W", List.of("D"), unreadable);

        assertEquals(Map.of(), resolve(earlier, wider));
    }

    @Test
    void aChainIsCheckedLinkByLink() {
        AuditResponse d = fix("D", List.of(), change("A.java", 40, 50), change("B.java", 10, 12));
        AuditResponse a = fix("A", List.of("D"), change("A.java", 38, 55), change("B.java", 9, 13));
        AuditResponse e = fix("E", List.of("A"), change("A.java", 30, 60), change("B.java", 1, 20));

        assertEquals(Map.of("D", "A", "A", "E"), resolve(d, a, e));
    }
}
