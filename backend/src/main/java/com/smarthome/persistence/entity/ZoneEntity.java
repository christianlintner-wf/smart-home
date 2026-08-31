package com.smarthome.persistence.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "zone")
public class ZoneEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "location_id")
    private Long locationId;

    @Column(name = "external_room_id")
    private String externalRoomId;

    @Column(nullable = false)
    private String name;

    protected ZoneEntity() {}

    public ZoneEntity(Long locationId, String externalRoomId, String name) {
        this.locationId = locationId;
        this.externalRoomId = externalRoomId;
        this.name = name;
    }

    public Long getId() { return id; }
    public Long getLocationId() { return locationId; }
    public void setLocationId(Long locationId) { this.locationId = locationId; }
    public String getExternalRoomId() { return externalRoomId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
}
