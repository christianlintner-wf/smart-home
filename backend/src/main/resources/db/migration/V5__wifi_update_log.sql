-- V5__wifi_update_log.sql
CREATE TABLE wifi_update_log (
    id                BIGSERIAL PRIMARY KEY,
    vendor_device_id  VARCHAR(255) NOT NULL,
    slot              VARCHAR(20) NOT NULL,
    previous_ssid     VARCHAR(255),
    new_ssid          VARCHAR(255),
    status            VARCHAR(20) NOT NULL,
    error_message     VARCHAR(1000),
    triggered_by      VARCHAR(255) NOT NULL,
    timestamp         TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_wifi_update_log_device ON wifi_update_log(vendor_device_id);
