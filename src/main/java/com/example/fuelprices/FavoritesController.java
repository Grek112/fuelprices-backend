package com.example.fuelprices;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import org.springframework.transaction.annotation.Transactional;

@RestController
@RequestMapping("/api/favorites")
public class FavoritesController {

    private final JdbcTemplate jdbc;

    public FavoritesController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record FavoritesResponse(List<Long> stationIds, List<Long> promotionIds) {}

    @GetMapping
    public FavoritesResponse getFavorites(@AuthenticationPrincipal Jwt jwt) {
        long userId = currentUserId(jwt);
        List<Long> stationIds = jdbc.queryForList(
                "SELECT station_id FROM favorite_stations WHERE user_id = ? ORDER BY created_at DESC, station_id DESC",
                Long.class, userId
        );
        List<Long> promotionIds = jdbc.queryForList(
                "SELECT promotion_id FROM favorite_promotions WHERE user_id = ? ORDER BY created_at DESC, promotion_id DESC",
                Long.class, userId
        );
        return new FavoritesResponse(stationIds, promotionIds);
    }

    @PutMapping("/stations/{stationId}")
    @Transactional
    public ResponseEntity<Void> addStation(
            @PathVariable Long stationId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        requireExisting("stations", stationId);
        long userId = currentUserId(jwt);
        // Serialize favorite mutations and account deletion for this user.
        if (jdbc.queryForList("SELECT id FROM app_users WHERE id=? AND NOT is_deleted AND token_version=? AND role=? FOR UPDATE", Long.class, userId, ((Number)jwt.getClaim("ver")).longValue(), jwt.getClaimAsString("role")).isEmpty())
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        int changed = jdbc.update(
                "INSERT INTO favorite_stations(user_id, station_id) VALUES (?, ?) ON CONFLICT DO NOTHING",
                userId, stationId
        );
        if (changed > 0) logFavorite(userId, stationId, "STATION", "ADD");
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/stations/{stationId}")
    @Transactional
    public ResponseEntity<Void> removeStation(
            @PathVariable Long stationId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        long userId = currentUserId(jwt);
        // Serialize favorite mutations and account deletion for this user.
        if (jdbc.queryForList("SELECT id FROM app_users WHERE id=? AND NOT is_deleted AND token_version=? AND role=? FOR UPDATE", Long.class, userId, ((Number)jwt.getClaim("ver")).longValue(), jwt.getClaimAsString("role")).isEmpty())
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        int changed = jdbc.update(
                "DELETE FROM favorite_stations WHERE user_id = ? AND station_id = ?",
                userId, stationId
        );
        if (changed > 0) logFavorite(userId, stationId, "STATION", "REMOVE");
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/promotions/{promotionId}")
    @Transactional
    public ResponseEntity<Void> addPromotion(
            @PathVariable Long promotionId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        var promotion = jdbc.queryForList("SELECT active, valid_until FROM promotions WHERE id=? FOR UPDATE", promotionId);
        if (promotion.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Akcija nav atrasta");
        Object until = promotion.get(0).get("valid_until");
        java.time.LocalDate validUntil = until == null ? null : java.time.LocalDate.parse(until.toString());
        if (!Boolean.TRUE.equals(promotion.get(0).get("active")) || (validUntil != null && validUntil.isBefore(java.time.LocalDate.now(java.time.ZoneId.of("Europe/Riga")))))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Akcija vairs nav pieejama");
        long userId = currentUserId(jwt);
        // Serialize favorite mutations and account deletion for this user.
        if (jdbc.queryForList("SELECT id FROM app_users WHERE id=? AND NOT is_deleted AND token_version=? AND role=? FOR UPDATE", Long.class, userId, ((Number)jwt.getClaim("ver")).longValue(), jwt.getClaimAsString("role")).isEmpty())
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        int changed = jdbc.update(
                "INSERT INTO favorite_promotions(user_id, promotion_id) VALUES (?, ?) ON CONFLICT DO NOTHING",
                userId, promotionId
        );
        if (changed > 0) logFavorite(userId, promotionId, "PROMOTION", "ADD");
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/promotions/{promotionId}")
    @Transactional
    public ResponseEntity<Void> removePromotion(
            @PathVariable Long promotionId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        long userId = currentUserId(jwt);
        // Serialize favorite mutations and account deletion for this user.
        if (jdbc.queryForList("SELECT id FROM app_users WHERE id=? AND NOT is_deleted AND token_version=? AND role=? FOR UPDATE", Long.class, userId, ((Number)jwt.getClaim("ver")).longValue(), jwt.getClaimAsString("role")).isEmpty())
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        int changed = jdbc.update(
                "DELETE FROM favorite_promotions WHERE user_id = ? AND promotion_id = ?",
                userId, promotionId
        );
        if (changed > 0) logFavorite(userId, promotionId, "PROMOTION", "REMOVE");
        return ResponseEntity.noContent().build();
    }

    private void logFavorite(long userId, long itemId, String kind, String action) {
        String source = "STATION".equals(kind) ? "SELECT name, address FROM stations WHERE id=?" : "SELECT title, brand FROM promotions WHERE id=?";
        jdbc.update("INSERT INTO favorite_activity(user_id,kind,item_id,action,title,detail) SELECT ?,?,?,?, q.* FROM ("+source+") q",userId,kind,itemId,action,itemId);
    }

    private long currentUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        try {
            return Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid user ID");
        }
    }

    // Only fixed table names from our own code, never values from user input.
    private void requireExisting(String table, Long id) {
        if (id == null || id < 1L) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid ID");
        }
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE id = ?", Integer.class, id
        );
        if (count == null || count == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Item not found");
        }
    }
}
