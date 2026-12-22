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
        processPagedItemsWithPageControl(unirest, request,
            item -> itemProcessor.apply(item).doBreak() ? PagedItemAction.STOP : PagedItemAction.CONTINUE);
    }

    /**
     * Process items from a paged Bitbucket Data Center API response, allowing the
     * item processor to either stop immediately, or to finish processing the current
     * (already loaded) page without loading any further pages. Once an item processor
     * has returned {@link PagedItemAction#STOP_AFTER_PAGE}, the remaining items on the
     * current page are still passed to the item processor, but no further pages will
     * be loaded, even if the item processor returns {@link PagedItemAction#CONTINUE}
     * for any of the remaining items.
     *
     * @param unirest UnirestInstance for making requests
     * @param request Initial request
     * @param itemProcessor Function to process each item, returning the {@link PagedItemAction} to take
     */
    public static void processPagedItemsWithPageControl(UnirestInstance unirest, HttpRequest<?> request, Function<JsonNode, PagedItemAction> itemProcessor) {
        PagingHelper.processPagesWithBreak(unirest, request, nextPageUrlProducer(), response -> {
            boolean stopAfterPage = false;
            for ( var item : response.getBody().path("values") ) {
                var action = itemProcessor.apply(item);
                if ( action==PagedItemAction.STOP ) {
                    return Break.TRUE;
                }
                stopAfterPage |= action==PagedItemAction.STOP_AFTER_PAGE;
            }
            return stopAfterPage ? Break.TRUE : Break.FALSE;
        });
    }

    /**
     * Action to be taken after processing a single item from a paged response.
     */
    public enum PagedItemAction {
        /** Continue processing items, loading next pages as needed */
        CONTINUE,
        /** Stop processing immediately */
        STOP,
        /** Process remaining items on the current page, but don't load any further pages */
        STOP_AFTER_PAGE
    }

    static String withStartParam(String url, String start) {
        var baseUrl = url.replaceAll("([?&])start=[^&]*&?", "$1").replaceAll("[?&]$", "");
        var separator = baseUrl.contains("?") ? "&" : "?";
        return baseUrl + separator + "start=" + start;
    }
}
