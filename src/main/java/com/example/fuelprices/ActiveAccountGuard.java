package com.example.fuelprices;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

// Call inside a mutation transaction: the shared row lock lasts until commit,
// so deletion cannot overtake an already authorized price/catalog write.
final class ActiveAccountGuard {
    private ActiveAccountGuard() {}
    static long requireActive(JdbcTemplate jdbc, Jwt jwt) {
        if (jwt == null || !(jwt.getClaim("ver") instanceof Number version))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        long id;
        try { id = Long.parseLong(jwt.getSubject()); }
        catch (RuntimeException e) { throw new ResponseStatusException(HttpStatus.UNAUTHORIZED); }
        var roles = jdbc.queryForList("SELECT role FROM app_users WHERE id=? AND token_version=? AND NOT is_deleted FOR SHARE",
                String.class, id, version.longValue());
        if (roles.isEmpty() || !roles.get(0).equals(jwt.getClaimAsString("role")))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return id;
    }
    static long requireAdmin(JdbcTemplate jdbc, Jwt jwt) {
        long id = requireActive(jdbc, jwt);
        if (!"ADMIN".equals(jwt.getClaimAsString("role")))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return id;
    }
}
