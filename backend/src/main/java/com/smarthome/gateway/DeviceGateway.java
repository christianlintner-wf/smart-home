package com.smarthome.gateway;

import com.smarthome.domain.Device;
import com.smarthome.domain.DeviceVendor;

import java.util.List;

public interface DeviceGateway {
    DeviceVendor vendor();
    List<Device> listDevices();
}
