package com.ycsopen.sms.core.service.delivery;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Parses only explicit portability signals; ordinary provider responses are not portability matches. */
public final class UpstreamPortabilityParser {
    private static final Pattern MOBILE = Pattern.compile("1[3-9][0-9]{9}");
    private static final Set<String> ORIGINAL_KEYS = Set.of("originalCarrier", "originalOperator", "原运营商");
    private static final Set<String> CURRENT_KEYS = Set.of("currentCarrier", "currentOperator", "carrier", "operator", "当前运营商", "现运营商");
    private static final Set<String> MOBILE_KEYS = Set.of("mobile", "phone", "msisdn", "mobileNumber", "号码", "手机号");
    private static final Set<String> PORTABILITY_KEYS = Set.of("portability", "numberPortability", "ported", "isPorted", "携号转网", "携转");

    private final ObjectMapper json;

    public UpstreamPortabilityParser(ObjectMapper json) {
        this.json = json;
    }

    public ParseResult parse(String fallbackMobile, String payload) {
        String safePayload = payload == null ? "" : payload.trim();
        JsonNode root = null;
        if (!safePayload.isEmpty()) {
            try {
                root = json.readTree(safePayload);
            } catch (Exception ignored) {
                // A non-JSON provider response can still be classified as an explicit marker below.
            }
        }
        JsonNode markerNode = find(root, PORTABILITY_KEYS);
        boolean marker = markerNode == null ? containsMarker(safePayload) : markerValue(markerNode);
        if (!marker) {
            return ParseResult.notMatched("PORTABILITY_NOT_PRESENT");
        }

        String mobile = value(find(root, MOBILE_KEYS));
        if (mobile == null) {
            mobile = fallbackMobile;
        }
        mobile = normalizeMobile(mobile);
        String original = carrier(value(find(root, ORIGINAL_KEYS)));
        String current = carrier(value(find(root, CURRENT_KEYS)));
        if (mobile == null || original == null || current == null) {
            return ParseResult.invalid("PORTABILITY_FIELDS_INCOMPLETE");
        }
        if (original.equals(current)) {
            return ParseResult.invalid("PORTABILITY_CARRIERS_SAME");
        }
        LocalDate portedAt = parseDate(value(find(root, Set.of("portedAt", "portabilityDate", "携转时间"))));
        return new ParseResult(Status.MATCHED, "PORTABILITY_MATCHED", mobile, original, current, portedAt);
    }

    private static boolean containsMarker(String payload) {
        String text = payload.toLowerCase(Locale.ROOT);
        return text.contains("携号转网") || text.contains("携转") || text.contains("numberportability");
    }

    private static boolean markerValue(JsonNode node) {
        if (node.isBoolean()) {
            return node.asBoolean();
        }
        if (node.isTextual()) {
            return "true".equalsIgnoreCase(node.asText().trim()) || "yes".equalsIgnoreCase(node.asText().trim());
        }
        if (node.isContainerNode()) {
            JsonNode nested = find(node, Set.of("ported", "isPorted", "携号转网", "携转"));
            return nested == null || markerValue(nested);
        }
        return true;
    }

    private static JsonNode find(JsonNode node, Set<String> names) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                if (names.stream().anyMatch(name -> name.equalsIgnoreCase(field.getKey()))) {
                    return field.getValue();
                }
                JsonNode nested = find(field.getValue(), names);
                if (nested != null) {
                    return nested;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                JsonNode nested = find(child, names);
                if (nested != null) {
                    return nested;
                }
            }
        }
        return null;
    }

    private static String value(JsonNode node) {
        if (node == null || node.isNull() || node.isContainerNode()) {
            return null;
        }
        String value = node.asText();
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String normalizeMobile(String mobile) {
        if (mobile == null) {
            return null;
        }
        String normalized = mobile.replaceAll("\\s+", "");
        return MOBILE.matcher(normalized).matches() ? normalized : null;
    }

    private static String carrier(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "MOBILE", "中国移动", "移动" -> "MOBILE";
            case "UNICOM", "中国联通", "联通" -> "UNICOM";
            case "TELECOM", "中国电信", "电信" -> "TELECOM";
            case "VIRTUAL", "虚拟运营商" -> "VIRTUAL";
            default -> null;
        };
    }

    private static LocalDate parseDate(String value) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value.length() >= 10 ? value.substring(0, 10) : value);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    public enum Status { MATCHED, NOT_MATCHED, INVALID }

    public record ParseResult(Status status, String reasonCode, String mobile, String originalCarrier,
                               String currentCarrier, LocalDate portedAt) {
        static ParseResult notMatched(String reasonCode) {
            return new ParseResult(Status.NOT_MATCHED, reasonCode, null, null, null, null);
        }

        static ParseResult invalid(String reasonCode) {
            return new ParseResult(Status.INVALID, reasonCode, null, null, null, null);
        }
    }
}
