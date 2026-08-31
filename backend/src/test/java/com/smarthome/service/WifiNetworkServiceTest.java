package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.WifiNetwork;
import com.smarthome.persistence.LocationRepository;
import com.smarthome.persistence.entity.LocationEntity;
import com.smarthome.web.dto.WifiNetworkRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class WifiNetworkServiceTest extends AbstractIntegrationTest {

    @Autowired WifiNetworkService wifiNetworkService;
    @Autowired LocationRepository locationRepository;

    @Test
    void createAndUpdateWifiNetwork() {
        LocationEntity location = locationRepository.save(new LocationEntity("Maria Enzersdorf"));

        WifiNetwork created = wifiNetworkService.create(location.getId(),
                new WifiNetworkRequest("LINNET", "wrongpass", true));

        assertThat(created.ssid()).isEqualTo("LINNET");
        assertThat(wifiNetworkService.list(location.getId())).containsExactly(created);

        WifiNetwork updated = wifiNetworkService.update(created.id(),
                new WifiNetworkRequest("LINNET", "correctpass", true));

        assertThat(updated.password()).isEqualTo("correctpass");
    }

    @Test
    void sameSsidAllowedAtDifferentLocations() {
        LocationEntity locationA = locationRepository.save(new LocationEntity("Maria Enzersdorf"));
        LocationEntity locationB = locationRepository.save(new LocationEntity("Bad Kleinkirchheim"));

        WifiNetwork a = wifiNetworkService.create(locationA.getId(), new WifiNetworkRequest("LINNET", "passA", true));
        WifiNetwork b = wifiNetworkService.create(locationB.getId(), new WifiNetworkRequest("LINNET", "passB", true));

        assertThat(a.ssid()).isEqualTo(b.ssid());
        assertThat(a.password()).isNotEqualTo(b.password());
    }
}
