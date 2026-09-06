package com.smarthome.gateway.goe;

import com.smarthome.gateway.goe.dto.GoeStatusDto;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoeApiClientTest {

    @Test
    void getStatusCallsSerialScopedUrlWithBearerTokenAndParsesCarField() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        server.expect(requestTo("https://123456.api.v3.go-e.io/api/status?filter=car"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer test-token"))
                .andRespond(withSuccess("""
                    {"car": 2}
                    """, MediaType.APPLICATION_JSON));

        GoeApiClient client = new GoeApiClient(restClient);

        GoeStatusDto result = client.getStatus("123456", "test-token");

        assertThat(result.car()).isEqualTo(2);
        server.verify();
    }
}
