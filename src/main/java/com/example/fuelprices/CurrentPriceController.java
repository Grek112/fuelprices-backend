package com.example.fuelprices;

import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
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

    public CurrentPriceController(
            CurrentPriceRepository currentPriceRepository,
            StationFuelRepository stationFuelRepository,
            PriceHistoryRepository priceHistoryRepository
    ) {
        this.currentPriceRepository = currentPriceRepository;
        this.stationFuelRepository = stationFuelRepository;
        this.priceHistoryRepository = priceHistoryRepository;
    }

    @GetMapping("/stations/{stationId}/prices")
    public List<CurrentPrice> getStationPrices(
            @PathVariable Long stationId
    ) {
        return currentPriceRepository.findByStationId(stationId);
    }

    @Transactional
    @PostMapping("/station-fuels/{stationFuelId}/price")
    public CurrentPrice updatePrice(
        @PathVariable Long stationFuelId,
        @RequestBody PriceRequest request,
        @AuthenticationPrincipal Jwt jwt
    ) {

        if (request == null || request.price() == null) {
        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Cena nav norādīta"
        );
    }

    BigDecimal price = request.price();

    if (price.compareTo(new BigDecimal("0.30")) < 0 ||
        price.compareTo(new BigDecimal("5.00")) > 0) {

        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Cena ir ārpus pieļaujamā diapazona (0.30–5.00 EUR)"
        );
    }

        StationFuel stationFuel = stationFuelRepository
                .findForPriceUpdate(stationFuelId)
                .orElseThrow(() ->
                        new RuntimeException("Station fuel not found")
                );

                // Проверяем наличие координат и точности GPS
if (request.latitude() == null ||
        request.longitude() == null ||
        request.accuracyMeters() == null) {

    throw new ResponseStatusException(
            HttpStatus.BAD_REQUEST,
            "GPS dati nav norādīti"
    );
}

double lat = request.latitude();
double lon = request.longitude();
double accuracy = request.accuracyMeters();

if (!Double.isFinite(lat) ||
        !Double.isFinite(lon) ||
        !Double.isFinite(accuracy) ||
        lat < -90 || lat > 90 ||
        lon < -180 || lon > 180 ||
        accuracy < 0 || accuracy > 100) {

    throw new ResponseStatusException(
            HttpStatus.BAD_REQUEST,
            "Nederīgi GPS dati vai nepietiekama precizitāte"
    );
}

// Расстояние от пользователя до АЗС
double distance = calculateDistanceMeters(
        lat,
        lon,
        stationFuel.getStation().getLatitude(),
        stationFuel.getStation().getLongitude()
);

if (distance > 300) {
    throw new ResponseStatusException(
            HttpStatus.FORBIDDEN,
            "Cena var tikt atjaunināta tikai 300 m attālumā no DUS"
    );
}

                

        CurrentPrice currentPrice =
                currentPriceRepository
                        .findByStationFuel_Id(stationFuelId)
                        .orElseGet(CurrentPrice::new);

        BigDecimal previousPrice = currentPrice.getPrice();
        LocalDateTime now = LocalDateTime.now();

        // Обновляем текущую цену
        currentPrice.setStationFuel(stationFuel);
        currentPrice.setPrice(request.price());
        currentPrice.setDemo(false);
        currentPrice.setUpdatedAt(now);

        CurrentPrice savedPrice =
                currentPriceRepository.save(currentPrice);

        // Сохраняем эту же цену в историю
        PriceHistory history = new PriceHistory();

        history.setStationFuel(stationFuel);
        history.setPrice(request.price());
        history.setPreviousPrice(previousPrice);
        history.setRecordedAt(now);

        // Получаем ID пользователя из проверенного JWT
        Long userId = Long.valueOf(jwt.getSubject());
        history.setSubmittedByUserId(userId);

        priceHistoryRepository.save(history);

        return savedPrice;
    }

    public record PriceRequest(
        BigDecimal price,
        Double latitude,
        Double longitude,
        Double accuracyMeters
    ) {
    }

    private double calculateDistanceMeters(
        double lat1,
        double lon1,
        double lat2,
        double lon2
) {
    final double earthRadius = 6371000.0;

    double dLat = Math.toRadians(lat2 - lat1);
    double dLon = Math.toRadians(lon2 - lon1);

    double a =
            Math.pow(Math.sin(dLat / 2), 2) +
            Math.cos(Math.toRadians(lat1)) *
            Math.cos(Math.toRadians(lat2)) *
            Math.pow(Math.sin(dLon / 2), 2);

    double c = 2 * Math.atan2(
            Math.sqrt(a),
            Math.sqrt(Math.max(0, 1 - a))
    );

    return earthRadius * c;
}

}