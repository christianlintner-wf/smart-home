package com.smarthome.persistence;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.persistence.entity.DeviceEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class DeviceRepositoryTest extends AbstractIntegrationTest {

    @Autowired DeviceRepository repository;

    @Test
    void savesDeviceWithNullNameWhenMetadataUnavailable() {
        DeviceEntity saved = repository.save(new DeviceEntity(
                "device-null-name-1", "SHELLY", null, null, null, "SNSW-001P16EU", true, Instant.now()));

        assertThat(repository.findById(saved.getVendorDeviceId())).isPresent();
        assertThat(repository.findById(saved.getVendorDeviceId()).get().getName()).isNull();
    }
}
