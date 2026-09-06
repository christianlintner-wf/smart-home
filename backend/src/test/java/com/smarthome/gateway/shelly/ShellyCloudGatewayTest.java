package com.smarthome.gateway.shelly;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.shelly.dto.ShellyDeviceListEntryDto;
import com.smarthome.gateway.shelly.dto.ShellyDeviceListResponse;
import com.smarthome.gateway.shelly.dto.ShellyRoomDto;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ShellyCloudGatewayTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static JsonNode json(String raw) {
        try {
            return MAPPER.readTree(raw);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static ShellyDeviceListResponse.Data listing(Map<String, ShellyDeviceListEntryDto> devices,
                                                           Map<String, ShellyRoomDto> rooms) {
        return new ShellyDeviceListResponse.Data(devices, rooms);
    }

    private static final String WIFI_SWITCH = """
            {
              "switch:0": {"output": false, "apower": 0},
              "code": "SNSW-001P16EU",
              "sys": {"mac": "7c87ce7383b4", "uptime": 12345},
              "wifi": {"sta_ip": "192.168.1.50", "ssid": "LINNET", "rssi": -57},
              "id": "7c87ce7383b4",
              "cloud": {"connected": true}
            }
            """;

    private static final String BLE_SENSOR = """
            {
              "mac": "aabbccddeeff",
              "bat": {"value": 93, "voltage": 5.7},
              "tmp": {"value": 23.8, "tC": 23.8},
              "wifi_sta": {"connected": true, "ssid": "LINNET", "ip": "192.168.1.60"},
              "sensor": {"state": "close"},
              "_sleeping": true
            }
            """;

    private static final String BLU_MOTION = """
            {
              "motion:0": {"motion": false},
              "_dev_info": {"id": "XB6xxxxx", "gen": "GBLE", "code": "SBMO-003Z", "online": true}
            }
            """;

    private static final String VIRTUAL_GROUP = """
            {
              "id": "1705085590760",
              "mode": "heat",
              "type": "THERMOSTAT",
              "family": "thermostat",
              "thermostat": [{"_enabled": false, "base_temp": 22}]
            }
            """;

    @Test
    void listDevicesMapsWifiSwitchWithNameFromMetadata() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getAllStatus()).thenReturn(Map.of("7c87ce7383b4", json(WIFI_SWITCH)));
        Mockito.when(apiClient.getDeviceListing()).thenReturn(listing(Map.of(
                "7c87ce7383b4", new ShellyDeviceListEntryDto("7c87ce7383b4", "Plug 1", 42L, true)), Map.of()));

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, MAPPER);

        List<Device> devices = gateway.listDevices();

        assertThat(devices).hasSize(1);
        Device device = devices.get(0);
        assertThat(device.vendorDeviceId()).isEqualTo("7c87ce7383b4");
        assertThat(device.vendor()).isEqualTo(DeviceVendor.SHELLY);
        assertThat(device.name()).isEqualTo("Plug 1");
        assertThat(device.deviceType()).isEqualTo("SNSW-001P16EU");
        assertThat(device.isOnline()).isTrue();
        assertThat(device.locationId()).isNull();
        assertThat(device.zoneId()).isNull();
        assertThat(gateway.vendor()).isEqualTo(DeviceVendor.SHELLY);
    }

    @Test
    void listDevicesUsesStatusMapKeyAsVendorDeviceIdEvenWhenBodyIdDiverges() {
        // The JSON body's own "id" field deliberately differs from (and is missing/inconsistent with)
        // the devices_status map key. The map key is the authoritative identifier used to look up
        // metadata and must be what ends up as Device.vendorDeviceId(), not the body's "id".
        String wifiSwitchWithDivergentBodyId = """
                {
                  "switch:0": {"output": false, "apower": 0},
                  "code": "SNSW-001P16EU",
                  "sys": {"mac": "7c87ce7383b4", "uptime": 12345},
                  "wifi": {"sta_ip": "192.168.1.50", "ssid": "LINNET", "rssi": -57},
                  "id": "some-other-divergent-id",
                  "cloud": {"connected": true}
                }
                """;
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getAllStatus()).thenReturn(Map.of("7c87ce7383b4", json(wifiSwitchWithDivergentBodyId)));
        Mockito.when(apiClient.getDeviceListing()).thenReturn(listing(Map.of(
                "7c87ce7383b4", new ShellyDeviceListEntryDto("7c87ce7383b4", "Plug 1", 42L, true)), Map.of()));

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, MAPPER);

        List<Device> devices = gateway.listDevices();

        assertThat(devices).hasSize(1);
        Device device = devices.get(0);
        assertThat(device.vendorDeviceId()).isEqualTo("7c87ce7383b4");
        assertThat(device.name()).isEqualTo("Plug 1");
    }

    @Test
    void listDevicesUsesStatusMapKeyAsVendorDeviceIdWhenBodyIdIsMissing() {
        String wifiSwitchWithoutBodyId = """
                {
                  "switch:0": {"output": false, "apower": 0},
                  "code": "SNSW-001P16EU",
                  "sys": {"mac": "7c87ce7383b4", "uptime": 12345},
                  "wifi": {"sta_ip": "192.168.1.50", "ssid": "LINNET", "rssi": -57},
                  "cloud": {"connected": true}
                }
                """;
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getAllStatus()).thenReturn(Map.of("7c87ce7383b4", json(wifiSwitchWithoutBodyId)));
        Mockito.when(apiClient.getDeviceListing()).thenReturn(listing(Map.of(), Map.of()));

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, MAPPER);

        List<Device> devices = gateway.listDevices();

        assertThat(devices).hasSize(1);
        assertThat(devices.get(0).vendorDeviceId()).isEqualTo("7c87ce7383b4");
    }

    @Test
    void listDevicesSkipsNonWifiCategories() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getAllStatus()).thenReturn(Map.of(
                "7c87ce7383b4", json(WIFI_SWITCH),
                "aabbccddeeff", json(BLE_SENSOR),
                "xb6motion1", json(BLU_MOTION),
                "1705085590760", json(VIRTUAL_GROUP)
        ));
        Mockito.when(apiClient.getDeviceListing()).thenReturn(listing(Map.of(), Map.of()));

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, MAPPER);

        List<Device> devices = gateway.listDevices();

        assertThat(devices).hasSize(1);
        assertThat(devices.get(0).vendorDeviceId()).isEqualTo("7c87ce7383b4");
    }

    @Test
    void listDevicesLeavesNameNullWhenMetadataEndpointFails() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getAllStatus()).thenReturn(Map.of("7c87ce7383b4", json(WIFI_SWITCH)));
        Mockito.when(apiClient.getDeviceListing()).thenThrow(new RuntimeException("404 not found"));

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, MAPPER);

        List<Device> devices = gateway.listDevices();

        assertThat(devices).hasSize(1);
        assertThat(devices.get(0).name()).isNull();
    }

    @Test
    void listDevicesSkipsMalformedWifiCapableEntryButKeepsOthers() {
        // This entry has a "wifi" key (so it passes the WiFi-capability filter) but with a
        // malformed sub-shape that will fail DTO conversion in toDevice.
        String malformedWifiEntry = """
                {
                  "switch:0": {"output": false, "apower": 0},
                  "code": "SNSW-001P16EU",
                  "sys": {"mac": "deadbeef0000", "uptime": 12345},
                  "wifi": "not-an-object",
                  "id": "deadbeef0000",
                  "cloud": {"connected": true}
                }
                """;
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getAllStatus()).thenReturn(Map.of(
                "7c87ce7383b4", json(WIFI_SWITCH),
                "deadbeef0000", json(malformedWifiEntry)
        ));
        Mockito.when(apiClient.getDeviceListing()).thenReturn(listing(Map.of(
                "7c87ce7383b4", new ShellyDeviceListEntryDto("7c87ce7383b4", "Plug 1", 42L, true)), Map.of()));

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, MAPPER);

        List<Device> devices = gateway.listDevices();

        assertThat(devices).hasSize(1);
        assertThat(devices.get(0).vendorDeviceId()).isEqualTo("7c87ce7383b4");
    }

    @Test
    void fetchListingReturnsDevicesAndRoomNamesFromOneApiCall() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getDeviceListing()).thenReturn(listing(
                Map.of("7c87ce7383b4", new ShellyDeviceListEntryDto("7c87ce7383b4", "Plug 1", 42L, true)),
                Map.of("42", new ShellyRoomDto(42L, "Wohnzimmer"))));

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, MAPPER);

        ShellyCloudGateway.ShellyListing result = gateway.fetchListing();

        assertThat(result.devices()).containsKey("7c87ce7383b4");
        assertThat(result.roomNames()).containsEntry(42L, "Wohnzimmer");
        Mockito.verify(apiClient, Mockito.times(1)).getDeviceListing();
    }

    @Test
    void fetchListingReturnsEmptyListingWhenEndpointFails() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getDeviceListing()).thenThrow(new RuntimeException("boom"));

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, MAPPER);

        ShellyCloudGateway.ShellyListing result = gateway.fetchListing();

        assertThat(result.devices()).isEmpty();
        assertThat(result.roomNames()).isEmpty();
    }

    @Test
    void listDevicesWithProvidedListingDoesNotCallApiClientAgain() {
        ShellyApiClient apiClient = Mockito.mock(ShellyApiClient.class);
        Mockito.when(apiClient.getAllStatus()).thenReturn(Map.of("7c87ce7383b4", json(WIFI_SWITCH)));
        ShellyCloudGateway.ShellyListing providedListing = new ShellyCloudGateway.ShellyListing(
                Map.of("7c87ce7383b4", new ShellyDeviceListEntryDto("7c87ce7383b4", "Plug 1", 42L, true)),
                Map.of());

        ShellyCloudGateway gateway = new ShellyCloudGateway(apiClient, MAPPER);

        List<Device> devices = gateway.listDevices(providedListing);

        assertThat(devices).hasSize(1);
        assertThat(devices.get(0).name()).isEqualTo("Plug 1");
        Mockito.verify(apiClient, Mockito.never()).getDeviceListing();
    }
}
