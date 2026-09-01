package com.smarthome.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.config.SecurityConfig;
import com.smarthome.domain.Location;
import com.smarthome.service.LocationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(LocationController.class)
@Import(SecurityConfig.class)
class LocationControllerTest {

    @Autowired MockMvc mockMvc;
    @MockBean LocationService locationService;

    @Test
    void getLocationsReturnsJsonArray() throws Exception {
        when(locationService.listLocations()).thenReturn(List.of(new Location(1L, "Maria Enzersdorf")));

        mockMvc.perform(get("/api/v1/locations").with(httpBasic("test-user", "test-pass")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].name").value("Maria Enzersdorf"));
    }

    @Test
    void getLocationsWithoutAuthReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/locations"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getLocationsWithWrongCredentialsReturnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/locations").with(httpBasic("test-user", "wrong-pass")))
                .andExpect(status().isUnauthorized());
    }
}
