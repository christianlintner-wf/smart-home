package com.smarthome.service;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.domain.DeviceWifiAssignment;
import com.smarthome.domain.WifiSlot;
import com.smarthome.persistence.DeviceRepository;
import com.smarthome.persistence.DeviceWifiAssignmentRepository;
import com.smarthome.persistence.entity.DeviceEntity;
import com.smarthome.persistence.entity.DeviceWifiAssignmentEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DeviceWifiServiceTest extends AbstractIntegrationTest {

    @Autowired DeviceWifiService deviceWifiService;
    @Autowired DeviceWifiAssignmentRepository assignmentRepository;
    @Autowired DeviceRepository deviceRepository;

    @Test
    void listReturnsAssignmentsForDevice() {
        deviceRepository.save(new DeviceEntity("shelly-1", "SHELLY", "Plug 1", null, null, "PLUS_1PM", true, Instant.now()));
        assignmentRepository.save(new DeviceWifiAssignmentEntity("shelly-1", "PRIMARY", null, true, "PENDING", null));

        List<DeviceWifiAssignment> result = deviceWifiService.list("shelly-1");

        assertThat(result).extracting(DeviceWifiAssignment::slot).containsExactly(WifiSlot.PRIMARY);
    }
}
