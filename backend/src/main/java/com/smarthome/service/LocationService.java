package com.smarthome.service;

import com.smarthome.domain.Location;
import com.smarthome.domain.Zone;
import com.smarthome.persistence.LocationRepository;
import com.smarthome.persistence.ZoneRepository;
import com.smarthome.persistence.entity.LocationEntity;
import com.smarthome.persistence.entity.ZoneEntity;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class LocationService {

    private final LocationRepository locationRepository;
    private final ZoneRepository zoneRepository;

    public LocationService(LocationRepository locationRepository, ZoneRepository zoneRepository) {
        this.locationRepository = locationRepository;
        this.zoneRepository = zoneRepository;
    }

    public List<Location> listLocations() {
        return locationRepository.findAll().stream().map(LocationService::toDomain).toList();
    }

    public List<Zone> listZones(Long locationId) {
        return zoneRepository.findByLocationId(locationId).stream().map(LocationService::toDomain).toList();
    }

    private static Location toDomain(LocationEntity e) {
        return new Location(e.getId(), e.getName());
    }

    private static Zone toDomain(ZoneEntity e) {
        return new Zone(e.getId(), e.getLocationId(), e.getExternalRoomId(), e.getName());
    }
}
