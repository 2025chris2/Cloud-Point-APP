package com.example.pointcloud.service;

import com.example.pointcloud.config.DeepSeekProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class DeepSeekChatService {
    private static final Logger log = LoggerFactory.getLogger(DeepSeekChatService.class);
    private final DeepSeekProperties properties;
    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate;

    public DeepSeekChatService(DeepSeekProperties properties, ObjectMapper objectMapper, RestTemplateBuilder builder) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        long timeout = properties.getTimeoutMs() != null ? properties.getTimeoutMs() : 60000L;
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofMillis(timeout))
                .setReadTimeout(Duration.ofMillis(timeout))
                .build();
    }

    public String chat(List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            throw new IllegalArgumentException("messages is required");
        }
        String apiKey = safeTrim(properties.getApiKey());
        if (apiKey.isEmpty()) {
            throw new IllegalStateException("DeepSeek API key is not configured");
        }

        String baseUrl = safeTrim(properties.getBaseUrl());
        if (baseUrl.isEmpty()) {
            baseUrl = "https://api.deepseek.com";
        }
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        String urlPrimary = baseUrl.endsWith("/v1") ? baseUrl + "/chat/completions" : baseUrl + "/v1/chat/completions";
        String urlFallback = baseUrl.endsWith("/v1") ? baseUrl.replace("/v1", "") + "/chat/completions" : baseUrl + "/chat/completions";

        List<Map<String, String>> payloadMessages = new ArrayList<>();
        String systemPrompt = safeTrim(properties.getSystemPrompt());
        if (!systemPrompt.isEmpty()) {
            payloadMessages.add(Map.of("role", "system", "content", systemPrompt));
        }
        for (ChatMessage message : messages) {
            if (message == null || safeTrim(message.content()).isEmpty()) {
                continue;
            }
            payloadMessages.add(Map.of("role", normalizeRole(message.role()), "content", message.content().trim()));
        }
        if (payloadMessages.isEmpty()) {
            throw new IllegalArgumentException("messages is required");
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", safeTrim(properties.getModel()).isEmpty() ? "deepseek-chat" : properties.getModel());
        body.put("messages", payloadMessages);
        body.put("temperature", properties.getTemperature() == null ? 0.7 : properties.getTemperature());
        body.put("max_tokens", properties.getMaxTokens() == null ? 1024 : properties.getMaxTokens());
        body.put("stream", false);

        log.info("DeepSeek request: model={}, messages={}, baseUrl={}", body.get("model"), payloadMessages.size(), baseUrl);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(apiKey);

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
        try {
            String raw = postForCompletion(urlPrimary, entity);
            String content = extractContent(raw);
            log.info("DeepSeek response OK (primary), chars={}", content.length());
            return content;
        } catch (HttpStatusCodeException ex) {
            if (ex.getStatusCode().value() == 404 || ex.getStatusCode().value() == 405) {
                try {
                    String raw = postForCompletion(urlFallback, entity);
                    String content = extractContent(raw);
                    log.info("DeepSeek response OK (fallback), chars={}", content.length());
                    return content;
                } catch (HttpStatusCodeException fallbackEx) {
                    String message = extractError(fallbackEx.getResponseBodyAsString());
                    log.warn("DeepSeek response error (fallback): status={}, body={}",
                            fallbackEx.getStatusCode().value(), abbreviate(fallbackEx.getResponseBodyAsString(), 800));
                    throw new IllegalStateException(message);
                }
            }
            String message = extractError(ex.getResponseBodyAsString());
            log.warn("DeepSeek response error (primary): status={}, body={}",
                    ex.getStatusCode().value(), abbreviate(ex.getResponseBodyAsString(), 800));
            throw new IllegalStateException(message);
        } catch (Exception ex) {
            log.error("DeepSeek request failed: {}", ex.getMessage(), ex);
            throw new IllegalStateException("DeepSeek request failed: " + ex.getMessage(), ex);
        }
    }

    private String postForCompletion(String url, HttpEntity<Map<String, Object>> entity) {
        ResponseEntity<String> response = restTemplate.postForEntity(url, entity, String.class);
        return response.getBody();
    }

    private String extractContent(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        try {
            JsonNode root = objectMapper.readTree(raw);
            JsonNode contentNode = root.path("choices").path(0).path("message").path("content");
            if (!contentNode.isMissingNode()) {
                return contentNode.asText("");
            }
            JsonNode textNode = root.path("choices").path(0).path("text");
            return textNode.isMissingNode() ? "" : textNode.asText("");
        } catch (Exception e) {
            return "";
        }
    }

    private String extractError(String raw) {
        if (raw == null || raw.isBlank()) {
            return "DeepSeek request failed";
        }
        try {
            JsonNode root = objectMapper.readTree(raw);
            JsonNode errorNode = root.path("error").path("message");
            if (!errorNode.isMissingNode()) {
                return errorNode.asText("DeepSeek request failed");
            }
            JsonNode messageNode = root.path("message");
            if (!messageNode.isMissingNode()) {
                return messageNode.asText("DeepSeek request failed");
            }
        } catch (Exception ignored) {
        }
        return "DeepSeek request failed";
    }

    private String abbreviate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() <= maxLength) {
            return trimmed;
        }
        return trimmed.substring(0, maxLength) + "...";
    }

    private String normalizeRole(String role) {
        String normalized = safeTrim(role).toLowerCase();
        if ("assistant".equals(normalized) || "system".equals(normalized)) {
            return normalized;
        }
        return "user";
    }

    private String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }

    public record ChatMessage(String role, String content) {
    }
}
