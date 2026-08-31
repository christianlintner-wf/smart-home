package com.smarthome.persistence;

import com.smarthome.persistence.entity.DeviceEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface DeviceRepository extends JpaRepository<DeviceEntity, String> {

    @Query("""
        SELECT d FROM DeviceEntity d
        WHERE (:locationId IS NULL OR d.locationId = :locationId)
          AND (:zoneId IS NULL OR d.zoneId = :zoneId)
          AND (:vendor IS NULL OR d.vendor = :vendor)
        """)
    List<DeviceEntity> findByFilters(@Param("locationId") Long locationId,
                                      @Param("zoneId") Long zoneId,
                                      @Param("vendor") String vendor);
}
