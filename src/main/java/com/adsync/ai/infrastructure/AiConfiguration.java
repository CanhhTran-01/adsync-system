package com.adsync.ai.infrastructure;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

@Configuration(proxyBeanMethods = false)
class AiConfiguration {
  @Bean
  ChatClient adsyncChatClient(ChatClient.Builder builder) {
    return builder.build();
  }

  @Bean
  static BeanFactoryPostProcessor aiProviderValidation(Environment environment) {
    // Kiểm tra cấu hình trước khi Spring AI khởi tạo client của nhà cung cấp đã chọn.
    return beanFactory -> {
      switch (environment.getRequiredProperty("spring.ai.model.chat")) {
        case "ollama" -> {}
        case "google-genai" ->
            requireApiKey(environment, "spring.ai.google.genai.api-key", "GEMINI_API_KEY");
        case "deepseek" ->
            requireApiKey(environment, "spring.ai.deepseek.api-key", "DEEPSEEK_API_KEY");
        default ->
            throw new IllegalStateException(
                "ADSYNC_AI_PROVIDER must be ollama, google-genai, or deepseek");
      }
    };
  }

  private static void requireApiKey(Environment environment, String property, String variable) {
    if (!StringUtils.hasText(environment.getProperty(property))) {
      throw new IllegalStateException("Set " + variable + " for the selected AI provider");
    }
  }
}
