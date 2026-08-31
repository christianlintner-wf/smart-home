package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.persistence.DeviceRepository;
import com.smarthome.persistence.entity.DeviceEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DeviceServiceTest extends AbstractIntegrationTest {

    @Autowired DeviceService deviceService;
    @Autowired DeviceRepository deviceRepository;

    @Test
    void listFiltersByVendor() {
        deviceRepository.save(new DeviceEntity("shelly-1", "SHELLY", "Plug 1", null, null, "PLUS_1PM", true, Instant.now()));

        List<Device> result = deviceService.list(null, null, DeviceVendor.SHELLY);

        assertThat(result).extracting(Device::vendorDeviceId).contains("shelly-1");
    }
}
