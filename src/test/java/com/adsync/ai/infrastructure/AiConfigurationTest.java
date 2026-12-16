package com.adsync.ai.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.genai.Client;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.deepseek.DeepSeekChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.model.chat.client.autoconfigure.ChatClientAutoConfiguration;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekChatAutoConfiguration;
import org.springframework.ai.model.google.genai.autoconfigure.chat.GoogleGenAiChatAutoConfiguration;
import org.springframework.ai.model.ollama.autoconfigure.OllamaApiAutoConfiguration;
import org.springframework.ai.model.ollama.autoconfigure.OllamaChatAutoConfiguration;
import org.springframework.ai.model.ollama.autoconfigure.OllamaDecisionAutoConfiguration;
import org.springframework.ai.model.ollama.autoconfigure.OllamaEmbeddingAutoConfiguration;
import org.springframework.ai.model.tool.autoconfigure.ToolCallingAutoConfiguration;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.http.client.autoconfigure.HttpClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

class AiConfigurationTest {
  private final ApplicationContextRunner contextRunner =
      new ApplicationContextRunner(AiConfigurationTest::newContext)
          .withUserConfiguration(AiConfiguration.class)
          .withConfiguration(
              AutoConfigurations.of(
                  HttpClientAutoConfiguration.class,
                  ChatClientAutoConfiguration.class,
                  ToolCallingAutoConfiguration.class,
                  OllamaApiAutoConfiguration.class,
                  OllamaChatAutoConfiguration.class,
                  OllamaDecisionAutoConfiguration.class,
                  OllamaEmbeddingAutoConfiguration.class,
                  GoogleGenAiChatAutoConfiguration.class,
                  DeepSeekChatAutoConfiguration.class));

  @Test
  void defaultsToOllamaWithoutCloudCredentials() {
    contextRunner.run(
        context -> {
          assertThat(context)
              .hasSingleBean(ChatClient.class)
              .hasSingleBean(ChatModel.class)
              .doesNotHaveBean(EmbeddingModel.class)
              .doesNotHaveBean(DecisionModel.class);
          var model = context.getBean(ChatModel.class);
          assertThat(model).isInstanceOf(OllamaChatModel.class);
          assertThat(model.getOptions().getModel()).isEqualTo("qwen3.5:4b");
        });
  }

  @ParameterizedTest
  @MethodSource("providers")
  void selectsOneChatModelAndAppliesItsModelOverride(
      String provider, String keyProperty, String modelProperty, Class<? extends ChatModel> type) {
    contextRunner
        .withPropertyValues(
            "ADSYNC_AI_PROVIDER=" + provider,
            keyProperty + "=test-key",
            modelProperty + "=test-model")
        .run(
            context -> {
              assertThat(context).hasSingleBean(ChatClient.class).hasSingleBean(ChatModel.class);
              var model = context.getBean(ChatModel.class);
              assertThat(model).isInstanceOf(type);
              assertThat(model.getOptions().getModel()).isEqualTo("test-model");
            });
  }

  @ParameterizedTest
  @CsvSource({
    "google-genai,GEMINI_API_KEY,DEEPSEEK_API_KEY",
    "deepseek,DEEPSEEK_API_KEY,GEMINI_API_KEY"
  })
  void requiresTheSelectedCloudKey(String provider, String requiredKey, String otherKey) {
    contextRunner
        .withPropertyValues("ADSYNC_AI_PROVIDER=" + provider, otherKey + "=test-key")
        .run(
            context ->
                assertThat(context)
                    .hasFailed()
                    .getFailure()
                    .hasMessageContaining("Set " + requiredKey));
  }

  @Test
  void usesTheConfiguredHttpTimeoutForGeminiSdk() {
    contextRunner
        .withPropertyValues("ADSYNC_AI_PROVIDER=google-genai", "GEMINI_API_KEY=test-key")
        .run(
            context -> {
              assertThat(context).hasSingleBean(Client.class).hasBean("adsyncGeminiClient");
              assertThat(context.getBean(HttpClientSettings.class).readTimeout())
                  .isEqualTo(Duration.ofMinutes(5));
            });
  }

  @Test
  void rejectsAnUnknownProvider() {
    contextRunner
        .withPropertyValues("ADSYNC_AI_PROVIDER=unknown")
        .run(
            context ->
                assertThat(context)
                    .hasFailed()
                    .getFailure()
                    .hasMessageContaining(
                        "ADSYNC_AI_PROVIDER must be ollama, google-genai, or deepseek"));
  }

  private static Stream<Arguments> providers() {
    return Stream.of(
        Arguments.of("ollama", "GEMINI_API_KEY", "ADSYNC_OLLAMA_MODEL", OllamaChatModel.class),
        Arguments.of(
            "google-genai", "GEMINI_API_KEY", "ADSYNC_GEMINI_MODEL", GoogleGenAiChatModel.class),
        Arguments.of(
            "deepseek", "DEEPSEEK_API_KEY", "ADSYNC_DEEPSEEK_MODEL", DeepSeekChatModel.class));
  }

  private static AnnotationConfigApplicationContext newContext() {
    var context = new AnnotationConfigApplicationContext();
    var environment = new MockEnvironment();
    try {
      new YamlPropertySourceLoader()
          .load("application", new ClassPathResource("application.yaml"))
          .forEach(environment.getPropertySources()::addLast);
    } catch (IOException exception) {
      throw new UncheckedIOException(exception);
    }
    context.setEnvironment(environment);
    return context;
  }
}
