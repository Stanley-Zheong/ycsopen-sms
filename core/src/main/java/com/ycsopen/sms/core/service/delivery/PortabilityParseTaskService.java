package com.ycsopen.sms.core.service.delivery;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Arrays;
import java.util.stream.Collectors;

/** Owns the isolated, idempotent task that interprets an upstream response for portability. */
@Service
public class PortabilityParseTaskService {
    private static final int MAX_RESPONSE_LENGTH = 4_000;
    private static final int MAX_ATTEMPTS = 5;

    private final JdbcTemplate jdbc;
    private final MessageDispatchRecipientResolver recipients;
    private final PortabilityCacheWriter cacheWriter;
    private final UpstreamPortabilityParser parser;

    @Autowired
    public PortabilityParseTaskService(JdbcTemplate jdbc, MessageDispatchRecipientResolver recipients,
                                       PortabilityCacheWriter cacheWriter, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.recipients = recipients;
        this.cacheWriter = cacheWriter;
        this.parser = new UpstreamPortabilityParser(objectMapper);
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void enqueue(long tenantId, long taskId, String messageId, Long channelId, String providerMessageId,
                        SmsUpstreamProviderClient.ProviderSubmitResult result) {
        String payload = safe(result.responsePayload());
        String digest = digest(messageId, providerMessageId, result.status().name(), result.errorCode(), payload);
        jdbc.update("""
                INSERT INTO upstream_portability_results
                    (tenant_id, task_id, message_id, channel_id, provider_message_id, response_payload, response_digest)
                VALUES (?,?,?,?,?,?,?)
                ON DUPLICATE KEY UPDATE updated_at=CURRENT_TIMESTAMP(6)
                """, tenantId, taskId, messageId, channelId, providerMessageId, payload, digest);
    }

    @Transactional
    public boolean processNext() {
        jdbc.update("""
                UPDATE upstream_portability_results
                   SET parse_status='PENDING', claimed_at=NULL
                 WHERE parse_status='PROCESSING'
                   AND claimed_at < CURRENT_TIMESTAMP(6) - INTERVAL 60 SECOND
                """);
        List<PortabilityTask> tasks = jdbc.query("""
                SELECT id, tenant_id, task_id, message_id, channel_id, provider_message_id, response_payload, attempt_count
                  FROM upstream_portability_results
                 WHERE parse_status='PENDING' AND available_at <= CURRENT_TIMESTAMP(6)
                 ORDER BY id
                 LIMIT 1
                """, (rs, row) -> new PortabilityTask(rs.getLong("id"), rs.getLong("tenant_id"),
                rs.getLong("task_id"), rs.getString("message_id"), rs.getObject("channel_id", Long.class),
                rs.getString("provider_message_id"), rs.getString("response_payload"), rs.getInt("attempt_count")));
        if (tasks.isEmpty()) {
            return false;
        }
        PortabilityTask task = tasks.get(0);
        int claimed = jdbc.update("""
                UPDATE upstream_portability_results
                   SET parse_status='PROCESSING', attempt_count=attempt_count+1, claimed_at=CURRENT_TIMESTAMP(6)
                 WHERE id=? AND parse_status='PENDING'
                """, task.id());
        if (claimed != 1) {
            return true;
        }
        try {
            String recipient = recipients.requireRecipient(task.taskId(), task.tenantId(), task.messageId());
            UpstreamPortabilityParser.ParseResult parsed = parser.parse(recipient, task.responsePayload());
            if (parsed.status() == UpstreamPortabilityParser.Status.MATCHED) {
                writeMatch(task, parsed);
                cacheWriter.write(parsed);
            } else {
                jdbc.update("""
                        UPDATE upstream_portability_results
                           SET parse_status=?, reason_code=?, claimed_at=NULL
                         WHERE id=?
                        """, parsed.status().name(), parsed.reasonCode(), task.id());
            }
        } catch (RuntimeException failure) {
            boolean retry = task.attemptCount() + 1 < MAX_ATTEMPTS;
            jdbc.update("""
                    UPDATE upstream_portability_results
                       SET parse_status=?, reason_code='PORTABILITY_PARSE_FAILED', last_error=?,
                           available_at=?, claimed_at=NULL
                     WHERE id=?
                    """, retry ? "PENDING" : "FAILED", message(failure),
                    LocalDateTime.now().plusSeconds(retry ? 30 : 0), task.id());
        }
        return true;
    }

    @Transactional(readOnly = true)
    public List<PortabilityResultRow> recent() {
        return jdbc.query("""
                SELECT id, message_id, channel_id, provider_message_id, masked_mobile,
                       original_carrier, current_carrier, ported_at, parse_status, reason_code, created_at
                  FROM upstream_portability_results
                 ORDER BY created_at DESC, id DESC
                 LIMIT 100
                """, (rs, row) -> new PortabilityResultRow(rs.getLong("id"), rs.getString("message_id"),
                rs.getObject("channel_id", Long.class), rs.getString("provider_message_id"),
                rs.getString("masked_mobile"), rs.getString("original_carrier"), rs.getString("current_carrier"),
                rs.getObject("ported_at", LocalDate.class), rs.getString("parse_status"),
                rs.getString("reason_code"), rs.getTimestamp("created_at").toLocalDateTime()));
    }

    private void writeMatch(PortabilityTask task, UpstreamPortabilityParser.ParseResult parsed) {
        jdbc.update("""
                UPDATE upstream_portability_results
                   SET mobile_hash=?, masked_mobile=?, original_carrier=?, current_carrier=?, ported_at=?,
                       parse_status='MATCHED', reason_code=?, claimed_at=NULL
                 WHERE id=?
                """, hash(parsed.mobile()), mask(parsed.mobile()), parsed.originalCarrier(), parsed.currentCarrier(),
                parsed.portedAt(), parsed.reasonCode(), task.id());
    }

    private static String safe(String payload) {
        if (payload == null || payload.isBlank()) {
            return null;
        }
        String trimmed = payload.trim();
        return trimmed.length() <= MAX_RESPONSE_LENGTH ? trimmed : trimmed.substring(0, MAX_RESPONSE_LENGTH);
    }

    private static String digest(String... values) {
        try {
            String value = Arrays.stream(values).map(item -> item == null ? "" : item)
                    .collect(Collectors.joining("\n"));
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    private static String hash(String mobile) {
        return digest(mobile);
    }

    private static String mask(String mobile) {
        return mobile.substring(0, 3) + "****" + mobile.substring(7);
    }

    private static String message(RuntimeException failure) {
        return failure.getClass().getSimpleName();
    }

    private record PortabilityTask(long id, long tenantId, long taskId, String messageId, Long channelId,
                                   String providerMessageId, String responsePayload, int attemptCount) { }

    public record PortabilityResultRow(long id, String messageId, Long channelId, String providerMessageId,
                                       String maskedMobile, String originalCarrier, String currentCarrier,
                                       LocalDate portedAt, String parseStatus, String reasonCode,
                                       LocalDateTime createdAt) { }
}
