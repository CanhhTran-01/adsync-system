package com.adsync.device.api;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
class SimulatorPages implements WebMvcConfigurer {
  @Override
  public void addViewControllers(ViewControllerRegistry registry) {
    registry.addRedirectViewController("/simulator", "/simulator/index.html");
    registry.addRedirectViewController("/simulator/", "/simulator/index.html");
    registry.addRedirectViewController(
        "/simulator_1/index.html", "/simulator/simulator_1/index.html");
    registry.addRedirectViewController(
        "/simulator_2/index.html", "/simulator/simulator_2/index.html");
  }
}
