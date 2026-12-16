package com.example.fuelprices;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/catalog/stations/{stationId}/offers")
public class AdminStationFuelController {
    private final StationRepository stations;
    private final FuelTypeRepository types;
    private final StationFuelRepository fuels;
    private final CurrentPriceRepository prices;
    private final PriceHistoryRepository history;
    private final AppUserRepository users;
    private final JdbcTemplate jdbc;

    public AdminStationFuelController(StationRepository stations, FuelTypeRepository types,
            StationFuelRepository fuels, CurrentPriceRepository prices, PriceHistoryRepository history,
            AppUserRepository users, JdbcTemplate jdbc) {
        this.stations = stations; this.types = types; this.fuels = fuels;
        this.prices = prices; this.history = history; this.users = users; this.jdbc = jdbc;
    }

    public record Offer(Long id, Long fuelTypeId, String code, String typeName,
                        String displayName, boolean active, BigDecimal price) {}
    public record Create(Long fuelTypeId, String displayName, BigDecimal price, boolean confirmed) {}
    public record Status(Boolean active, Boolean expectedActive, BigDecimal price, boolean confirmed) {}

    private Long admin(Jwt jwt) {
        if (jwt == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        Long id = Long.valueOf(jwt.getSubject());
        var user = users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!"ADMIN".equals(user.getRole()) || !"ADMIN".equals(jwt.getClaimAsString("role")))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return id;
    }
    private static ResponseStatusException bad(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
    private static ResponseStatusException missing(String reason) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, reason);
    }
    private BigDecimal validPrice(BigDecimal price) {
        if (price == null || price.scale() > 3 || price.compareTo(new BigDecimal("0.300")) < 0 ||
                price.compareTo(new BigDecimal("5.000")) > 0) throw bad("ERR_PRICE_INVALID");
        return price.setScale(3);
    }
    // Serialize assortment changes for each station; individual fuel locks also protect price writes.
    private void lockStation(Long stationId) {
        if (jdbc.queryForList("SELECT id FROM stations WHERE id=? FOR NO KEY UPDATE", Long.class, stationId).isEmpty())
            throw missing("ERR_DUS_NOT_FOUND");
    }

    @GetMapping
    public List<Offer> list(@PathVariable Long stationId, @AuthenticationPrincipal Jwt jwt) {
        admin(jwt);
        if (!stations.existsById(stationId)) throw missing("ERR_DUS_NOT_FOUND");
        return jdbc.query("""
                SELECT sf.id, sf.fuel_type_id, ft.code, ft.name, sf.display_name, sf.active, cp.price
                FROM station_fuels sf JOIN fuel_types ft ON ft.id=sf.fuel_type_id
                LEFT JOIN current_prices cp ON cp.station_fuel_id=sf.id
                WHERE sf.station_id=? ORDER BY sf.active DESC, ft.code, sf.id
                """, (rs, row) -> new Offer(rs.getLong("id"), rs.getLong("fuel_type_id"),
                rs.getString("code"), rs.getString("name"), rs.getString("display_name"),
                rs.getBoolean("active"), rs.getBigDecimal("price")), stationId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void add(@PathVariable Long stationId, @RequestBody Create request, @AuthenticationPrincipal Jwt jwt) {
        Long author = admin(jwt);
        if (request == null || !request.confirmed() || request.fuelTypeId() == null ||
                request.displayName() == null || request.displayName().isBlank() || request.displayName().strip().length() > 255)
            throw bad("ERR_REQUIRED");
        BigDecimal price = validPrice(request.price());
        lockStation(stationId);
        if (!jdbc.queryForList("SELECT id FROM station_fuels WHERE station_id=? AND fuel_type_id=?",
                Long.class, stationId, request.fuelTypeId()).isEmpty())
            throw conflict("Degvielas piedāvājums jau pastāv; aktivizējiet esošo ierakstu");
        Station station = stations.findById(stationId).orElseThrow(() -> missing("ERR_DUS_NOT_FOUND"));
        FuelType type = types.findById(request.fuelTypeId()).orElseThrow(() -> missing("ERR_FUEL_NOT_FOUND"));
        StationFuel offer = fuels.save(new StationFuel(station, type, request.displayName().strip()));
        savePrice(offer, price, author);
    }

    @PutMapping("/{offerId}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void changeStatus(@PathVariable Long stationId, @PathVariable Long offerId,
            @RequestBody Status request, @AuthenticationPrincipal Jwt jwt) {
        Long author = admin(jwt);
        if (request == null || !request.confirmed() || request.active() == null || request.expectedActive() == null ||
                request.active().equals(request.expectedActive())) throw bad("ERR_REQUIRED");
        BigDecimal price = request.active() ? validPrice(request.price()) : null;
        if (!request.active() && request.price() != null) throw bad("ERR_PRICE_INVALID");
        lockStation(stationId);
        if (jdbc.queryForList("SELECT id FROM station_fuels WHERE id=? AND station_id=? FOR UPDATE", Long.class,
                offerId, stationId).isEmpty()) throw missing("ERR_FUEL_NOT_FOUND");
        StationFuel offer = fuels.findById(offerId).orElseThrow(() -> missing("ERR_FUEL_NOT_FOUND"));
        if (offer.isActive() != request.expectedActive()) throw conflict("Piedāvājums ir mainīts; atjaunojiet datus");
        if (!request.active()) {
            Long count = jdbc.queryForObject("SELECT count(*) FROM station_fuels WHERE station_id=? AND active", Long.class, stationId);
            if (count == null || count <= 1) throw conflict("DUS jāpaliek vismaz vienam degvielas veidam");
        }
        offer.setActive(request.active());
        fuels.save(offer);
        // A reactivated offer must have an explicitly entered fresh price, not a fabricated one.
        if (request.active()) savePrice(offer, price, author);
    }

    private void savePrice(StationFuel offer, BigDecimal price, Long author) {
        CurrentPrice current = prices.findByStationFuel_Id(offer.getId()).orElseGet(CurrentPrice::new);
        BigDecimal old = current.getPrice();
        LocalDateTime now = LocalDateTime.now();
        current.setStationFuel(offer); current.setPrice(price); current.setUpdatedAt(now); current.setDemo(false);
        prices.save(current);
        PriceHistory entry = new PriceHistory();
        entry.setStationFuel(offer); entry.setPreviousPrice(old); entry.setPrice(price);
        entry.setRecordedAt(now); entry.setSubmittedByUserId(author); entry.setDemo(false);
        history.save(entry);
    }
}
