package com.smarthome.persistence.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "wifi_network")
public class WifiNetworkEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "location_id", nullable = false)
    private Long locationId;

    @Column(nullable = false)
    private String ssid;

    @Column(nullable = false)
    private String password;

    @Column(name = "is_default", nullable = false)
    private boolean isDefault;

    protected WifiNetworkEntity() {}

    public WifiNetworkEntity(Long locationId, String ssid, String password, boolean isDefault) {
        this.locationId = locationId;
        this.ssid = ssid;
        this.password = password;
        this.isDefault = isDefault;
    }

    public Long getId() { return id; }
    public Long getLocationId() { return locationId; }
    public String getSsid() { return ssid; }
    public void setSsid(String ssid) { this.ssid = ssid; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public boolean isDefault() { return isDefault; }
    public void setDefault(boolean isDefault) { this.isDefault = isDefault; }
}
