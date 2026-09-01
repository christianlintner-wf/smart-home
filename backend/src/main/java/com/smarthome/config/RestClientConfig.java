package com.smarthome.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.gateway.shelly.ShellyApiClient;
import com.smarthome.gateway.shelly.ShellyCloudProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(ShellyCloudProperties.class)
public class RestClientConfig {

    @Bean
    public RestClient shellyRestClient(ShellyCloudProperties properties) {
        return RestClient.builder().baseUrl(properties.getServerUri()).build();
    }

    @Bean
    public ShellyApiClient shellyApiClient(RestClient shellyRestClient, ShellyCloudProperties properties, ObjectMapper objectMapper) {
        return new ShellyApiClient(shellyRestClient, properties, objectMapper);
    }
}
