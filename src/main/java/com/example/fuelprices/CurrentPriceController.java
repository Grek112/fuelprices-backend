package com.example.fuelprices;

import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

@RestController
@RequestMapping("/api")
public class CurrentPriceController {
    private final CurrentPriceRepository currentPriceRepository;
    private final StationFuelRepository stationFuelRepository;
    private final PriceHistoryRepository priceHistoryRepository;
    private final StationRepository stationRepository;
    private final JdbcTemplate jdbc;

    public CurrentPriceController(CurrentPriceRepository currentPriceRepository,
            StationFuelRepository stationFuelRepository, PriceHistoryRepository priceHistoryRepository,
            StationRepository stationRepository, JdbcTemplate jdbc) {
        this.currentPriceRepository = currentPriceRepository;
        this.stationFuelRepository = stationFuelRepository;
        this.priceHistoryRepository = priceHistoryRepository;
        this.stationRepository = stationRepository;
        this.jdbc = jdbc;
    }

    @GetMapping("/stations/{stationId}/prices")
    public List<CurrentPrice> getStationPrices(@PathVariable Long stationId) {
        return currentPriceRepository.findByStationId(stationId);
    }

    @Transactional
    @PostMapping("/station-fuels/{stationFuelId}/price")
    public CurrentPrice updatePrice(@PathVariable Long stationFuelId, @RequestBody PriceRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        long author = ActiveAccountGuard.requireActive(jdbc, jwt);
        if (request == null || !Boolean.TRUE.equals(request.confirmed()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ERR_PRICE_CONFIRMATION_REQUIRED");
        if (!PriceSubmissionValidation.validPrice(request.price()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ERR_PRICE_INVALID");
        if (request.stationId() == null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ERR_DUS_NOT_FOUND");
        if (!stationRepository.existsById(request.stationId()))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "ERR_DUS_NOT_FOUND");
        StationFuel stationFuel = stationFuelRepository.findForPriceUpdate(stationFuelId)
                .filter(fuel -> request.stationId().equals(fuel.getStation().getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "ERR_FUEL_NOT_FOUND"));
        if (!PriceSubmissionValidation.validCoordinates(request.latitude(), request.longitude()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ERR_LOCATION_UNAVAILABLE");
        if (!PriceSubmissionValidation.validAccuracy(request.accuracyMeters()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ERR_LOCATION_ACCURACY");
        double distance = PriceSubmissionValidation.distanceMeters(request.latitude(), request.longitude(),
                stationFuel.getStation().getLatitude(), stationFuel.getStation().getLongitude());
        if (!Double.isFinite(distance) || distance > 300)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "ERR_DISTANCE_EXCEEDED");

        BigDecimal price = request.price().setScale(3);
        CurrentPrice currentPrice = currentPriceRepository.findByStationFuel_Id(stationFuelId)
                .orElseGet(CurrentPrice::new);
        BigDecimal previousPrice = currentPrice.getPrice();
        LocalDateTime now = LocalDateTime.now();
        currentPrice.setStationFuel(stationFuel);
        currentPrice.setPrice(price);
        currentPrice.setDemo(false);
        currentPrice.setUpdatedAt(now);
        CurrentPrice savedPrice = currentPriceRepository.save(currentPrice);

        PriceHistory history = new PriceHistory();
        history.setStationFuel(stationFuel);
        history.setPrice(price);
        history.setPreviousPrice(previousPrice);
        history.setRecordedAt(now);
        history.setSubmittedByUserId(author);
        priceHistoryRepository.save(history);
        return savedPrice;
    }

    public record PriceRequest(BigDecimal price, Double latitude, Double longitude,
            Double accuracyMeters, Long stationId, Boolean confirmed) {}
}
