package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.Location;
import com.smarthome.domain.Zone;
import com.smarthome.persistence.LocationRepository;
import com.smarthome.persistence.ZoneRepository;
import com.smarthome.persistence.entity.LocationEntity;
import com.smarthome.persistence.entity.ZoneEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LocationServiceTest extends AbstractIntegrationTest {

    @Autowired LocationService locationService;
    @Autowired LocationRepository locationRepository;
    @Autowired ZoneRepository zoneRepository;

    @Test
    void listLocationsReturnsAllLocations() {
        LocationEntity saved = locationRepository.save(new LocationEntity("Maria Enzersdorf"));

        List<Location> result = locationService.listLocations();

        assertThat(result).contains(new Location(saved.getId(), "Maria Enzersdorf"));
    }

    @Test
    void listZonesReturnsOnlyZonesForGivenLocation() {
        LocationEntity location = locationRepository.save(new LocationEntity("Bad Kleinkirchheim"));
        ZoneEntity zone = zoneRepository.save(new ZoneEntity(location.getId(), "room-1", "Wohnzimmer"));
        zoneRepository.save(new ZoneEntity(null, "room-2", "Unassigned Room"));

        List<Zone> result = locationService.listZones(location.getId());

        assertThat(result).containsExactly(new Zone(zone.getId(), location.getId(), "room-1", "Wohnzimmer"));
    }
}
