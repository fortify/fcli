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
package com.fortify.cli.common.action.runner;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.LinkedHashMap;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.fortify.cli.common.action.model.Action;
import com.fortify.cli.common.action.model.ActionCliOption;
import com.fortify.cli.common.cli.util.FcliExecutionContextHolder;
import com.fortify.cli.common.json.JsonHelper;
import com.fortify.cli.common.progress.helper.IProgressWriterI18n;

class ActionRunnerContextSpelFunctionsTest {
    @Test
    void groupCopyHelpersShareSelectionAndPreserveTheirValueFormats() {
        FcliExecutionContextHolder.pushNew();
        try {
            var options = new LinkedHashMap<String, ActionCliOption>();
            options.put("label", option("build"));
            options.put("blank", option("build"));
            options.put("tags", option("build"));
            options.put("other", option("publish"));
            var action = new Action();
            action.setCliOptions(options);

            var config = ActionRunnerConfig.builder()
                    .action(action)
                    .progressWriter(NoOpProgressWriter.INSTANCE)
                    .onValidationErrors(ignored -> new RuntimeException("validation"))
                    .build();
            var values = JsonHelper.getObjectMapper().createObjectNode()
                    .put("label", "two words \"quoted\"")
                    .put("blank", "  ")
                    .put("other", "selected");
            values.set("tags", JsonHelper.getObjectMapper().createArrayNode().add("one").add("two words"));

            try (var context = ActionRunnerContextLocal.create(config, NoOpProgressWriter.INSTANCE, values)) {
                var functions = new ActionRunnerContextSpelFunctions(context);
                assertEquals("\"--label=two words \"quoted\"\" ", functions.copyParametersFromGroup("build"));
                assertEquals(List.of("--label=two words \"quoted\"", "--tags=one,two words"),
                        functions.copyParameterArgsFromGroup("build"));
                assertEquals(List.of("--label=two words \"quoted\"", "--tags=one,two words", "--other=selected"),
                        functions.copyParameterArgsFromGroup(null));
            }
        } finally {
            FcliExecutionContextHolder.pop();
        }
    }

    private static ActionCliOption option(String group) {
        var option = new ActionCliOption();
        option.setGroup(group);
        return option;
    }

    private enum NoOpProgressWriter implements IProgressWriterI18n {
        INSTANCE;

        @Override public boolean isMultiLineSupported() { return false; }
        @Override public void writeProgress(String message, Object... args) {}
        @Override public void writeInfo(String message, Object... args) {}
        @Override public void writeInfoWithException(String message, Throwable cause, Object... args) {}
        @Override public void writeWarning(String message, Object... args) {}
        @Override public void writeWarningWithException(String message, Throwable cause, Object... args) {}
        @Override public void clearProgress() {}
        @Override public void close() {}
        @Override public void writeI18nProgress(String keySuffix, Object... args) {}
        @Override public void writeI18nWarning(String keySuffix, Object... args) {}
        @Override public String type() { return "test"; }
    }
}
