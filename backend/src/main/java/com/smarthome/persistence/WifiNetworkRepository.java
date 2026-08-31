package com.smarthome.persistence;

import com.smarthome.persistence.entity.WifiNetworkEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface WifiNetworkRepository extends JpaRepository<WifiNetworkEntity, Long> {
    List<WifiNetworkEntity> findByLocationId(Long locationId);
}
