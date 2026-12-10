package com.ycsopen.sms.core.service.delivery;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.Set;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Configured HTTP upstream connector. Payload is intentionally narrow and idempotency-keyed. */
@Component
@ConditionalOnProperty(prefix = "ycsopen.sms.upstream-http", name = "enabled", havingValue = "true")
public class HttpSmsUpstreamProviderClient implements SmsUpstreamProviderClient {
    private final RestClient client;
    private final String path;
    private final ObjectMapper json;

    public HttpSmsUpstreamProviderClient(
            @Value("${ycsopen.sms.upstream-http.base-url:}") String baseUrl,
            @Value("${ycsopen.sms.upstream-http.path:/messages}") String path,
            @Value("${ycsopen.sms.upstream-http.timeout-ms:1000}") int timeoutMs,
            ObjectMapper json) {
        if (baseUrl == null || baseUrl.isBlank() || path == null || path.isBlank() || timeoutMs < 1) {
            throw new IllegalArgumentException("sms upstream HTTP configuration is invalid");
        }
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(timeoutMs);
        requests.setReadTimeout(timeoutMs);
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(requests).build();
        this.path = path;
        this.json = json;
    }

    @Override
    public ProviderSubmitResult submit(ProviderSubmitRequest request) {
        try {
            String response = client.post().uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Idempotency-Key", request.idempotencyKey())
                    .body(Map.of(
                            "messageId", request.messageId(),
                            "tenantId", request.tenantId(),
                            "taskId", request.taskId(),
                            "channelId", request.channelId(),
                            "recipient", request.recipient(),
                            "content", request.content()))
                    .retrieve()
                    .body(String.class);
            JsonNode root = json.readTree(response == null ? "{}" : response);
            String providerMessageId = text(root, "providerMessageId");
            String status = text(root, "status");
            if ("REJECTED".equalsIgnoreCase(status)) {
                return new ProviderSubmitResult(ProviderSubmitResult.Status.REJECTED, null,
                        text(root, "errorCode") == null ? "PROVIDER_REJECTED" : text(root, "errorCode"),
                        text(root, "errorMessage") == null ? "provider rejected" : text(root, "errorMessage"),
                        safeResponse(response, request.recipient()));
            }
            if (providerMessageId == null) {
                return ProviderSubmitResult.unknown("INVALID_PROVIDER_RESPONSE",
                        "provider response did not include providerMessageId", safeResponse(response, request.recipient()));
            }
            return ProviderSubmitResult.accepted(providerMessageId, safeResponse(response, request.recipient()));
        } catch (RuntimeException | java.io.IOException failure) {
            return ProviderSubmitResult.unknown("PROVIDER_UNAVAILABLE", "provider response was not confirmed");
        }
    }

    private String safeResponse(String response, String recipient) {
        if (response == null || response.isBlank()) {
            return null;
        }
        String trimmed = response.trim();
        try {
            JsonNode root = json.readTree(trimmed);
            ObjectNode normalized = json.createObjectNode();
            copyPortabilityFields(root, normalized);
            return normalized.toString();
        } catch (Exception ignored) {
            return "携号转网".equals(trimmed) || trimmed.contains("携号转网") || trimmed.contains("携转")
                    ? "{\"portability\":true}" : "{}";
        }
    }

    private static void copyPortabilityFields(JsonNode node, ObjectNode target) {
        if (node == null || node.isNull()) {
            return;
        }
        if (node.isObject()) {
            node.fields().forEachRemaining(field -> {
                String name = field.getKey();
                if (Set.of("mobile", "phone", "msisdn", "mobileNumber", "号码", "手机号")
                        .stream().anyMatch(name::equalsIgnoreCase)) {
                    return;
                }
                if (Set.of("mobile", "phone", "msisdn", "mobileNumber", "numberPortability", "portability",
                        "ported", "isPorted", "originalCarrier", "originalOperator", "currentCarrier",
                        "currentOperator", "carrier", "operator", "portedAt", "portabilityDate", "status",
                        "errorCode", "errorMessage", "携号转网", "携转", "原运营商", "当前运营商", "携转时间")
                        .stream().anyMatch(name::equalsIgnoreCase)) {
                    if (field.getValue().isContainerNode()) {
                        ObjectNode nested = target.putObject(name);
                        copyPortabilityFields(field.getValue(), nested);
                    } else {
                        target.set(name, field.getValue().deepCopy());
                    }
                } else {
                    copyPortabilityFields(field.getValue(), target);
                }
            });
        } else if (node.isArray()) {
            node.forEach(child -> copyPortabilityFields(child, target));
        }
    }

    private static String text(JsonNode root, String field) {
        if (root == null || root.path(field).isMissingNode() || root.path(field).isNull()
                || root.path(field).asText().isBlank()) {
            return null;
        }
        return root.path(field).asText();
    }
}
