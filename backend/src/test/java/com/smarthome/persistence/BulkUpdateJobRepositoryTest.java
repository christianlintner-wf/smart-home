package com.smarthome.persistence;

import com.smarthome.AbstractIntegrationTest;
import com.smarthome.persistence.entity.BulkUpdateJobEntity;
import com.smarthome.persistence.entity.BulkUpdateJobItemEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BulkUpdateJobRepositoryTest extends AbstractIntegrationTest {

    @Autowired BulkUpdateJobRepository jobRepository;
    @Autowired BulkUpdateJobItemRepository jobItemRepository;

    @Test
    void savesJobWithItems() {
        String jobId = UUID.randomUUID().toString();
        jobRepository.save(new BulkUpdateJobEntity(jobId, "RUNNING", Instant.now(), null));
        jobItemRepository.save(new BulkUpdateJobItemEntity(jobId, "shelly-1", "OldNet", "LINNET", "PENDING", null));

        assertThat(jobRepository.findById(jobId)).isPresent();
        assertThat(jobItemRepository.findByJobId(jobId)).hasSize(1);
    }
}
