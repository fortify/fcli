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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fortify.cli.common.exception.FcliSimpleException;

class DebrickedHelperTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void findRepositoryIdReturnsIdForExactNameMatch() {
        var repositories = repositories("acme/repo", 101, "acme/other", 102);

        assertEquals("101", DebrickedHelper.findRepositoryId(repositories, "acme/repo"));
    }

    @Test
    void findRepositoryIdMatchesNameContainingQuote() {
        var repositories = repositories("acme/o'brien", 201, "acme/other", 202);

        assertEquals("201", DebrickedHelper.findRepositoryId(repositories, "acme/o'brien"));
    }

    @Test
    void findRepositoryIdTreatsExpressionLikeNameAsLiteral() {
        var injectionName = "x' or true or name == 'y";
        var repositories = repositories("acme/repo", 301, injectionName, 302);

        assertEquals("302", DebrickedHelper.findRepositoryId(repositories, injectionName));
        var e = assertThrows(FcliSimpleException.class,
                () -> DebrickedHelper.findRepositoryId(repositories("acme/repo", 303, "acme/other", 304), injectionName));
        assertTrue(e.getMessage().contains("not found"));
    }

    @Test
    void findRepositoryIdFailsWhenNoRepositoryMatches() {
        var e = assertThrows(FcliSimpleException.class,
                () -> DebrickedHelper.findRepositoryId(repositories("acme/repo", 401), "acme/missing"));

        assertTrue(e.getMessage().contains("not found"));
    }

    @Test
    void findRepositoryIdFailsWhenMultipleRepositoriesMatch() {
        var e = assertThrows(FcliSimpleException.class,
                () -> DebrickedHelper.findRepositoryId(repositories("acme/repo", 501, "acme/repo", 502), "acme/repo"));

        assertTrue(e.getMessage().contains("Multiple"));
    }

    private static ArrayNode repositories(Object... nameIdPairs) {
        var result = MAPPER.createArrayNode();
        for ( int i = 0; i < nameIdPairs.length; i += 2 ) {
            result.addObject()
                .put("name", (String) nameIdPairs[i])
                .put("id", (Integer) nameIdPairs[i + 1]);
        }
        return result;
    }
}
