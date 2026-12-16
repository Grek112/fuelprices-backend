package com.example.fuelprices;

import org.springframework.web.bind.annotation.*;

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
            @PathVariable Long stationId
    ) {

        LocalDateTime sevenDaysAgo =
                LocalDateTime.now().minusDays(7);

        return priceHistoryRepository.findHistory(
                stationId,
                sevenDaysAgo
        ).stream().map(ph -> new PublicPricePoint(ph.getId(), ph.getPrice(),
                ph.getRecordedAt(), ph.getStationFuel(), ph.isDemo())).toList();
    }

    public record PublicPricePoint(Long id, BigDecimal price, LocalDateTime recordedAt,
                                   StationFuel stationFuel, boolean demo) {}
}