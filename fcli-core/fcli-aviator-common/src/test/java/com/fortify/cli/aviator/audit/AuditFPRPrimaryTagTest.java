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
package com.fortify.cli.aviator.audit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.fortify.cli.aviator._common.exception.AviatorSimpleException;
import com.fortify.cli.aviator.config.TagMappingConfig;
import com.fortify.cli.aviator.util.Constants;
import com.fortify.cli.aviator.util.ResourceUtil;
import com.fortify.cli.common.fpr.filter.FilterTemplate;
import com.fortify.cli.common.fpr.filter.PrimaryTag;
import com.fortify.cli.common.fpr.filter.TagDefinition;
import com.fortify.cli.common.fpr.filter.TagValue;

class AuditFPRPrimaryTagTest {
    private static final String PRIMARY_GUID = "eff11785-369a-4b8f-9c6a-eb1e388c17b1";

    @Test
    void predictionOnlyYamlDoesNotRequireAMappedTargetOrValues() {
        TagMappingConfig mapping = ResourceUtil.loadYamlResource("prediction_only_tag_mapping.yaml", TagMappingConfig.class)
                .resolveForSast();
        assertTrue(mapping.getMappedValues().isEmpty());
        for (boolean tierOne : List.of(true, false)) {
            for (TagMappingConfig.ResultType type : TagMappingConfig.ResultType.values()) {
                assertNull(mapping.getResult(tierOne, type).getValue());
                assertEquals(Boolean.FALSE, mapping.getResult(tierOne, type).getSuppress());
            }
        }
        FilterTemplate template = template();
        assertDoesNotThrow(() -> AuditFPR.validateSastTags(template, PRIMARY_GUID, mapping),
                "The default output GUID need not exist when no values are mapped");
        template.getTagDefinitions().add(definition(Constants.ANALYSIS_TAG_ID, "Developer Status", List.of()));
        assertDoesNotThrow(() -> AuditFPR.validateSastTags(template, PRIMARY_GUID, mapping),
                "An incompatible output value list must not block prediction-only audit");
        mapping.setTag_id(null);
        assertDoesNotThrow(() -> AuditFPR.validateSastTags(template, PRIMARY_GUID, mapping.resolveForSast()));
        assertDoesNotThrow(() -> AuditFPR.validateSastTags(null, null, mapping),
                "Offline prediction-only has no SSC primary-metadata comparison");
    }

    @Test
    void rejectsReservedSastOutputTargets() {
        TagMappingConfig mapping = mapping("Custom result");
        mapping.setTag_id(Constants.AVIATOR_STATUS_TAG_ID);
        assertThrows(AviatorSimpleException.class, mapping::resolveForSast);
        mapping.setTag_id(Constants.AVIATOR_PREDICTION_TAG_ID);
        assertThrows(AviatorSimpleException.class, mapping::resolveForSast);
    }

    @Test
    void requiresMatchingReliablePrimaryMetadataForSscEvenWithSuppressionOnlyMapping() {
        TagMappingConfig mapping = mapping(null);
        FilterTemplate template = template();
        assertDoesNotThrow(() -> AuditFPR.validateSastTags(template, PRIMARY_GUID, mapping));
        assertThrows(AviatorSimpleException.class, () -> AuditFPR.validateSastTags(template, Constants.ANALYSIS_TAG_ID, mapping));
        template.setPrimaryTag(null);
        assertThrows(AviatorSimpleException.class, () -> AuditFPR.validateSastTags(template, PRIMARY_GUID, mapping));
        assertDoesNotThrow(() -> AuditFPR.validateSastTags(template, null, mapping),
                "Standalone FPR has no live SSC metadata to compare");
    }

    @Test
    void customerDefaultOutputDoesNotRedirectToDoNotSetPrimary() {
        FilterTemplate template = template();
        TagMappingConfig mapping = mapping(Constants.EXPLOITABLE);
        assertThrows(AviatorSimpleException.class, () -> AuditFPR.validateSastTags(template, PRIMARY_GUID, mapping));
        TagDefinition output = definition(Constants.ANALYSIS_TAG_ID, "Developer Status", List.of(Constants.EXPLOITABLE));
        template.getTagDefinitions().add(output);
        assertDoesNotThrow(() -> AuditFPR.validateSastTags(template, PRIMARY_GUID, mapping));
        output.getValues().clear();
        assertThrows(AviatorSimpleException.class, () -> AuditFPR.validateSastTags(template, PRIMARY_GUID, mapping));
    }

    @Test
    void explicitlyMappedCustomPrimaryRequiresItsOwnValues() {
        FilterTemplate template = template();
        TagMappingConfig mapping = mapping("Human decision");
        mapping.setTag_id(PRIMARY_GUID);
        assertDoesNotThrow(() -> AuditFPR.validateSastTags(template, PRIMARY_GUID, mapping));
        template.getTagDefinitions().add(definition(PRIMARY_GUID, "Duplicate", List.of("Human decision")));
        assertThrows(AviatorSimpleException.class, () -> AuditFPR.validateSastTags(template, PRIMARY_GUID, mapping));
    }

    private static FilterTemplate template() {
        FilterTemplate template = new FilterTemplate();
        PrimaryTag primary = new PrimaryTag();
        primary.setPrimaryTagGUID(PRIMARY_GUID);
        template.setPrimaryTag(primary);
        template.setTagDefinitions(new ArrayList<>(List.of(definition(PRIMARY_GUID, "Do Not Set", List.of("Human decision")))));
        return template;
    }

    private static TagDefinition definition(String guid, String name, List<String> values) {
        TagDefinition definition = new TagDefinition();
        definition.setId(guid);
        definition.setName(name);
        definition.setValueType("LIST");
        definition.setValues(new ArrayList<>(values.stream().map(value -> {
            TagValue tagValue = new TagValue();
            tagValue.setValue(value);
            return tagValue;
        }).toList()));
        return definition;
    }

    private static TagMappingConfig mapping(String value) {
        TagMappingConfig.Result result = new TagMappingConfig.Result();
        result.setValue(value);
        TagMappingConfig.Tier tier = new TagMappingConfig.Tier();
        tier.setFp(result);
        tier.setTp(result);
        tier.setUnsure(result);
        TagMappingConfig.Mapping tiers = new TagMappingConfig.Mapping();
        tiers.setTier_1(tier);
        tiers.setTier_2(tier);
        TagMappingConfig mapping = new TagMappingConfig();
        mapping.setMapping(tiers);
        return mapping.resolveForSast();
    }
}
