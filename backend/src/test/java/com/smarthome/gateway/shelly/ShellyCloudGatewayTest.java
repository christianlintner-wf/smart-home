package com.smarthome.gateway.shelly;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.shelly.dto.ShellyDeviceStatusDto;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ShellyCloudGatewayTest {

    @Test
    void listDevicesMapsShellyStatusToDomainDevices() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getAllStatus()).thenReturn(Map.of(
                "shellyplus1pm-abc123",
                new ShellyDeviceStatusDto("shellyplus1pm-abc123", "Plug 1", "PLUS_1PM", 42L, "Wohnzimmer", true)
        ));

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, new com.fasterxml.jackson.databind.ObjectMapper());

        List<Device> devices = gateway.listDevices();

        assertThat(devices).hasSize(1);
        Device device = devices.get(0);
        assertThat(device.vendorDeviceId()).isEqualTo("shellyplus1pm-abc123");
        assertThat(device.vendor()).isEqualTo(DeviceVendor.SHELLY);
        assertThat(device.deviceType()).isEqualTo("PLUS_1PM");
        assertThat(device.isOnline()).isTrue();
        assertThat(device.locationId()).isNull();
        assertThat(device.zoneId()).isNull();
        assertThat(gateway.vendor()).isEqualTo(DeviceVendor.SHELLY);
    }
}
