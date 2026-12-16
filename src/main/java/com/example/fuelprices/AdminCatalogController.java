package com.example.fuelprices;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api/admin/catalog")
public class AdminCatalogController {
    private final StationRepository stations;
    private final FuelTypeRepository types;
    private final StationFuelRepository fuels;
    private final CurrentPriceRepository prices;
    private final PriceHistoryRepository history;
    private final PromotionRepository promotions;
    private final JdbcTemplate jdbc;

    public AdminCatalogController(StationRepository stations, FuelTypeRepository types,
            StationFuelRepository fuels, CurrentPriceRepository prices, PriceHistoryRepository history,
            PromotionRepository promotions, JdbcTemplate jdbc) {
        this.stations = stations; this.types = types; this.fuels = fuels; this.prices = prices;
        this.history = history; this.promotions = promotions; this.jdbc = jdbc;
    }

    public record FuelInput(Long fuelTypeId, String displayName, BigDecimal price) {}
    public record StationInput(String name, String brand, String address, Double latitude,
                               Double longitude, List<FuelInput> fuels) {}
    public record PromotionInput(String title, String brand, String category, String description,
                                 String validUntil, Boolean active) {}

    private long admin(Jwt jwt) {
        if (jwt == null || !"ADMIN".equals(jwt.getClaimAsString("role")))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return Long.parseLong(jwt.getSubject());
    }
    private static ResponseStatusException bad(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }
    private static ResponseStatusException missing(String msg) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, msg);
    }
    private static String required(String s, int max) {
        if (s == null || s.isBlank() || s.strip().length() > max) throw bad("Nederīgi obligātie dati");
        return s.strip();
    }
    private static String optional(String s, int max) {
        if (s == null || s.isBlank()) return null;
        if (s.strip().length() > max) throw bad("Teksts ir pārāk garš");
        return s.strip();
    }
    private static BigDecimal validPrice(BigDecimal price) {
        if (price == null || price.compareTo(new BigDecimal("0.300")) < 0 ||
            price.compareTo(new BigDecimal("5.000")) > 0 || price.scale() > 3)
            throw bad("Cena: 0.300–5.000 EUR/l, ne vairāk kā 3 cipari aiz komata");
        return price.setScale(3);
    }
    private void updateStation(Station station, StationInput input) {
        if (input == null || input.latitude() == null || input.longitude() == null ||
            !Double.isFinite(input.latitude()) || !Double.isFinite(input.longitude()) ||
            Math.abs(input.latitude()) > 90 || Math.abs(input.longitude()) > 180)
            throw bad("Nederīgas koordinātas");
        station.setName(required(input.name(), 255));
        station.setBrand(required(input.brand(), 255));
        station.setAddress(required(input.address(), 255));
        station.setLatitude(input.latitude()); station.setLongitude(input.longitude());
    }
    @GetMapping("/fuel-types")
    public List<FuelType> fuelTypes(@AuthenticationPrincipal Jwt jwt) {
        admin(jwt); return types.findAll(org.springframework.data.domain.Sort.by("name", "id"));
    }
    @PostMapping("/stations")
    @Transactional
    public Station createStation(@RequestBody StationInput input, @AuthenticationPrincipal Jwt jwt) {
        long author = admin(jwt);
        Station station = new Station(); updateStation(station, input);
        if (input.fuels() == null || input.fuels().isEmpty() || input.fuels().size() > 100)
            throw bad("Izvēlieties vismaz vienu degvielas veidu");
        // Validate every offer before creating the station. A type may have different branded names.
        Set<String> seen = new HashSet<>();
        List<FuelType> resolved = new ArrayList<>();
        for (FuelInput f : input.fuels()) {
            if (f == null || f.fuelTypeId() == null) throw bad("Nav norādīts degvielas veids");
            String name = required(f.displayName(), 255);
            if (!seen.add(f.fuelTypeId() + ":" + name.toLowerCase(Locale.ROOT))) throw bad("Atkārtots degvielas piedāvājums");
            resolved.add(types.findById(f.fuelTypeId()).orElseThrow(() -> bad("Degvielas veids nav atrasts")));
            validPrice(f.price());
        }
        if (stations.findAll().stream().anyMatch(s -> station.getAddress().equalsIgnoreCase(s.getAddress())
                && station.getBrand().equalsIgnoreCase(s.getBrand())))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "DUS jau pastāv");
        stations.save(station);
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < input.fuels().size(); i++) {
            FuelInput f = input.fuels().get(i);
            StationFuel offer = fuels.save(new StationFuel(station, resolved.get(i), required(f.displayName(), 255)));
            BigDecimal price = validPrice(f.price());
            CurrentPrice current = new CurrentPrice(); current.setStationFuel(offer); current.setPrice(price); current.setUpdatedAt(now);
            prices.save(current);
            PriceHistory entry = new PriceHistory(); entry.setStationFuel(offer); entry.setPrice(price);
            entry.setPreviousPrice(null); entry.setRecordedAt(now); entry.setSubmittedByUserId(author);
            history.save(entry);
        }
        return station;
    }
    @PutMapping("/stations/{id}")
    @Transactional
    public Station editStation(@PathVariable Long id, @RequestBody StationInput input, @AuthenticationPrincipal Jwt jwt) {
        admin(jwt);
        Station station = stations.findById(id).orElseThrow(() -> missing("DUS nav atrasta"));
        updateStation(station, input);
        if (stations.findAll().stream().anyMatch(s -> !id.equals(s.getId()) && station.getAddress().equalsIgnoreCase(s.getAddress())
                && station.getBrand().equalsIgnoreCase(s.getBrand())))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "DUS jau pastāv");
        // Existing offers and price history are deliberately preserved.
        return stations.save(station);
    }
    @GetMapping("/promotions")
    public List<Promotion> allPromotions(@AuthenticationPrincipal Jwt jwt) {
        admin(jwt); return promotions.findAll(org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC,"id"));
    }
    private record PromotionData(String title, String brand, String category, String description, LocalDate until, boolean active) {}
    private PromotionData promotionData(PromotionInput p) {
        if (p == null || p.active() == null) throw bad("Nav norādīts akcijas statuss");
        String category = required(p.category(), 255);
        if (!Set.of("DEGVIELA", "VEIKALS", "AUTOMAZGATAVA").contains(category)) throw bad("Nederīga kategorija");
        LocalDate until = null;
        if (p.validUntil() != null && !p.validUntil().isBlank()) {
            try { until = LocalDate.parse(p.validUntil().strip()); }
            catch (java.time.DateTimeException e) { throw bad("Nederīgs datums"); }
        }
        return new PromotionData(required(p.title(), 255), required(p.brand(), 255), category, optional(p.description(), 10000), until, p.active());
    }
    @PostMapping("/promotions")
    @Transactional
    public void createPromotion(@RequestBody PromotionInput input, @AuthenticationPrincipal Jwt jwt) {
        admin(jwt); var p = promotionData(input);
        jdbc.update("INSERT INTO promotions(title,brand,category,description,valid_until,active) VALUES (?,?,?,?,?,?)",
                p.title(), p.brand(), p.category(), p.description(), p.until(), p.active());
    }
    @PutMapping("/promotions/{id}")
    @Transactional
    public void editPromotion(@PathVariable Long id, @RequestBody PromotionInput input, @AuthenticationPrincipal Jwt jwt) {
        admin(jwt); var p = promotionData(input);
        if (jdbc.update("UPDATE promotions SET title=?,brand=?,category=?,description=?,valid_until=?,active=? WHERE id=?",
                p.title(), p.brand(), p.category(), p.description(), p.until(), p.active(), id) == 0)
            throw missing("Akcija nav atrasta");
    }
    @DeleteMapping("/promotions/{id}")
    @Transactional
    public void deletePromotion(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        admin(jwt);
        if (jdbc.queryForList("SELECT id FROM promotions WHERE id=? FOR UPDATE", Long.class, id).isEmpty())
            throw missing("Akcija nav atrasta");
        jdbc.update("DELETE FROM favorite_promotions WHERE promotion_id=?", id);
        // favorite_activity keeps historical snapshots, not a foreign key to the promotion.
        jdbc.update("DELETE FROM promotions WHERE id=?", id);
    }
}
