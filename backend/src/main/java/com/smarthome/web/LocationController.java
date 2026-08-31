package com.smarthome.web;

import com.smarthome.domain.Location;
import com.smarthome.domain.Zone;
import com.smarthome.service.LocationService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class LocationController {

    private final LocationService locationService;

    public LocationController(LocationService locationService) {
        this.locationService = locationService;
    }

    @GetMapping("/locations")
    public List<Location> getLocations() {
        return locationService.listLocations();
    }

    @GetMapping("/locations/{locationId}/zones")
    public List<Zone> getZones(@PathVariable Long locationId) {
        return locationService.listZones(locationId);
    }
}
