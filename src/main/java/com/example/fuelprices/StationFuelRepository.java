package com.example.fuelprices;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StationFuelRepository
        extends JpaRepository<StationFuel, Long> {

    @Query("select sf from StationFuel sf where sf.station.id = :stationId and sf.active = true")
    List<StationFuel> findByStation_Id(@Param("stationId") Long stationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select sf from StationFuel sf where sf.id = :id and sf.active = true")
    Optional<StationFuel> findForPriceUpdate(@Param("id") Long id);
}