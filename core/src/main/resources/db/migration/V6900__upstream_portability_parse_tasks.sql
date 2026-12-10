CREATE TABLE upstream_portability_results (
    id BIGINT UNSIGNED PRIMARY KEY AUTO_INCREMENT,
    tenant_id BIGINT UNSIGNED NOT NULL,
    task_id BIGINT UNSIGNED NOT NULL,
    message_id VARCHAR(64) NOT NULL,
    channel_id BIGINT UNSIGNED NULL,
    provider_message_id VARCHAR(128) NULL,
    mobile_hash CHAR(64) NULL,
    masked_mobile VARCHAR(32) NULL,
    original_carrier ENUM('MOBILE','UNICOM','TELECOM','VIRTUAL','INTERNATIONAL','UNKNOWN') NULL,
    current_carrier ENUM('MOBILE','UNICOM','TELECOM','VIRTUAL','INTERNATIONAL','UNKNOWN') NULL,
    ported_at DATE NULL,
    source_name VARCHAR(64) NOT NULL DEFAULT 'UPSTREAM_RESPONSE',
    response_payload TEXT NULL,
    response_digest CHAR(64) NOT NULL,
    parse_status ENUM('PENDING','PROCESSING','MATCHED','NOT_MATCHED','INVALID','FAILED') NOT NULL DEFAULT 'PENDING',
    reason_code VARCHAR(64) NULL,
    attempt_count INT NOT NULL DEFAULT 0,
    last_error VARCHAR(255) NULL,
    available_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    claimed_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_upstream_portability_response (response_digest),
    KEY idx_upstream_portability_status (parse_status, available_at, id),
    KEY idx_upstream_portability_message (message_id, created_at),
    KEY idx_upstream_portability_mobile (mobile_hash, created_at),
    KEY idx_upstream_portability_channel (channel_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Upstream response portability parse tasks and results';

INSERT INTO permissions
    (permission_code, permission_name, resource_type, resource_path, http_method, parent_id, sort_order, status)
VALUES
    ('number-attribution:upstream-portability', '查看上游携号转网识别记录', 'API',
     '/api/v1/console/number-attribution/upstream-portability', 'GET', NULL, 415, 'ACTIVE')
ON DUPLICATE KEY UPDATE permission_name = VALUES(permission_name),
                        resource_type = VALUES(resource_type),
                        resource_path = VALUES(resource_path),
                        http_method = VALUES(http_method),
                        sort_order = VALUES(sort_order),
                        status = VALUES(status);
