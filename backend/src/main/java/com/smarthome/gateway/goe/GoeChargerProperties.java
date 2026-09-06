package com.smarthome.gateway.goe;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "goe.cloud")
@Validated
public class GoeChargerProperties {

    private List<Charger> chargers = new ArrayList<>();

    public List<Charger> getChargers() { return chargers; }
    public void setChargers(List<Charger> chargers) { this.chargers = chargers; }

    public static class Charger {
        private String serial;
        private String token;
        private String name;
        private Long locationId;

        public String getSerial() { return serial; }
        public void setSerial(String serial) { this.serial = serial; }
        public String getToken() { return token; }
        public void setToken(String token) { this.token = token; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public Long getLocationId() { return locationId; }
        public void setLocationId(Long locationId) { this.locationId = locationId; }
    }
}
