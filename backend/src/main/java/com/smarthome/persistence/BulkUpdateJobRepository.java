package com.smarthome.persistence;

import com.smarthome.persistence.entity.BulkUpdateJobEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BulkUpdateJobRepository extends JpaRepository<BulkUpdateJobEntity, String> {}
