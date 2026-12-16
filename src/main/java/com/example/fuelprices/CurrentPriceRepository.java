package com.example.fuelprices;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CurrentPriceRepository
        extends JpaRepository<CurrentPrice, Long> {

    Optional<CurrentPrice> findByStationFuel_Id(Long stationFuelId);

    @Query("""
            SELECT p
            FROM CurrentPrice p
            WHERE p.stationFuel.station.id = :stationId
              AND p.stationFuel.active = true
            ORDER BY p.stationFuel.id
            """)
    List<CurrentPrice> findByStationId(
            @Param("stationId") Long stationId
    );
}