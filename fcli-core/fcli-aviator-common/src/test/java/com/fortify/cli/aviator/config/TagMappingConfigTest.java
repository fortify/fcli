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
package com.fortify.cli.aviator.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fortify.cli.aviator._common.exception.AviatorSimpleException;
import com.fortify.cli.aviator.util.ResourceUtil;

class TagMappingConfigTest {
    @TempDir Path tempDir;

    @Test
    void testValidateRejectsBlankSuppressionExclusionCategories() {
        TagMappingConfig config = createValidConfig();
        config.setSuppression_exclusions(new ArrayList<>(List.of(createSuppressionExclusion("Privacy Violation", "  "))));

        AviatorSimpleException exception = assertThrows(AviatorSimpleException.class, config::validate);

        assertEquals(
                "Invalid tag mapping configuration: suppression_exclusions[0].categories[1] must be a non-blank string",
                exception.getMessage());
    }

    @Test
    void testValidateRejectsSuppressionExclusionWithoutCategories() {
        TagMappingConfig config = createValidConfig();
        config.setSuppression_exclusions(new ArrayList<>(List.of(new TagMappingConfig.SuppressionExclusion())));

        AviatorSimpleException exception = assertThrows(AviatorSimpleException.class, config::validate);

        assertEquals(
                "Invalid tag mapping configuration: suppression_exclusions[0] must define at least one supported selector (e.g. categories)",
                exception.getMessage());
    }

    @Test
    void testSuppressionExclusionsMatchingIsCaseInsensitiveAndExact() {
        TagMappingConfig config = createValidConfig();
        config.setSuppression_exclusions(new ArrayList<>(List.of(createSuppressionExclusion("Privacy Violation"))));
        config.validate();

        assertTrue(config.hasSuppressionExclusions());
        assertTrue(config.isSuppressionExcluded(new TagMappingConfig.SuppressionExclusionContext("privacy violation")));
        assertTrue(config.isSuppressionExcluded(new TagMappingConfig.SuppressionExclusionContext(" Privacy Violation ")));
        assertFalse(config.isSuppressionExcluded(new TagMappingConfig.SuppressionExclusionContext("Privacy")));
    }

    @Test
    void testSuppressionExclusionContextBuilderMatchesConfiguredSelectors() {
        TagMappingConfig config = createValidConfig();
        config.setSuppression_exclusions(new ArrayList<>(List.of(createSuppressionExclusion("Privacy Violation"))));
        config.validate();

        TagMappingConfig.SuppressionExclusionContext context = TagMappingConfig.SuppressionExclusionContext.builder()
                .withExactMatchSelectorValue(TagMappingConfig.SUPPRESSION_SELECTOR_CATEGORIES, " privacy violation ")
                .build();

        assertTrue(config.isSuppressionExcluded(context));
    }

    @Test
    void testSuppressionExclusionCategoryCacheIsInvalidatedOnMutation() {
        TagMappingConfig config = createValidConfig();
        TagMappingConfig.SuppressionExclusion suppressionExclusion = createSuppressionExclusion("Privacy Violation");
        config.setSuppression_exclusions(new ArrayList<>(List.of(suppressionExclusion)));
        config.validate();

        assertTrue(config.isSuppressionExcluded(new TagMappingConfig.SuppressionExclusionContext("privacy violation")));

        suppressionExclusion.setCategories(new ArrayList<>(List.of("SQL Injection")));

        assertFalse(config.isSuppressionExcluded(new TagMappingConfig.SuppressionExclusionContext("privacy violation")));
        assertTrue(config.isSuppressionExcluded(new TagMappingConfig.SuppressionExclusionContext("sql injection")));
    }

