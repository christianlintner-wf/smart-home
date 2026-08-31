package com.smarthome.persistence;

import com.smarthome.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class FlywayMigrationTest extends AbstractIntegrationTest {

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void locationAndZoneTablesExist() {
        Integer locationRows = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM location", Integer.class);
        Integer zoneRows = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM zone", Integer.class);
        assertThat(locationRows).isZero();
        assertThat(zoneRows).isZero();
    }
}
