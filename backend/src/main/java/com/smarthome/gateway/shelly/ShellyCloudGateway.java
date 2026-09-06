package com.smarthome.gateway.shelly;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;
import com.smarthome.gateway.ShellyWifiCapableGateway;
import com.smarthome.gateway.WifiConfig;
import com.smarthome.gateway.WifiStationConfig;
import com.smarthome.gateway.shelly.dto.ShellyDeviceListEntryDto;
import com.smarthome.gateway.shelly.dto.ShellyDeviceListResponse;
import com.smarthome.gateway.shelly.dto.ShellyDeviceStatusDto;
import com.smarthome.gateway.shelly.dto.ShellyRoomDto;
import com.smarthome.gateway.shelly.dto.ShellyStationConfigDto;
import com.smarthome.gateway.shelly.dto.ShellyWifiConfigDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Component
public class ShellyCloudGateway implements ShellyWifiCapableGateway {

    private static final Logger log = LoggerFactory.getLogger(ShellyCloudGateway.class);

    private final ShellyApiClient apiClient;
    private final ObjectMapper objectMapper;

    public ShellyCloudGateway(ShellyApiClient apiClient, ObjectMapper objectMapper) {
        this.apiClient = apiClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public DeviceVendor vendor() {
        return DeviceVendor.SHELLY;
    }

    /** Device metadata and room names fetched together in a single Shelly Cloud API call. */
    public record ShellyListing(Map<String, ShellyDeviceListEntryDto> devices, Map<Long, String> roomNames) {
        public static ShellyListing empty() {
            return new ShellyListing(Map.of(), Map.of());
        }
    }

    @Override
    public List<Device> listDevices() {
        return listDevices(fetchListing());
    }

    /** Same as {@link #listDevices()}, but reuses a listing already fetched this sync cycle. */
    public List<Device> listDevices(ShellyListing listing) {
        return apiClient.getAllStatus().entrySet().stream()
                .filter(entry -> isWifiCapable(entry.getKey(), entry.getValue()))
                .map(entry -> toDeviceOrSkip(entry.getKey(), entry.getValue(), listing.devices()))
                .flatMap(Optional::stream)
                .toList();
    }

    /**
     * Converts a WiFi-capable status entry to a {@link Device}, or empty if the entry's shape
     * doesn't match what we expect (e.g. an unexpected device generation, or a malformed "wifi"
     * sub-object). A single malformed entry must never abort the whole sync.
     */
    private Optional<Device> toDeviceOrSkip(String id, JsonNode statusNode, Map<String, ShellyDeviceListEntryDto> metadata) {
        try {
            return Optional.of(toDevice(id, statusNode, metadata));
        } catch (Exception e) {
            log.warn("skipping malformed WiFi-capable device entry, id={}", id, e);
            return Optional.empty();
        }
    }

    private boolean isWifiCapable(String id, JsonNode node) {
        boolean wifiCapable = node.has("wifi");
        if (!wifiCapable) {
            log.debug("skipping non-WiFi device entry, id={}, keys={}", id, fieldNames(node));
        }
        return wifiCapable;
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private Device toDevice(String id, JsonNode statusNode, Map<String, ShellyDeviceListEntryDto> metadata) {
        ShellyDeviceStatusDto status = objectMapper.convertValue(statusNode, ShellyDeviceStatusDto.class);
        ShellyDeviceListEntryDto entry = metadata.get(id);
        String name = entry != null ? entry.name() : null;
        boolean online = status.cloud() != null && status.cloud().connected();
        return new Device(id, DeviceVendor.SHELLY, name, null, null, status.code(), online, Instant.now());
    }

    /**
     * Fetches device metadata (name, room) and room names together in a single call to the
     * Shelly Cloud device-list endpoint. Falls back to an empty listing if the endpoint is
     * unavailable, so a sync never fails outright because of it — names/zones just stay
     * unset for that sync run.
     */
    public ShellyListing fetchListing() {
        try {
            ShellyDeviceListResponse.Data data = apiClient.getDeviceListing();
            Map<Long, String> roomNames = data.rooms().values().stream()
                    .collect(Collectors.toMap(ShellyRoomDto::id, ShellyRoomDto::name));
            return new ShellyListing(data.devices(), roomNames);
        } catch (Exception e) {
            log.warn("Shelly device-list endpoint unavailable, device names/rooms and zone names will be missing this sync", e);
            return ShellyListing.empty();
        }
    }

    @Override
    public WifiConfig getWifiConfig(String vendorDeviceId) {
        Object rpcResult = apiClient.callRpc(vendorDeviceId, "WiFi.GetConfig", null);
        ShellyWifiConfigDto dto = objectMapper.convertValue(rpcResult, ShellyWifiConfigDto.class);
        return new WifiConfig(toStationConfig(dto.sta()), toStationConfig(dto.sta1()));
    }

    @Override
    public void setWifiConfig(String vendorDeviceId, WifiConfig config) {
        Map<String, Object> params = new HashMap<>();
        if (config.primary() != null) {
            params.put("sta", toRpcParams(config.primary()));
        }
        if (config.backup() != null) {
            params.put("sta1", toRpcParams(config.backup()));
        }
        apiClient.callRpc(vendorDeviceId, "WiFi.SetConfig", params);
    }

    private static WifiStationConfig toStationConfig(ShellyStationConfigDto dto) {
        if (dto == null) return null;
        return new WifiStationConfig(dto.enable(), dto.ssid(), null);
    }

    private static Map<String, Object> toRpcParams(WifiStationConfig station) {
        Map<String, Object> map = new HashMap<>();
        map.put("enable", station.enabled());
        map.put("ssid", station.ssid());
        map.put("pass", station.password());
        return map;
    }
}