    @Test
    void testLoadYamlFileBindsSuppressionExclusionsAcrossEntries() throws Exception {
        Path yamlFile = tempDir.resolve("tag-mapping.yaml");
        Files.writeString(yamlFile, """
                tag_id: \"87f2364f-dcd4-49e6-861d-f8d3f351686b\"
                suppression_exclusions:
                  - categories:
                      - \"Privacy Violation\"
                  - categories:
                      - \"SQL Injection\"
                      - \"privacy violation\"
                mapping:
                  tier_1:
                    fp:
                      value: \"Not an Issue\"
                      suppress: true
                    tp:
                      value: \"Exploitable\"
                      suppress: false
                    unsure:
                      suppress: false
                  tier_2:
                    fp:
                      value: \"Not an Issue\"
                      suppress: false
                    tp:
                      value: \"Suspicious\"
                      suppress: false
                    unsure:
                      suppress: false
                """);

        TagMappingConfig config = ResourceUtil.loadYamlFile(yamlFile.toFile(), TagMappingConfig.class);
        config.validate();

        assertTrue(config.hasSuppressionExclusions());
        assertTrue(config.isSuppressionExcluded(new TagMappingConfig.SuppressionExclusionContext("SQL Injection")));
        assertTrue(config.isSuppressionExcluded(new TagMappingConfig.SuppressionExclusionContext("privacy violation")));
    }

    @Test
    void testCombinedYamlResolvesProductOverridesAndSharedDefaults() throws Exception {
        Path yamlFile = tempDir.resolve("combined-tag-mapping.yaml");
        Files.writeString(yamlFile, """
                tag_id: "shared-tag"
                mapping:
                  tier_1:
                    fp: { value: "Shared FP", suppress: true }
                    tp: { value: "Shared TP", suppress: false }
                    unsure: { suppress: false }
                  tier_2:
                    fp: { value: "Shared FP", suppress: false }
                    tp: { value: "Shared TP", suppress: false }
                    unsure: { suppress: false }
                sast:
                  suppression_exclusions:
                    - categories: ["Privacy Violation"]
                dast:
                  tag_id: "dast-tag"
                  mapping:
                    tier_1:
                      fp: { value: "DAST FP", suppress: true }
                      tp: { value: "DAST TP", suppress: false }
                      unsure: { suppress: false }
                    tier_2:
                      fp: { value: "DAST FP", suppress: false }
                      tp: { value: "DAST TP", suppress: false }
                      unsure: { suppress: false }
                """);

        TagMappingConfig config = ResourceUtil.loadYamlFile(yamlFile.toFile(), TagMappingConfig.class);
        TagMappingConfig sastConfig = config.resolveForSast();
        TagMappingConfig dastConfig = config.resolveForDast();

        assertEquals("shared-tag", sastConfig.getTag_id());
        assertEquals(Set.of("Shared FP", "Shared TP"), sastConfig.getMappedValues());
        assertTrue(sastConfig.isSuppressionExcluded(
                new TagMappingConfig.SuppressionExclusionContext("Privacy Violation")));
        assertEquals("dast-tag", dastConfig.getTag_id());
        assertEquals(Set.of("DAST FP", "DAST TP"), dastConfig.getMappedValues());
        assertFalse(dastConfig.hasSuppressionExclusions());
    }

    @Test
    void testSastNoneTagIdDisablesOnlySastOutputTag() throws Exception {
        Path yamlFile = tempDir.resolve("sast-none-tag-mapping.yaml");
        Files.writeString(yamlFile, """
                tag_id: "shared-tag"
                mapping:
                  tier_1:
                    fp: { value: "Shared FP", suppress: true }
                    tp: { value: "Shared TP", suppress: false }
                    unsure: { suppress: false }
                  tier_2:
                    fp: { value: "Shared FP", suppress: false }
                    tp: { value: "Shared TP", suppress: false }
                    unsure: { suppress: false }
                sast:
                  tag_id: "none"
                """);

        TagMappingConfig config = ResourceUtil.loadYamlFile(yamlFile.toFile(), TagMappingConfig.class);
        TagMappingConfig sastConfig = config.resolveForSast();
        TagMappingConfig dastConfig = config.resolveForDast();

        assertFalse(sastConfig.hasOutputTag());
        assertNull(sastConfig.getOutputTagId());
        assertEquals(Set.of(), sastConfig.getMappedValues());
        assertNull(sastConfig.getOutputTagValue(sastConfig.getResult(true, TagMappingConfig.ResultType.FP)));
        assertTrue(sastConfig.getResult(true, TagMappingConfig.ResultType.FP).getSuppress());
        assertEquals("shared-tag", dastConfig.getOutputTagId());
        assertEquals(Set.of("Shared FP", "Shared TP"), dastConfig.getMappedValues());
    }

