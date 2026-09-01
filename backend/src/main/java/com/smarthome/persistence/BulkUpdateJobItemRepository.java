package com.smarthome.persistence;

import com.smarthome.persistence.entity.BulkUpdateJobItemEntity;
import com.smarthome.persistence.entity.BulkUpdateJobItemId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BulkUpdateJobItemRepository extends JpaRepository<BulkUpdateJobItemEntity, BulkUpdateJobItemId> {
    List<BulkUpdateJobItemEntity> findByJobId(String jobId);
}
