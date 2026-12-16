package com.example.fuelprices;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.math.BigDecimal;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@RestController
@RequestMapping("/api")
public class PriceHistoryController {

    private final PriceHistoryRepository priceHistoryRepository;

    public PriceHistoryController(
            PriceHistoryRepository priceHistoryRepository
    ) {
        this.priceHistoryRepository = priceHistoryRepository;
    }

    @GetMapping("/stations/{stationId}/price-history")
    @Transactional(readOnly = true)
    public List<PublicPricePoint> getPriceHistory(
            @PathVariable Long stationId,
            @RequestParam(name = "days", defaultValue = "7") int days,
            @RequestParam(name = "stationFuelId", defaultValue = "0") Long stationFuelId
    ) {
        if (days != 7 && days != 30 && days != 90) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "days must be 7, 30 or 90");
        }
        if (stationFuelId < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid stationFuelId");
        }
        LocalDateTime now = LocalDateTime.now();
        return priceHistoryRepository.findHistory(
                stationId, stationFuelId, now.minusDays(days), now
        ).stream().map(ph -> new PublicPricePoint(ph.getId(), ph.getPrice(),
                ph.getRecordedAt(), ph.getStationFuel(), ph.isDemo())).toList();
    }

    public record PublicPricePoint(Long id, BigDecimal price, LocalDateTime recordedAt,
                                   StationFuel stationFuel, boolean demo) {}
}
