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
package com.fortify.cli.fod.access_control.cli.cmd;

import java.util.ArrayList;

import org.apache.commons.lang3.StringUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fortify.cli.common.cli.util.CommandGroup;
import com.fortify.cli.common.log.LogSensitivityLevel;
import com.fortify.cli.common.log.MaskValue;
import com.fortify.cli.common.output.cli.mixin.OutputHelperMixins;
import com.fortify.cli.common.output.transform.IActionCommandResultSupplier;
import com.fortify.cli.common.output.transform.IRecordTransformer;
import com.fortify.cli.common.variable.DefaultVariablePropertyName;
import com.fortify.cli.fod._common.output.cli.cmd.AbstractFoDJsonNodeOutputCommand;
import com.fortify.cli.fod.access_control.cli.mixin.FoDUserResolverMixin;
import com.fortify.cli.fod.access_control.helper.FoDUserDescriptor;
import com.fortify.cli.fod.access_control.helper.FoDUserGroupHelper;
import com.fortify.cli.fod.access_control.helper.FoDUserHelper;
import com.fortify.cli.fod.access_control.helper.FoDUserUpdateRequest;
import com.fortify.cli.fod.app.helper.FoDAppHelper;

import kong.unirest.UnirestInstance;
import lombok.Getter;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;

@Command(name = "update-user") @CommandGroup("user")
@DefaultVariablePropertyName("userId")
public class FoDUserUpdateCommand extends AbstractFoDJsonNodeOutputCommand implements IRecordTransformer, IActionCommandResultSupplier {
    @Getter @Mixin private OutputHelperMixins.TableNoQuery outputHelper;
    @Mixin private FoDUserResolverMixin.PositionalParameter userResolver;

    @Option(names = {"--email"})
    private String email;
    @Option(names = {"--firstname"})
    private String firstName;
    @Option(names = {"--lastname"})
    private String lastName;
    @Option(names = {"--phone", "--phone-number"})
    private String phoneNumber;
    @MaskValue(sensitivity = LogSensitivityLevel.high, description = "USER PASSWORD")
    @Option(names = {"--password"})
    private String password;
    @Option(names = {"--role"})
    private String roleNameOrId;
    @Option(names = {"--password-never-expires"})
    private Boolean passwordNeverExpires = false;
    @Option(names = {"--suspended"})
    private Boolean isSuspended = false;
    @Option(names = {"--must-change"})
    private Boolean mustChange = false;
    @Option(names = {"--add-groups"}, required = false, split = ",", descriptionKey = "fcli.fod.group.group-names-or-ids")
    private ArrayList<String> addUserGroups;
    @Option(names = {"--remove-groups"}, required = false, split = ",", descriptionKey = "fcli.fod.group.group-names-or-ids")
    private ArrayList<String> removeUserGroups;
    @Option(names = {"--add-apps", "--add-applications"}, required = false, split = ",", descriptionKey = "fcli.fod.app.app-names-or-ids")
    private ArrayList<String> addApplications;
    @Option(names = {"--remove-apps", "--remove-applications"}, required = false, split = ",", descriptionKey = "fcli.fod.app.app-names-or-ids")
    private ArrayList<String> removeApplications;

    @Override
    public JsonNode getJsonNode(UnirestInstance unirest) {
        validate();

        FoDUserDescriptor userDescriptor = userResolver.getUserDescriptor(unirest);
        int roleId = (roleNameOrId != null && !roleNameOrId.isEmpty())
                ? Integer.parseInt(FoDUserHelper.getRoleDescriptor(unirest, roleNameOrId).getValue())
                : userDescriptor.getRoleId();

        FoDUserUpdateRequest userUpdateRequest = FoDUserUpdateRequest.builder()
                .email(StringUtils.isNotBlank(email) ? email : userDescriptor.getEmail())
                .firstName(StringUtils.isNotBlank(firstName) ? firstName : userDescriptor.getFirstName())
                .lastName(StringUtils.isNotBlank(lastName) ? lastName : userDescriptor.getLastName())
                .phoneNumber(StringUtils.isNotBlank(phoneNumber) ? phoneNumber : userDescriptor.getPhoneNumber())
                .roleId(roleId)
                .passwordNeverExpires(passwordNeverExpires)
                .isSuspended(isSuspended)
                .mustChange(mustChange).build();

        if (StringUtils.isNotBlank(password)) {
            userUpdateRequest.setPassword(password);
        }
        if (addUserGroups != null && addUserGroups.size() > 0) {
            userUpdateRequest.setAddUserGroups(FoDUserGroupHelper.getUserGroupsNode(unirest, addUserGroups));
        }
        if (removeUserGroups != null && removeUserGroups.size() > 0) {
            userUpdateRequest.setRemoveUserGroups(FoDUserGroupHelper.getUserGroupsNode(unirest, removeUserGroups));
        }
        if (addApplications != null && addApplications.size() > 0) {
            userUpdateRequest.setAddApplications(FoDAppHelper.getApplicationsNode(unirest, addApplications));
        }
        if (removeApplications != null && removeApplications.size() > 0) {
            userUpdateRequest.setRemoveApplications(FoDAppHelper.getApplicationsNode(unirest, removeApplications));
        }

        return FoDUserHelper.updateUser(unirest, userDescriptor.getUserId(), userUpdateRequest).asJsonNode();
    }

    private void validate() {

    }

    @Override
    public JsonNode transformRecord(JsonNode record) {
        return FoDUserHelper.renameFields(record);
    }

    @Override
    public String getActionCommandResult() {
        return "REQUESTED";
    }

    @Override
    public boolean isSingular() {
        return true;
    }

}
