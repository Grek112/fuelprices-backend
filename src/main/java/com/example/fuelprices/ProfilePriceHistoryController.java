package com.example.fuelprices;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/profile")
public class ProfilePriceHistoryController {
    private final NamedParameterJdbcTemplate jdbc;
    private final AppUserRepository users;
    public ProfilePriceHistoryController(NamedParameterJdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc; this.users = users;
    }
    @GetMapping("/price-history")
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public HistoryPage getHistory(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "false") boolean mine,
            @RequestParam(defaultValue = "") String fuelCode,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) Long userId) {
        if (jwt == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        Long id = Long.valueOf(jwt.getSubject());
        AppUser viewer = users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (viewer.isDeleted()) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        boolean admin = "ADMIN".equals(viewer.getRole()) && "ADMIN".equals(jwt.getClaimAsString("role"));
        if (!admin && userId != null) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (!admin && !"REPORTER".equals(viewer.getRole())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (page < 0 || page > 10000 || fuelCode.length() > 64 || (userId != null && userId < 1))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (userId != null && !users.existsById(userId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        long target = userId != null ? userId : id;
        var params = new HashMap<String,Object>();
        params.put("allUsers", admin && !mine && userId == null);
        params.put("target", target); params.put("fuel", fuelCode); params.put("offset", page * 20);
        String base = """
            FROM price_history ph JOIN station_fuels sf ON sf.id=ph.station_fuel_id
            JOIN stations s ON s.id=sf.station_id JOIN fuel_types ft ON ft.id=sf.fuel_type_id
            LEFT JOIN app_users u ON u.id=ph.submitted_by_user_id
            WHERE (:allUsers OR ph.submitted_by_user_id=:target)
            AND (:fuel='' OR ft.code=:fuel)
            """;
        Long total = jdbc.queryForObject("SELECT count(*) " + base, params, Long.class);
        Long groups = jdbc.queryForObject("SELECT count(*) FROM (SELECT DISTINCT s.id, CAST(ph.recorded_at AS date) " + base + ") g", params, Long.class);
        // Page complete station/day groups, not individual fuel updates.
        String sql = """
            WITH entries AS (
              SELECT ph.id, s.id station_id, s.name station_name, s.brand, s.address,
                ft.code fuel_code, sf.display_name fuel_name, ph.previous_price, ph.price,
                ph.recorded_at, ph.submitted_by_user_id author_id, u.username, ph.is_demo,
                CAST(ph.recorded_at AS date) AS history_date
            """ + base + """
            ), selected AS (
              SELECT station_id, history_date FROM entries GROUP BY station_id, history_date
              ORDER BY history_date DESC, max(recorded_at) DESC, station_id DESC LIMIT 20 OFFSET :offset
            )
            SELECT e.* FROM entries e JOIN selected g ON e.station_id=g.station_id AND e.history_date=g.history_date
            ORDER BY e.history_date DESC, e.recorded_at DESC, e.id DESC
            """;
        var items = jdbc.query(sql, params, (rs,n) -> {
            Long author = rs.getObject("author_id", Long.class);
            return new HistoryItem(rs.getLong("id"), rs.getLong("station_id"), rs.getString("station_name"),
                rs.getString("brand"), rs.getString("address"), rs.getString("fuel_code"), rs.getString("fuel_name"),
                rs.getBigDecimal("previous_price"), rs.getBigDecimal("price"), rs.getObject("recorded_at", LocalDateTime.class),
                rs.getString("username"), id.equals(author), rs.getBoolean("is_demo"));
        });
        return new HistoryPage(items, total == null ? 0 : total, groups != null && (page+1L)*20 < groups, admin);
    }
    public record HistoryPage(List<HistoryItem> items, long total, boolean hasNext, boolean admin) {}
    public record HistoryItem(Long id, Long stationId, String stationName, String brand, String address,
            String fuelCode, String fuelName, BigDecimal previousPrice, BigDecimal price,
            LocalDateTime recordedAt, String username, boolean mine, boolean demo) {}
}
