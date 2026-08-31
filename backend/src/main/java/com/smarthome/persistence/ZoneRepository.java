package com.smarthome.persistence;

import com.smarthome.persistence.entity.ZoneEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ZoneRepository extends JpaRepository<ZoneEntity, Long> {
    List<ZoneEntity> findByLocationId(Long locationId);
    Optional<ZoneEntity> findByExternalRoomId(String externalRoomId);
}
