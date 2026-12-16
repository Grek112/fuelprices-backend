package com.example.fuelprices;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import java.time.LocalDateTime;
import java.util.List;

public interface PriceHistoryRepository
        extends JpaRepository<PriceHistory, Long> {

    @EntityGraph(attributePaths = {"stationFuel", "stationFuel.station", "stationFuel.fuelType"})
    @Query(value = """
        SELECT ph FROM PriceHistory ph
        WHERE (:allUsers = true OR ph.submittedByUserId = :userId)
          AND (:fuelCode = '' OR ph.stationFuel.fuelType.code = :fuelCode)
        ORDER BY ph.recordedAt DESC, ph.id DESC
        """, countQuery = """
        SELECT count(ph) FROM PriceHistory ph
        WHERE (:allUsers = true OR ph.submittedByUserId = :userId)
          AND (:fuelCode = '' OR ph.stationFuel.fuelType.code = :fuelCode)
        """)
    Page<PriceHistory> findProfileHistory(@Param("allUsers") boolean allUsers,
        @Param("userId") Long userId, @Param("fuelCode") String fuelCode, Pageable pageable);

    @EntityGraph(attributePaths = {"stationFuel", "stationFuel.station", "stationFuel.fuelType"})
    @Query("""
        SELECT ph
        FROM PriceHistory ph
        WHERE ph.stationFuel.station.id = :stationId
          AND ph.stationFuel.active = true
          AND (:stationFuelId = 0 OR ph.stationFuel.id = :stationFuelId)
          AND ph.recordedAt >= :fromDate
          AND ph.recordedAt <= :toDate
        ORDER BY ph.recordedAt ASC, ph.id ASC
        """)
    List<PriceHistory> findHistory(
            @Param("stationId") Long stationId,
            @Param("stationFuelId") Long stationFuelId,
            @Param("fromDate") LocalDateTime fromDate,
            @Param("toDate") LocalDateTime toDate
    );
}
