package com.adsync.device.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

class MosquittoDynamicSecurityClientTest {
  private final JsonMapper json = new JsonMapper();
  private final MosquittoDynamicSecurityClient client =
      new MosquittoDynamicSecurityClient(json, "tcp://127.0.0.1:1883", "provisioner-test-secret");

  @Test
  void createsDeviceAccountWithOnlyItsOwnRole() {
    UUID id = UUID.randomUUID();
    var command =
        json.readTree(
            client.encodeRequest(
                "createClient",
                client.createClientCommand(id, "device-test-secret"),
                "request-id"));
    var fields = command.path("commands").path(0);

    assertThat(fields.path("command").asString()).isEqualTo("createClient");
    assertThat(fields.path("correlationData").asString()).isEqualTo("request-id");
    assertThat(fields.path("username").asString()).isEqualTo(id.toString());
    assertThat(fields.path("password").asString()).isEqualTo("device-test-secret");
    assertThat(fields.path("roles").size()).isEqualTo(1);
    assertThat(fields.path("roles").path(0).path("rolename").asString()).isEqualTo("device-" + id);
  }

  @Test
  void createsRoleWithOnlyTheFourDeviceTopicPermissions() {
    UUID id = UUID.randomUUID();
    var payload =
        json.readTree(client.encodeRequest("createRole", client.createRoleCommand(id), "role-id"));
    var expected =
        json.readTree(
            """
            {
              "command": "createRole",
              "correlationData": "role-id",
              "rolename": "device-{id}",
              "acls": [
                {"acltype":"publishClientSend","topic":"adsync/devices/{id}/heartbeat","allow":true,"priority":0},
                {"acltype":"publishClientSend","topic":"adsync/devices/{id}/acknowledgements","allow":true,"priority":0},
                {"acltype":"subscribeLiteral","topic":"adsync/devices/{id}/commands","allow":true,"priority":0},
                {"acltype":"publishClientReceive","topic":"adsync/devices/{id}/commands","allow":true,"priority":0}
              ]
            }
            """
                .replace("{id}", id.toString()));

    assertThat(payload.path("commands").path(0)).isEqualTo(expected);
  }

  @Test
  void reusesAnExistingRoleWithTheSameAclsInADifferentOrder() {
    UUID id = UUID.randomUUID();
    var role = client.createRoleCommand(id);
    var acls = (ArrayNode) role.path("acls");
    acls.add(acls.remove(0));
    var command =
        json.createObjectNode().put("command", "getRole").put("correlationData", "role-id");
    command.putObject("data").set("role", role);
    var response = json.createObjectNode();
    response.putArray("responses").add(command);

    assertThat(client.readReply(json.writeValueAsBytes(response), "getRole", "role-id"))
        .hasValueSatisfying(
            reply -> assertThat(client.roleMatches(id, reply.data().path("role"))).isTrue());
  }

  @Test
  void rejectsARoleWithAnExtraPermission() {
    UUID id = UUID.randomUUID();
    var role = client.createRoleCommand(id);
    ((ArrayNode) role.path("acls"))
        .addObject()
        .put("acltype", "publishClientSend")
        .put("topic", "adsync/devices/+/heartbeat")
        .put("allow", true)
        .put("priority", 0);

    assertThat(client.roleMatches(id, role)).isFalse();
  }

  @Test
  void rejectsARoleWithAMissingOrChangedPermission() {
    UUID id = UUID.randomUUID();
    var role = client.createRoleCommand(id);
    ((ArrayNode) role.path("acls")).remove(0);
    assertThat(client.roleMatches(id, role)).isFalse();

    var changedRole = client.createRoleCommand(id);
    ((ObjectNode) changedRole.path("acls").path(0)).put("allow", false);
    assertThat(client.roleMatches(id, changedRole)).isFalse();
  }

  @Test
  void acceptsAnEnabledAccountWithOnlyItsDeviceRole() {
    UUID id = UUID.randomUUID();

    assertThat(client.accountMatches(id, deviceAccount(id))).isTrue();
  }

  @Test
  void rejectsAnAccountWithExtraPermissionsOrDisabledLogin() {
    UUID id = UUID.randomUUID();
    var extraRole = deviceAccount(id);
    ((ArrayNode) extraRole.path("roles")).addObject().put("rolename", "other-device");
    var extraGroup = deviceAccount(id);
    ((ArrayNode) extraGroup.path("groups")).addObject().put("groupname", "extra");
    var disabled = deviceAccount(id).put("disabled", true);

    assertThat(client.accountMatches(id, extraRole)).isFalse();
    assertThat(client.accountMatches(id, extraGroup)).isFalse();
    assertThat(client.accountMatches(id, disabled)).isFalse();
    assertThat(client.accountMatches(UUID.randomUUID(), deviceAccount(id))).isFalse();
  }

  @Test
  void readsSuccessOnlyForTheMatchingCommandAndCorrelationId() {
    var payload =
        bytes(
            """
            {"responses":[
              {"command":"createClient","correlationData":"other"},
              {"command":"getClient","correlationData":"request-id"},
              {"command":"createClient","correlationData":"request-id"}
            ]}
            """);

    assertThat(client.readReply(payload, "createClient", "request-id"))
        .hasValueSatisfying(result -> assertThat(result.error()).isNull());
    assertThat(client.readReply(payload, "createClient", "missing")).isEmpty();
    assertThat(client.readReply(payload, "createRole", "request-id")).isEmpty();
  }

  @Test
  void returnsTheBrokerRejection() {
    var payload =
        bytes(
            """
            {"responses":[{"command":"createClient","correlationData":"request-id","error":"Client already exists"}]}
            """);

    assertThat(client.readReply(payload, "createClient", "request-id"))
        .hasValueSatisfying(
            result -> assertThat(result.error()).isEqualTo("Client already exists"));
  }

  @Test
  void ignoresInvalidResponses() {
    assertThat(client.readReply(bytes("not json"), "createClient", "request-id")).isEmpty();
    var payload =
        bytes(
            """
            {"responses":[{"command":"createClient","correlationData":"request-id","error":123}]}
            """);
    assertThat(client.readReply(payload, "createClient", "request-id")).isEmpty();
  }

  @Test
  void failsBeforeConnectingWhenProvisioningCredentialsAreMissing() {
    var unconfigured = new MosquittoDynamicSecurityClient(json, "tcp://127.0.0.1:1883", "");

    assertThatThrownBy(() -> unconfigured.createClient(UUID.randomUUID(), "device-test-secret"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("MQTT provisioning credentials are missing");
  }

  private ObjectNode deviceAccount(UUID id) {
    var account = json.createObjectNode().put("username", id.toString());
    account.putArray("roles").addObject().put("rolename", "device-" + id).put("priority", 0);
    account.putArray("groups");
    return account;
  }

  private static byte[] bytes(String json) {
    return json.getBytes(StandardCharsets.UTF_8);
  }
}
