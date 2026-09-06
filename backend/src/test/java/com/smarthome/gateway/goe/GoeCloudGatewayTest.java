package com.smarthome.gateway.goe;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.goe.dto.GoeStatusDto;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GoeCloudGatewayTest {

    private static GoeChargerProperties.Charger charger(String serial, String token, String name, Long locationId) {
        GoeChargerProperties.Charger charger = new GoeChargerProperties.Charger();
        charger.setSerial(serial);
        charger.setToken(token);
        charger.setName(name);
        charger.setLocationId(locationId);
        return charger;
    }

    @Test
    void vendorIsGoe() {
        GoeCloudGateway gateway = new GoeCloudGateway(Mockito.mock(GoeApiClient.class), new GoeChargerProperties());

        assertThat(gateway.vendor()).isEqualTo(DeviceVendor.GOE);
    }

    @Test
    void listDevicesMapsConfiguredChargerToDevice() {
        GoeApiClient apiClient = Mockito.mock(GoeApiClient.class);
        Mockito.when(apiClient.getStatus("123456", "test-token")).thenReturn(new GoeStatusDto(2));
        GoeChargerProperties properties = new GoeChargerProperties();
        properties.setChargers(List.of(charger("123456", "test-token", "Wallbox Pachergasse", 1L)));

        GoeCloudGateway gateway = new GoeCloudGateway(apiClient, properties);

        List<Device> devices = gateway.listDevices();

        assertThat(devices).hasSize(1);
        Device device = devices.get(0);
        assertThat(device.vendorDeviceId()).isEqualTo("123456");
        assertThat(device.vendor()).isEqualTo(DeviceVendor.GOE);
        assertThat(device.name()).isEqualTo("Wallbox Pachergasse");
        assertThat(device.locationId()).isEqualTo(1L);
        assertThat(device.zoneId()).isNull();
        assertThat(device.deviceType()).isEqualTo("wallbox");
        assertThat(device.isOnline()).isTrue();
    }

    @Test
    void listDevicesFallsBackToSerialAsNameWhenNoNameConfigured() {
        GoeApiClient apiClient = Mockito.mock(GoeApiClient.class);
        Mockito.when(apiClient.getStatus("123456", "test-token")).thenReturn(new GoeStatusDto(1));
        GoeChargerProperties properties = new GoeChargerProperties();
        properties.setChargers(List.of(charger("123456", "test-token", null, null)));

        GoeCloudGateway gateway = new GoeCloudGateway(apiClient, properties);

        List<Device> devices = gateway.listDevices();

        assertThat(devices.get(0).name()).isEqualTo("123456");
        assertThat(devices.get(0).locationId()).isNull();
    }

    @Test
    void listDevicesSkipsChargerWhoseRequestFailsButKeepsOthers() {
        GoeApiClient apiClient = Mockito.mock(GoeApiClient.class);
        Mockito.when(apiClient.getStatus("111111", "bad-token")).thenThrow(new RuntimeException("403 forbidden"));
        Mockito.when(apiClient.getStatus("222222", "good-token")).thenReturn(new GoeStatusDto(1));
        GoeChargerProperties properties = new GoeChargerProperties();
        properties.setChargers(List.of(
                charger("111111", "bad-token", "Offline Wallbox", 1L),
                charger("222222", "good-token", "Online Wallbox", 2L)));

        GoeCloudGateway gateway = new GoeCloudGateway(apiClient, properties);

        List<Device> devices = gateway.listDevices();

        assertThat(devices).hasSize(1);
        assertThat(devices.get(0).vendorDeviceId()).isEqualTo("222222");
    }

    @Test
    void listDevicesReturnsEmptyListWhenNoChargersConfigured() {
        GoeCloudGateway gateway = new GoeCloudGateway(Mockito.mock(GoeApiClient.class), new GoeChargerProperties());

        assertThat(gateway.listDevices()).isEmpty();
    }
}
