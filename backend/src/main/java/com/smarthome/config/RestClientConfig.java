package com.smarthome.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.gateway.goe.GoeApiClient;
import com.smarthome.gateway.goe.GoeChargerProperties;
import com.smarthome.gateway.shelly.ShellyApiClient;
import com.smarthome.gateway.shelly.ShellyCloudProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties({ShellyCloudProperties.class, GoeChargerProperties.class})
public class RestClientConfig {

    @Bean
    public RestClient shellyRestClient(ShellyCloudProperties properties) {
        return RestClient.builder().baseUrl(properties.getServerUri()).build();
    }

    @Bean
    public ShellyApiClient shellyApiClient(RestClient shellyRestClient, ShellyCloudProperties properties, ObjectMapper objectMapper) {
        return new ShellyApiClient(shellyRestClient, properties, objectMapper);
    }

    @Bean
    public RestClient goeRestClient() {
        return RestClient.builder().build();
    }

    @Bean
    public GoeApiClient goeApiClient(RestClient goeRestClient) {
        return new GoeApiClient(goeRestClient);
    }
}
