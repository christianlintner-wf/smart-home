-- V1__init_location_zone.sql
CREATE TABLE location (
    id   BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL
);

CREATE TABLE zone (
    id                BIGSERIAL PRIMARY KEY,
    location_id       BIGINT REFERENCES location(id),
    external_room_id  VARCHAR(255),
    name              VARCHAR(255) NOT NULL
);

CREATE INDEX idx_zone_location_id ON zone(location_id);
CREATE UNIQUE INDEX uq_zone_external_room_id ON zone(external_room_id) WHERE external_room_id IS NOT NULL;
