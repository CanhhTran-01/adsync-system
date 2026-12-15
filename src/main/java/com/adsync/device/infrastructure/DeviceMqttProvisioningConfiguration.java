package com.adsync.device.infrastructure;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
    prefix = "adsync.device.mqtt",
    name = "provisioning-enabled",
    havingValue = "true")
class DeviceMqttProvisioningConfiguration {
  static final String SCHEDULER_NAME = "deviceMqttProvisioningScheduler";

  @Bean
  DeviceMqttProvisioningWorker deviceMqttProvisioningWorker(
      JpaDevices devices,
      DeviceMqttProvisioning provisioning,
      @Value("${adsync.device.mqtt.provisioner-password}") String provisionerPassword,
      @Value("${adsync.device.mqtt.credential-key}") String credentialKey) {
    if (provisionerPassword.isBlank() || credentialKey.isBlank()) {
      throw new IllegalStateException(
          "Automatic MQTT provisioning requires ADSYNC_MQTT_PROVISIONER_PASSWORD and ADSYNC_MQTT_CREDENTIAL_KEY");
    }
    return new DeviceMqttProvisioningWorker(devices, provisioning);
  }

  @Bean(name = SCHEDULER_NAME, defaultCandidate = false)
  ThreadPoolTaskScheduler deviceMqttProvisioningScheduler() {
    var scheduler = new ThreadPoolTaskScheduler();
    scheduler.setThreadNamePrefix("mqtt-provisioning-");
    return scheduler;
  }
}
