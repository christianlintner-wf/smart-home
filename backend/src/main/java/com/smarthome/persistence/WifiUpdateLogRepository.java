package com.smarthome.persistence;

import com.smarthome.persistence.entity.WifiUpdateLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WifiUpdateLogRepository extends JpaRepository<WifiUpdateLogEntity, Long> {}