    @Test
    void testNoneTagIdVariantsAndOverridePrecedence() {
        TagMappingConfig config = createValidConfig();
        config.setTag_id(" NONE ");
        assertFalse(config.resolveForSast().hasOutputTag());
        assertFalse(config.resolveForDast().hasOutputTag());

        TagMappingConfig.ProductMapping sast = new TagMappingConfig.ProductMapping();
        sast.setTag_id("sast-tag");
        config.setSast(sast);
        assertEquals("sast-tag", config.resolveForSast().getOutputTagId());
        assertEquals("sast-tag", config.getSastOutputTagId());
        assertNull(config.resolveForDast().getOutputTagId());

        sast.setTag_id(" none ");
        config.setTag_id("root-tag");
        assertNull(config.getSastOutputTagId());
        sast.setTag_id(null);
        assertEquals("root-tag", config.getSastOutputTagId());

        config.setSast(null);
        config.setTag_id(" ");
        assertThrows(AviatorSimpleException.class, config::resolveForSast);
        config.setTag_id(null);
        assertThrows(AviatorSimpleException.class, config::resolveForSast);
    }

    @Test
    void testLegacyFlatConfigResolvesForBothProducts() {
        TagMappingConfig config = createValidConfig();

        assertEquals(config.getMapping(), config.resolveForSast().getMapping());
        assertEquals(config.getMapping(), config.resolveForDast().getMapping());
    }

    @Test
    void testNullSuppressionExclusionsResolveAsEmpty() throws Exception {
        Path yamlFile = tempDir.resolve("null-exclusions-tag-mapping.yaml");
        Files.writeString(yamlFile, """
                suppression_exclusions: null
                mapping:
                  tier_1:
                    fp: { suppress: true }
                    tp: { suppress: false }
                    unsure: { suppress: false }
                  tier_2:
                    fp: { suppress: false }
                    tp: { suppress: false }
                    unsure: { suppress: false }
                """);

        TagMappingConfig config = ResourceUtil.loadYamlFile(yamlFile.toFile(), TagMappingConfig.class);

        assertFalse(config.resolveForSast().hasSuppressionExclusions());
        assertFalse(config.resolveForDast().hasSuppressionExclusions());
    }

      @Test
      void testResolvesResultsAndMappedValues() {
        TagMappingConfig config = createValidConfig();

        assertTrue(config.getResult(true, TagMappingConfig.ResultType.FP).getSuppress());
        assertFalse(config.getResult(false, TagMappingConfig.ResultType.FP).getSuppress());
        assertEquals(Set.of("Not an Issue", "Exploitable"), config.getMappedValues());
      }

      @Test
      void testDastValidationRejectsSuppressionExclusions() {
        TagMappingConfig config = createValidConfig();
        config.setSuppression_exclusions(new ArrayList<>(List.of(createSuppressionExclusion("Privacy Violation"))));

        AviatorSimpleException exception = assertThrows(AviatorSimpleException.class, config::validateForDast);

        assertEquals(
          "Invalid DAST tag mapping configuration: suppression_exclusions are not supported",
          exception.getMessage());
      }

    private TagMappingConfig createValidConfig() {
        TagMappingConfig config = new TagMappingConfig();
        TagMappingConfig.Mapping mapping = new TagMappingConfig.Mapping();
        mapping.setTier_1(createTier(true));
        mapping.setTier_2(createTier(false));
        config.setMapping(mapping);
        return config;
    }

    private TagMappingConfig.Tier createTier(boolean suppressFalsePositives) {
        TagMappingConfig.Tier tier = new TagMappingConfig.Tier();
        tier.setFp(createResult("Not an Issue", suppressFalsePositives));
        tier.setTp(createResult("Exploitable", false));
        tier.setUnsure(createResult(null, false));
        return tier;
    }

    private TagMappingConfig.Result createResult(String value, boolean suppress) {
        TagMappingConfig.Result result = new TagMappingConfig.Result();
        result.setValue(value);
        result.setSuppress(suppress);
        return result;
    }

    private TagMappingConfig.SuppressionExclusion createSuppressionExclusion(String... categories) {
        TagMappingConfig.SuppressionExclusion suppressionExclusion = new TagMappingConfig.SuppressionExclusion();
        suppressionExclusion.setCategories(new ArrayList<>(List.of(categories)));
        return suppressionExclusion;
    }
}
