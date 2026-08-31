package com.smarthome.web;

import com.smarthome.domain.WifiNetwork;
import com.smarthome.service.WifiNetworkService;
import com.smarthome.web.dto.WifiNetworkRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class WifiNetworkController {

    private final WifiNetworkService wifiNetworkService;

    public WifiNetworkController(WifiNetworkService wifiNetworkService) {
        this.wifiNetworkService = wifiNetworkService;
    }

    @GetMapping("/locations/{locationId}/wifi-networks")
    public List<WifiNetwork> getWifiNetworks(@PathVariable Long locationId) {
        return wifiNetworkService.list(locationId);
    }

    @PostMapping("/locations/{locationId}/wifi-networks")
    public WifiNetwork createWifiNetwork(@PathVariable Long locationId, @Valid @RequestBody WifiNetworkRequest request) {
        return wifiNetworkService.create(locationId, request);
    }

    @PutMapping("/wifi-networks/{wifiNetworkId}")
    public WifiNetwork updateWifiNetwork(@PathVariable Long wifiNetworkId, @Valid @RequestBody WifiNetworkRequest request) {
        return wifiNetworkService.update(wifiNetworkId, request);
    }
}
