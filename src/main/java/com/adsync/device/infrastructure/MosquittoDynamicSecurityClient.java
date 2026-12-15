package com.adsync.device.infrastructure;

import java.util.HashSet;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@Slf4j
@Component
class MosquittoDynamicSecurityClient {
  private static final String PROVISIONER = "adsync-provisioner";
  private static final String COMMAND_TOPIC = "$CONTROL/dynamic-security/v1";
  private static final String RESPONSE_TOPIC = COMMAND_TOPIC + "/response";
  private static final String CREATE_CLIENT = "createClient";
  private static final String CREATE_ROLE = "createRole";
  private static final String GET_CLIENT = "getClient";
  private static final String GET_ROLE = "getRole";
  private static final String CLIENT_ALREADY_EXISTS = "Client already exists";
  private static final String ROLE_ALREADY_EXISTS = "Role already exists";
  private static final String INTERNAL_ERROR = "Internal error";
  private static final int QOS = 1;
  private static final long TIMEOUT_MILLIS = 2_500;

  private final ObjectMapper json;
  private final String brokerUrl;
  private final String provisionerPassword;

  MosquittoDynamicSecurityClient(
      ObjectMapper json,
      @Value("${adsync.device.mqtt.provisioner-url}") String brokerUrl,
      @Value("${adsync.device.mqtt.provisioner-password}") String provisionerPassword) {
    this.json = json;
    this.brokerUrl = brokerUrl;
    this.provisionerPassword = provisionerPassword;
  }

  synchronized CreateClientResult createClient(UUID deviceId, String password)
      throws MqttException, InterruptedException, TimeoutException {
    if (provisionerPassword.isBlank()) {
      throw new IllegalStateException("MQTT provisioning credentials are missing");
    }
    if (password == null || password.isBlank()) {
      throw new IllegalArgumentException("Device MQTT password is required");
    }

    var role = request(CREATE_ROLE, createRoleCommand(deviceId));
    if (ROLE_ALREADY_EXISTS.equals(role.error())) {
      // Khi thử lại, chỉ dùng role có đúng các quyền dành cho thiết bị này.
      role = request(GET_ROLE, json.createObjectNode().put("rolename", roleName(deviceId)));
      if (role.error() == null && !roleMatches(deviceId, role.data().path("role"))) {
        return new CreateClientResult("Existing MQTT device role has unexpected ACLs");
      }
    }
    if (role.error() != null) {
      return new CreateClientResult(role.error());
    }
    var account = request(CREATE_CLIENT, createClientCommand(deviceId, password));
    return new CreateClientResult(account.error());
  }

  synchronized ExistingClientVerification verifyExistingClient(UUID deviceId, String password)
      throws MqttException, InterruptedException, TimeoutException {
    var reply = request(GET_CLIENT, json.createObjectNode().put("username", deviceId.toString()));
    if (reply.error() != null) {
      return ExistingClientVerification.RETRY;
    }
    if (!accountMatches(deviceId, reply.data().path("client"))) {
      return ExistingClientVerification.MISMATCH;
    }
    return passwordAuthenticates(deviceId, password)
        ? ExistingClientVerification.MATCH
        : ExistingClientVerification.MISMATCH;
  }

  boolean accountMatches(UUID deviceId, JsonNode account) {
    var disabled = account.path("disabled");
    var roles = account.path("roles");
    var groups = account.path("groups");
    return deviceId.toString().equals(account.path("username").asString(""))
        && (disabled.isMissingNode() || (disabled.isBoolean() && !disabled.asBoolean()))
        && roles.isArray()
        && roles.size() == 1
        && roleName(deviceId).equals(roles.path(0).path("rolename").asString(""))
        && groups.isArray()
        && groups.isEmpty();
  }

  private boolean passwordAuthenticates(UUID deviceId, String password) throws MqttException {
    String username = deviceId.toString();
    var client = new MqttClient(brokerUrl, username, new MemoryPersistence());
    try {
      client.setTimeToWait(TIMEOUT_MILLIS);
      client.connect(connectOptions(username, password));
      return true;
    } catch (MqttException error) {
      return switch (error.getReasonCode()) {
        case MqttException.REASON_CODE_INVALID_CLIENT_ID,
            MqttException.REASON_CODE_FAILED_AUTHENTICATION,
            MqttException.REASON_CODE_NOT_AUTHORIZED ->
            false;
        default -> throw error;
      };
    } finally {
      close(client);
    }
  }

