package com.adsync.device.infrastructure;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.domain.Device.CommandType;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.Arrays;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Slf4j
@Component
class DeviceMqttTransport implements MqttCallback {
  private final DeviceMqttMessages messages;
  private final String brokerUrl;
  private final MqttConnectOptions options;
  private final int maxSchedulePayloadBytes;
  private MqttClient client;
  private volatile boolean subscribed;
  private Integer lastError;

  DeviceMqttTransport(
      DeviceMqttMessages messages,
      @Value("${adsync.device.mqtt.broker-url}") String brokerUrl,
      @Value("${adsync.device.mqtt.password}") String password,
      @Value("${adsync.device.mqtt.max-schedule-payload-bytes}") int maxSchedulePayloadBytes) {
    this.messages = messages;
    this.brokerUrl = brokerUrl;
    this.maxSchedulePayloadBytes = maxSchedulePayloadBytes;
    options = new MqttConnectOptions();
    options.setMqttVersion(MqttConnectOptions.MQTT_VERSION_3_1_1);
    options.setUserName("adsync-backend");
    if (!password.isBlank()) {
      options.setPassword(password.toCharArray());
    }
    options.setCleanSession(false);
    options.setKeepAliveInterval(15);
    options.setConnectionTimeout(2);
  }

  boolean connect() {
    if (options.getPassword() == null) {
      return false;
    }
    try {
      if (client == null) {
        client = new MqttClient(brokerUrl, "adsync-backend", new MemoryPersistence());
        client.setTimeToWait(2_500);
        client.setCallback(this);
      }
      if (!client.isConnected()) {
        subscribed = false;
        client.connect(options);
      }
      if (!subscribed) {
        subscribe();
      }
      lastError = null;
      return true;
    } catch (MqttException error) {
      if (lastError == null || lastError != error.getReasonCode()) {
        log.warn("Không kết nối được MQTT, mã lỗi {}", error.getReasonCode());
      }
      lastError = error.getReasonCode();
      return false;
    }
  }

  private void subscribe() throws MqttException {
    String[] topics = {
      DeviceMqttMessages.TOPIC_PREFIX + "+/heartbeat",
      DeviceMqttMessages.TOPIC_PREFIX + "+/acknowledgements"
    };
    var token = client.subscribeWithResponse(topics, new int[] {1, 1});
    if (Arrays.stream(token.getGrantedQos()).anyMatch(qos -> qos != 1)) {
      throw new MqttException(MqttException.REASON_CODE_SUBSCRIBE_FAILED);
    }
    subscribed = true;
  }

  void publish(DeviceMqttMessages.CommandMessage command) throws MqttException {
    byte[] payload = messages.encode(command);
    if (command.type() == CommandType.PUBLISH_SCHEDULE
        && payload.length > maxSchedulePayloadBytes) {
      throw new AppException(ErrorCode.COMMAND_PAYLOAD_TOO_LARGE);
    }
    String topic = DeviceMqttMessages.TOPIC_PREFIX + command.deviceId() + "/commands";
    client.publish(topic, payload, 1, false);
  }

  @Override
  public void connectionLost(Throwable cause) {
    subscribed = false;
  }

  @Override
  public void messageArrived(String topic, MqttMessage message) {
    messages.receive(topic, message, Instant.now());
  }

  @Override
  public void deliveryComplete(IMqttDeliveryToken token) {}

  @PreDestroy
  void close() throws MqttException {
    if (client != null) {
      try {
        if (client.isConnected()) {
          client.disconnect();
        }
      } finally {
        client.close(true);
      }
    }
  }
}
