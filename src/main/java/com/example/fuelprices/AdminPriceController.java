package com.example.fuelprices;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/stations")
public class AdminPriceController {
    private final StationRepository stations;
    private final StationFuelRepository fuels;
    private final CurrentPriceRepository prices;
    private final PriceHistoryRepository history;
    private final AppUserRepository users;

    public AdminPriceController(StationRepository stations, StationFuelRepository fuels,
            CurrentPriceRepository prices, PriceHistoryRepository history, AppUserRepository users) {
        this.stations = stations; this.fuels = fuels; this.prices = prices;
        this.history = history; this.users = users;
    }

    public record Correction(BigDecimal price, BigDecimal expectedPrice, boolean confirmed) {}

    @PutMapping("/{stationId}/fuels/{stationFuelId}/price")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void correct(@PathVariable Long stationId, @PathVariable Long stationFuelId,
                        @RequestBody Correction request, @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        Long author = Long.valueOf(jwt.getSubject());
        var user = users.findById(author).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!"ADMIN".equals(user.getRole()) || !"ADMIN".equals(jwt.getClaimAsString("role")))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (request == null || !request.confirmed() || request.price() == null ||
            request.expectedPrice() == null || request.price().scale() > 3 ||
            request.price().compareTo(new BigDecimal("0.300")) < 0 ||
            request.price().compareTo(new BigDecimal("5.000")) > 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ERR_PRICE_INVALID");
        if (!stations.existsById(stationId))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "ERR_DUS_NOT_FOUND");
        // Same lock as the ordinary GPS-validated price submission path.
        StationFuel fuel = fuels.findForPriceUpdate(stationFuelId)
                .filter(f -> stationId.equals(f.getStation().getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "ERR_FUEL_NOT_FOUND"));
        CurrentPrice current = prices.findByStationFuel_Id(stationFuelId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Price not found"));
        BigDecimal previous = current.getPrice();
        if (previous.compareTo(request.expectedPrice()) != 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Price changed; refresh first");
        BigDecimal next = request.price().setScale(3);
        if (previous.compareTo(next) == 0 && !current.isDemo())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Price is unchanged");
        LocalDateTime now = LocalDateTime.now();
        current.setPrice(next);
        current.setDemo(false);
        current.setUpdatedAt(now);
        prices.save(current);
        PriceHistory entry = new PriceHistory();
        entry.setStationFuel(fuel);
        entry.setPreviousPrice(previous);
        entry.setPrice(next);
        entry.setRecordedAt(now);
        entry.setSubmittedByUserId(author);
        history.save(entry);
    }
}