  private CommandReply request(String commandName, ObjectNode command)
      throws MqttException, InterruptedException, TimeoutException {
    // Đăng ký nhận phản hồi trước khi gửi lệnh để tránh bỏ lỡ phản hồi đến sớm.
    String correlationId = UUID.randomUUID().toString();
    var replies = new ArrayBlockingQueue<CommandReply>(1);
    var client = new MqttClient(brokerUrl, PROVISIONER, new MemoryPersistence());
    try {
      client.setTimeToWait(TIMEOUT_MILLIS);
      client.connect(connectOptions(PROVISIONER, provisionerPassword));
      var subscription =
          client.subscribeWithResponse(
              RESPONSE_TOPIC,
              QOS,
              (topic, message) -> {
                if (!message.isRetained()) {
                  readReply(message.getPayload(), commandName, correlationId)
                      .ifPresent(replies::offer);
                }
              });
      if (subscription.getGrantedQos()[0] != QOS) {
        throw new MqttException(MqttException.REASON_CODE_SUBSCRIBE_FAILED);
      }
      client.publish(COMMAND_TOPIC, encodeRequest(commandName, command, correlationId), QOS, false);

      var result = replies.poll(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
      if (result == null) {
        throw new TimeoutException("Mosquitto did not confirm " + commandName);
      }
      return result;
    } finally {
      close(client);
    }
  }

  ObjectNode createClientCommand(UUID deviceId, String password) {
    var command =
        json.createObjectNode().put("username", deviceId.toString()).put("password", password);
    command.putArray("roles").addObject().put("rolename", roleName(deviceId)).put("priority", 0);
    return command;
  }

  ObjectNode createRoleCommand(UUID deviceId) {
    var command = json.createObjectNode().put("rolename", roleName(deviceId));
    command.set("acls", deviceAcls(deviceId));
    return command;
  }

  boolean roleMatches(UUID deviceId, JsonNode role) {
    var acls = role.path("acls");
    if (!roleName(deviceId).equals(role.path("rolename").asString("")) || !acls.isArray()) {
      return false;
    }
    var expected = new HashSet<JsonNode>();
    deviceAcls(deviceId).forEach(expected::add);
    for (var acl : acls) {
      if (!expected.remove(acl)) {
        return false;
      }
    }
    return expected.isEmpty();
  }

  private ArrayNode deviceAcls(UUID deviceId) {
    String topic = DeviceMqttMessages.TOPIC_PREFIX + deviceId + "/";
    return json.createArrayNode()
        .add(allow("publishClientSend", topic + "heartbeat"))
        .add(allow("publishClientSend", topic + "acknowledgements"))
        .add(allow("subscribeLiteral", topic + "commands"))
        .add(allow("publishClientReceive", topic + "commands"));
  }

  private ObjectNode allow(String aclType, String topic) {
    return json.createObjectNode()
        .put("acltype", aclType)
        .put("topic", topic)
        .put("allow", true)
        .put("priority", 0);
  }

  private static String roleName(UUID deviceId) {
    return "device-" + deviceId;
  }

  byte[] encodeRequest(String commandName, ObjectNode command, String correlationId) {
    var request = json.createObjectNode();
    request
        .putArray("commands")
        .add(command.put("command", commandName).put("correlationData", correlationId));
    return json.writeValueAsBytes(request);
  }

  Optional<CommandReply> readReply(byte[] payload, String commandName, String correlationId) {
    try {
      for (var response : json.readTree(payload).path("responses")) {
        if (correlationId.equals(response.path("correlationData").asString(""))
            && commandName.equals(response.path("command").asString(""))) {
          var error = response.path("error");
          if (error.isMissingNode() || error.isString()) {
            return Optional.of(new CommandReply(error.asString(null), response.path("data")));
          }
        }
      }
    } catch (JacksonException ignored) {
      // Bỏ qua phản hồi không đọc được trên topic phản hồi dùng chung.
    }
    return Optional.empty();
  }

  private MqttConnectOptions connectOptions(String username, String password) {
    var options = new MqttConnectOptions();
    options.setMqttVersion(MqttConnectOptions.MQTT_VERSION_3_1_1);
    options.setUserName(username);
    options.setPassword(password.toCharArray());
    options.setCleanSession(true);
    options.setConnectionTimeout(2);
    return options;
  }

  private void close(MqttClient client) {
    try {
      try {
        if (client.isConnected()) {
          client.disconnect(0);
        }
      } finally {
        client.close(true);
      }
    } catch (MqttException error) {
      log.warn("Không đóng được kết nối cấp tài khoản MQTT, mã lỗi {}", error.getReasonCode());
    }
  }

  record CreateClientResult(String error) {
    boolean succeeded() {
      return error == null;
    }

    boolean alreadyExists() {
      return CLIENT_ALREADY_EXISTS.equals(error);
    }

    boolean retryable() {
      return INTERNAL_ERROR.equals(error);
    }
  }

  enum ExistingClientVerification {
    MATCH,
    MISMATCH,
    RETRY
  }

  record CommandReply(String error, JsonNode data) {}
}
