package com.smarthome.persistence;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.persistence.entity.WifiUpdateLogEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class WifiUpdateLogRepositoryTest extends AbstractIntegrationTest {

    @Autowired WifiUpdateLogRepository repository;

    @Test
    void savesAndFindsLogEntry() {
        WifiUpdateLogEntity saved = repository.save(new WifiUpdateLogEntity(
                "shelly-1", "PRIMARY", "OldNet", "LINNET", "SUCCESS", null, "christian.lintner@icloud.com", Instant.now()));

        assertThat(repository.findById(saved.getId())).isPresent();
    }
}
