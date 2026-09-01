package com.smarthome.service;

import com.smarthome.domain.WifiNetwork;
import com.smarthome.persistence.LocationRepository;
import com.smarthome.persistence.WifiNetworkRepository;
import com.smarthome.persistence.entity.WifiNetworkEntity;
import com.smarthome.web.dto.WifiNetworkRequest;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;

@Service
public class WifiNetworkService {

    private final WifiNetworkRepository wifiNetworkRepository;
    private final LocationRepository locationRepository;

    public WifiNetworkService(WifiNetworkRepository wifiNetworkRepository, LocationRepository locationRepository) {
        this.wifiNetworkRepository = wifiNetworkRepository;
        this.locationRepository = locationRepository;
    }

    public List<WifiNetwork> list(Long locationId) {
        return wifiNetworkRepository.findByLocationId(locationId).stream().map(WifiNetworkService::toDomain).toList();
    }

    public WifiNetwork create(Long locationId, WifiNetworkRequest request) {
        locationRepository.findById(locationId)
                .orElseThrow(() -> new NoSuchElementException("Location " + locationId + " not found"));
        WifiNetworkEntity saved = wifiNetworkRepository.save(
                new WifiNetworkEntity(locationId, request.ssid(), request.password(), request.isDefault()));
        return toDomain(saved);
    }

    public WifiNetwork update(Long wifiNetworkId, WifiNetworkRequest request) {
        WifiNetworkEntity entity = wifiNetworkRepository.findById(wifiNetworkId)
                .orElseThrow(() -> new NoSuchElementException("WifiNetwork " + wifiNetworkId + " not found"));
        entity.setSsid(request.ssid());
        entity.setPassword(request.password());
        entity.setDefault(request.isDefault());
        return toDomain(wifiNetworkRepository.save(entity));
    }

    private static WifiNetwork toDomain(WifiNetworkEntity e) {
        return new WifiNetwork(e.getId(), e.getLocationId(), e.getSsid(), e.getPassword(), e.isDefault());
    }
}
