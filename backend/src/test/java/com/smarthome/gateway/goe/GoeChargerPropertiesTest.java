package com.smarthome.gateway.goe;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GoeChargerPropertiesTest {

    @Test
    void defaultsToEmptyChargerList() {
        GoeChargerProperties properties = new GoeChargerProperties();

        assertThat(properties.getChargers()).isEmpty();
    }

    @Test
    void chargerHoldsSerialTokenNameAndLocationId() {
        GoeChargerProperties.Charger charger = new GoeChargerProperties.Charger();
        charger.setSerial("123456");
        charger.setToken("test-token");
        charger.setName("Wallbox Pachergasse");
        charger.setLocationId(1L);

        assertThat(charger.getSerial()).isEqualTo("123456");
        assertThat(charger.getToken()).isEqualTo("test-token");
        assertThat(charger.getName()).isEqualTo("Wallbox Pachergasse");
        assertThat(charger.getLocationId()).isEqualTo(1L);

        GoeChargerProperties properties = new GoeChargerProperties();
        properties.setChargers(List.of(charger));
        assertThat(properties.getChargers()).containsExactly(charger);
    }
}
