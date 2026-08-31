-- V3__device.sql
CREATE TABLE device (
    vendor_device_id VARCHAR(255) PRIMARY KEY,
    vendor           VARCHAR(50) NOT NULL,
    name             VARCHAR(255) NOT NULL,
    location_id      BIGINT REFERENCES location(id),
    zone_id          BIGINT REFERENCES zone(id),
    device_type      VARCHAR(100),
    is_online        BOOLEAN NOT NULL DEFAULT FALSE,
    last_synced_at   TIMESTAMPTZ
);

CREATE INDEX idx_device_location_id ON device(location_id);
CREATE INDEX idx_device_zone_id ON device(zone_id);
CREATE INDEX idx_device_vendor ON device(vendor);
