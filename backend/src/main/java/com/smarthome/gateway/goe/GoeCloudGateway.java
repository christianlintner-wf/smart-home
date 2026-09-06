package com.smarthome.gateway.goe;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.DeviceGateway;
import com.smarthome.gateway.goe.dto.GoeStatusDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Component
public class GoeCloudGateway implements DeviceGateway {

    private static final Logger log = LoggerFactory.getLogger(GoeCloudGateway.class);

    private final GoeApiClient apiClient;
    private final GoeChargerProperties properties;

    public GoeCloudGateway(GoeApiClient apiClient, GoeChargerProperties properties) {
        this.apiClient = apiClient;
        this.properties = properties;
    }

    @Override
    public DeviceVendor vendor() {
        return DeviceVendor.GOE;
    }

    @Override
    public List<Device> listDevices() {
        List<Device> devices = new ArrayList<>();
        for (GoeChargerProperties.Charger charger : properties.getChargers()) {
            toDeviceOrSkip(charger).ifPresent(devices::add);
        }
        return devices;
    }

    /**
     * A single charger being offline (HTTP 404) or misconfigured (bad token, HTTP 403)
     * must never abort the whole sync — it's just skipped and logged.
     */
    private Optional<Device> toDeviceOrSkip(GoeChargerProperties.Charger charger) {
        try {
            GoeStatusDto ignoredForNow = apiClient.getStatus(charger.getSerial(), charger.getToken());
            String name = charger.getName() != null ? charger.getName() : charger.getSerial();
            return Optional.of(new Device(charger.getSerial(), DeviceVendor.GOE, name,
                    charger.getLocationId(), null, "wallbox", true, Instant.now()));
        } catch (Exception e) {
            log.warn("skipping unreachable go-e charger, serial={}", charger.getSerial(), e);
            return Optional.empty();
        }
    }
}
