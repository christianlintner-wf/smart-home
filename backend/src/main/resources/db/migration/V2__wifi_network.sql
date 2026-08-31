-- V2__wifi_network.sql
CREATE TABLE wifi_network (
    id          BIGSERIAL PRIMARY KEY,
    location_id BIGINT NOT NULL REFERENCES location(id),
    ssid        VARCHAR(255) NOT NULL,
    password    VARCHAR(255) NOT NULL,
    is_default  BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX idx_wifi_network_location_id ON wifi_network(location_id);
