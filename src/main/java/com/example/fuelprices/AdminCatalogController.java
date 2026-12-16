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
                                 String validUntil, Boolean active, String imageAction, String imageBase64, Long stationId, List<Long> stationIds) {}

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
        // Each fuel type has at most one offer per station.
        Set<Long> seen = new HashSet<>();
        List<FuelType> resolved = new ArrayList<>();
        for (FuelInput f : input.fuels()) {
            if (f == null || f.fuelTypeId() == null) throw bad("Nav norādīts degvielas veids");
            String name = required(f.displayName(), 255);
            if (!seen.add(f.fuelTypeId())) throw bad("Atkārtots degvielas piedāvājums");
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
        if (jdbc.queryForList("SELECT id FROM stations WHERE id=? FOR UPDATE", Long.class, id).isEmpty())
            throw missing("DUS nav atrasta");
        Station station = stations.findById(id).orElseThrow(() -> missing("DUS nav atrasta"));
        updateStation(station, input);
        if (jdbc.queryForObject("SELECT count(*) FROM promotion_stations ps JOIN promotions p ON p.id=ps.promotion_id WHERE ps.station_id=? AND lower(p.brand)<>lower(?)", Long.class, id, station.getBrand()) > 0)
            throw bad("DUS ir piesaistīta cita tīkla akcijām");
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
    private record PromotionData(String title, String brand, String category, String description, LocalDate until, boolean active, List<Long> stationIds) {
        Long legacyStationId() { return stationIds.size() == 1 ? stationIds.get(0) : null; }
    }
    private PromotionData promotionData(PromotionInput p) {
        if (p == null || p.active() == null) throw bad("Nav norādīts akcijas statuss");
        String category = required(p.category(), 255);
        if (!Set.of("DEGVIELA", "VEIKALS", "AUTOMAZGATAVA").contains(category)) throw bad("Nederīga kategorija");
        LocalDate until = null;
        if (p.validUntil() != null && !p.validUntil().isBlank()) {
            try { until = LocalDate.parse(p.validUntil().strip()); }
            catch (java.time.DateTimeException e) { throw bad("Nederīgs datums"); }
        }
        String requestedBrand = required(p.brand(), 255);
        List<Long> ids = p.stationIds() == null
                ? (p.stationId() == null ? List.of() : List.of(p.stationId())) : p.stationIds();
        if (ids.size() > 1000 || ids.stream().anyMatch(id -> id == null || id <= 0)
                || new HashSet<>(ids).size() != ids.size()) throw bad("Nederīgs DUS saraksts");
        if (p.stationIds() != null && p.stationId() != null &&
                (ids.size() != 1 || !ids.get(0).equals(p.stationId()))) throw bad("Nesaderīgi DUS dati");
        ids = ids.stream().sorted().toList();
        String brand = stations.findAll().stream().map(Station::getBrand).filter(Objects::nonNull)
                .filter(name -> name.equalsIgnoreCase(requestedBrand)).sorted().findFirst()
                .orElseThrow(() -> bad("Izvēlieties DUS tīklu no kataloga"));
        for (Long stationId : ids) {
            var found = jdbc.queryForList("SELECT brand FROM stations WHERE id=? FOR SHARE", String.class, stationId);
            if (found.isEmpty() || !brand.equalsIgnoreCase(found.get(0))) throw bad("DUS neatbilst izvēlētajam tīklam");
        }
        return new PromotionData(required(p.title(), 255), brand, category, optional(p.description(), 10000), until, p.active(), ids);
    }
    private void replacePromotionStations(Long id, List<Long> stationIds) {
        jdbc.update("DELETE FROM promotion_stations WHERE promotion_id=?", id);
        for (Long stationId : stationIds)
            jdbc.update("INSERT INTO promotion_stations(promotion_id,station_id) VALUES (?,?)", id, stationId);
    }

    @PostMapping("/promotions")
    @Transactional
    public void createPromotion(@RequestBody PromotionInput input, @AuthenticationPrincipal Jwt jwt) {
        admin(jwt); var p = promotionData(input);
        var image = PromotionImageData.parse(input.imageAction(), input.imageBase64());
        Long id = jdbc.queryForObject("INSERT INTO promotions(title,brand,category,description,valid_until,active,image_name,image_data,station_id) VALUES (?,?,?,?,?,?,?,?,?) RETURNING id",
                Long.class, p.title(), p.brand(), p.category(), p.description(), p.until(), p.active(), image.name(), image.bytes(), p.legacyStationId());
        replacePromotionStations(id, p.stationIds());
    }
    @PutMapping("/promotions/{id}")
    @Transactional
    public void editPromotion(@PathVariable Long id, @RequestBody PromotionInput input, @AuthenticationPrincipal Jwt jwt) {
        admin(jwt); var p = promotionData(input);
        var image = PromotionImageData.parse(input.imageAction(), input.imageBase64());
        if (jdbc.queryForList("SELECT id FROM promotions WHERE id=? FOR UPDATE", Long.class, id).isEmpty())
            throw missing("Akcija nav atrasta");
        if (input.stationIds() == null && jdbc.queryForObject("SELECT count(*) FROM promotion_stations WHERE promotion_id=?", Long.class, id) > 1)
            throw bad("Atjauniniet lietotni, lai rediģētu vairākām DUS piesaistītu akciju");
        jdbc.update("UPDATE promotions SET title=?,brand=?,category=?,description=?,valid_until=?,active=?,station_id=? WHERE id=?",
                p.title(), p.brand(), p.category(), p.description(), p.until(), p.active(), p.legacyStationId(), id);
        replacePromotionStations(id, p.stationIds());
        if (!"KEEP".equals(image.action()))
            jdbc.update("UPDATE promotions SET image_name=?,image_data=? WHERE id=?", image.name(), image.bytes(), id);
    }
    @GetMapping("/promotions/{id}/image")
    public org.springframework.http.ResponseEntity<byte[]> promotionImage(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        admin(jwt);
        var rows = jdbc.query("SELECT image_data FROM promotions WHERE id=? AND image_data IS NOT NULL",
                (rs, row) -> rs.getBytes(1), id);
        if (rows.isEmpty()) throw missing("Attēls nav atrasts");
        return PromotionImageData.response(rows.get(0));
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
