package com.intavern.testconsole;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.generation.GenerationCancellation;
import com.intavern.generation.NarrativeModelClient.GenerationResponse;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class JavaHttpEphemeralProviderTransport implements EphemeralProviderTransport {

  private final ObjectMapper objectMapper;
  private final ModelEndpointPolicy endpointPolicy;

  @Autowired
  public JavaHttpEphemeralProviderTransport(ObjectMapper objectMapper) {
    this(objectMapper, new ModelEndpointPolicy());
  }

  JavaHttpEphemeralProviderTransport(ObjectMapper objectMapper, ModelEndpointPolicy endpointPolicy) {
    this.objectMapper = objectMapper;
    this.endpointPolicy = endpointPolicy;
  }

  @Override
  public EphemeralProviderProbe probe(EphemeralModelProfile profile, char[] credential) {
    long startedAt = System.nanoTime();
    ProviderHttpResult result = execute(
      profile,
      credential,
      "Reply with OK",
      4,
      new GenerationCancellation()
    );
    return new EphemeralProviderProbe(
      profile.revisionId(),
      profile.model(),
      result.statusCode(),
      Duration.ofNanos(System.nanoTime() - startedAt).toMillis()
    );
  }

  @Override
  public GenerationResponse generate(
    EphemeralModelProfile profile,
    char[] credential,
    String prompt,
    GenerationCancellation cancellation
  ) {
    ProviderHttpResult result = execute(profile, credential, prompt, 1024, cancellation);
    if (result.statusCode() < 200 || result.statusCode() >= 300) {
      throw new ScenarioModelException("Temporary provider generation failed");
    }
    try {
      JsonNode response = objectMapper.readTree(result.body());
      String output = response.at("/choices/0/message/content").asText("");
      if (output.isBlank()) {
        throw new ScenarioModelException("Temporary provider returned no generated content");
      }
      return new GenerationResponse(
        output,
        response.path("model").asText(profile.model()),
        response.at("/usage/prompt_tokens").asInt(0),
        response.at("/usage/completion_tokens").asInt(0)
      );
    } catch (JsonProcessingException exception) {
      throw new ScenarioModelException("Temporary provider returned malformed JSON");
    }
  }

  private ProviderHttpResult execute(
    EphemeralModelProfile profile,
    char[] credential,
    String prompt,
    int maxTokens,
    GenerationCancellation cancellation
  ) {
    ResolvedPublicEndpoint resolved = endpointPolicy.resolvePublicHttps(profile.baseUrl().toString());
    URI endpoint = URI.create(stripTrailingSlash(resolved.uri().toString()) + "/chat/completions");
    String body = requestBody(profile.model(), prompt, maxTokens);
    HttpPost request = new HttpPost(endpoint);
    request.setHeader("Authorization", "Bearer " + new String(credential));
    request.setEntity(new StringEntity(body, ContentType.APPLICATION_JSON));
    request.setConfig(RequestConfig.custom()
      .setConnectTimeout(Timeout.ofSeconds(10))
      .setResponseTimeout(Timeout.ofSeconds(30))
      .build());
    cancellation.onCancellation(request::cancel);
    if (cancellation.isCancellationRequested()) {
      throw new ScenarioModelException("Temporary provider generation was cancelled");
    }

    var connectionManager = PoolingHttpClientConnectionManagerBuilder.create()
      .setDnsResolver(new PinnedDnsResolver(resolved))
      .build();
    try (CloseableHttpClient client = HttpClients.custom()
      .setConnectionManager(connectionManager)
      .disableRedirectHandling()
      .build()) {
      return client.execute(request, response -> new ProviderHttpResult(
        response.getCode(),
        response.getEntity() == null
          ? ""
          : EntityUtils.toString(response.getEntity(), StandardCharsets.UTF_8)
      ));
    } catch (IOException exception) {
      if (cancellation.isCancellationRequested()) {
        throw new ScenarioModelException("Temporary provider generation was cancelled");
      }
      throw new ScenarioModelException("Temporary provider request failed");
    }
  }

  private String requestBody(String model, String prompt, int maxTokens) {
    try {
      return objectMapper.writeValueAsString(Map.of(
        "model", model,
        "messages", List.of(Map.of("role", "user", "content", prompt)),
        "max_tokens", maxTokens,
        "temperature", 0
      ));
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Unable to encode temporary provider request", exception);
    }
  }

  private String stripTrailingSlash(String value) {
    return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
  }

  private record ProviderHttpResult(int statusCode, String body) {
  }
}
