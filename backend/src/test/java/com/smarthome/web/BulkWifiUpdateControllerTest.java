package com.smarthome.web;

import com.smarthome.config.SecurityConfig;
import com.smarthome.domain.WifiSlot;
import com.smarthome.service.BulkWifiUpdateService;
import com.smarthome.web.dto.BulkUpdateReport;
import com.smarthome.web.dto.BulkWifiUpdateRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(BulkWifiUpdateController.class)
@Import(SecurityConfig.class)
class BulkWifiUpdateControllerTest {

    @Autowired MockMvc mockMvc;
    @MockBean BulkWifiUpdateService bulkWifiUpdateService;

    @Test
    void postStartsJobAndReturnsJobId() throws Exception {
        when(bulkWifiUpdateService.startBulkUpdate(any(), anyString())).thenReturn("job-123");
        when(bulkWifiUpdateService.getReport("job-123")).thenReturn(new BulkUpdateReport("job-123", "RUNNING", List.of()));

        mockMvc.perform(post("/api/v1/devices/wifi/bulk-update")
                        .with(httpBasic("test-user", "test-pass"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"vendorDeviceIds":["shelly-1"],"slot":"PRIMARY","wifiNetworkId":1}
                            """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value("job-123"));
    }

    @Test
    void getReturnsJobStatus() throws Exception {
        when(bulkWifiUpdateService.getReport("job-123"))
                .thenReturn(new BulkUpdateReport("job-123", "COMPLETED", List.of()));

        mockMvc.perform(get("/api/v1/devices/wifi/bulk-update/job-123").with(httpBasic("test-user", "test-pass")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void postUsesAuthenticatedUserAsTriggeredBy() throws Exception {
        when(bulkWifiUpdateService.startBulkUpdate(any(), anyString())).thenReturn("job-123");
        when(bulkWifiUpdateService.getReport("job-123")).thenReturn(new BulkUpdateReport("job-123", "RUNNING", List.of()));

        mockMvc.perform(post("/api/v1/devices/wifi/bulk-update")
                        .with(httpBasic("test-user", "test-pass"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"vendorDeviceIds":["shelly-1"],"slot":"PRIMARY","wifiNetworkId":1}
                            """))
                .andExpect(status().isOk());

        verify(bulkWifiUpdateService).startBulkUpdate(any(), eq("test-user"));
    }
}
