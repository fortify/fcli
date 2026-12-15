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

import java.util.function.Function;

import com.fasterxml.jackson.databind.JsonNode;
import com.fortify.cli.common.rest.paging.INextPageUrlProducer;
import com.fortify.cli.common.rest.paging.PagingHelper;
import com.fortify.cli.common.util.Break;

import kong.unirest.HttpRequest;
import kong.unirest.UnirestInstance;

/**
 * Utility methods for handling Bitbucket Data Center (Server) paging. Paged
 * Bitbucket Data Center responses look like
 * {@code {"values": [...], "isLastPage": false, "nextPageStart": 25, ...}};
 * the next page is requested by passing {@code nextPageStart} as the
 * {@code start} query parameter.
 */
public final class BitbucketDcPagingHelper {
    private BitbucketDcPagingHelper() {}

    /**
     * Create a next page URL producer based on the {@code isLastPage} and
     * {@code nextPageStart} response properties.
     */
    public static INextPageUrlProducer nextPageUrlProducer() {
        return (request, response) -> {
            var body = response.getBody();
            if ( body==null || body.path("isLastPage").asBoolean(true) || !body.hasNonNull("nextPageStart") ) {
                return null;
            }
            return withStartParam(request.getUrl(), body.get("nextPageStart").asText());
        };
    }

    /**
     * Process items from a paged Bitbucket Data Center API response with Break
     * support. Items are returned in the {@code values} array of each page.
     *
     * @param unirest UnirestInstance for making requests
     * @param request Initial request
     * @param itemProcessor Function to process each item, returns Break.TRUE to stop
     */
    public static void processPagedItems(UnirestInstance unirest, HttpRequest<?> request, Function<JsonNode, Break> itemProcessor) {
        PagingHelper.processPagesWithBreak(unirest, request, nextPageUrlProducer(), response -> {
            var items = response.getBody().path("values");
            for ( var item : items ) {
                if ( itemProcessor.apply(item).doBreak() ) {
                    return Break.TRUE;
                }
            }
            return Break.FALSE;
        });
    }

    static String withStartParam(String url, String start) {
        var baseUrl = url.replaceAll("([?&])start=[^&]*&?", "$1").replaceAll("[?&]$", "");
        var separator = baseUrl.contains("?") ? "&" : "?";
        return baseUrl + separator + "start=" + start;
    }
}
