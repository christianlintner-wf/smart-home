CREATE TABLE device_wifi_assignment (
    vendor_device_id VARCHAR(255) NOT NULL REFERENCES device(vendor_device_id),
    slot              VARCHAR(20) NOT NULL,
    wifi_network_id   BIGINT REFERENCES wifi_network(id),
    enabled           BOOLEAN NOT NULL DEFAULT FALSE,
    sync_status       VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    last_synced_at    TIMESTAMPTZ,
    PRIMARY KEY (vendor_device_id, slot)
);
