package com.example.fuelprices;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth/me")
public class SelfProfileController {
    private final JdbcTemplate jdbc;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    public SelfProfileController(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public record Summary(String username, String email, String role, LocalDateTime createdAt,
                          long priceUpdates, long favoriteStations, long favoritePromotions) {}
    public record EditRequest(String username, String email, String currentPassword) {}
    public record PasswordRequest(String currentPassword, String newPassword) {}
    private record Account(String email, String hash, long version, String role) {}
    private long userId(Jwt jwt) {
        if (jwt == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        try { return Long.parseLong(jwt.getSubject()); }
        catch (RuntimeException e) { throw new ResponseStatusException(HttpStatus.UNAUTHORIZED); }
    }
    private Account lockAccount(Jwt jwt, String password) {
        long id = userId(jwt);
        var rows = jdbc.query("SELECT email,password_hash,token_version,role FROM app_users WHERE id=? AND NOT is_deleted FOR UPDATE",
            (rs,n) -> new Account(rs.getString(1),rs.getString(2),rs.getLong(3),rs.getString(4)),id);
        Object version = jwt.getClaim("ver");
        if (rows.isEmpty() || !(version instanceof Number v) || v.longValue()!=rows.get(0).version()
                || !rows.get(0).role().equals(jwt.getClaimAsString("role")))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        if (password == null || password.isEmpty() || password.getBytes(StandardCharsets.UTF_8).length > 72
                || !encoder.matches(password, rows.get(0).hash()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Incorrect current password");
        return rows.get(0);
    }
    @GetMapping("/summary")
    public Summary summary(@AuthenticationPrincipal Jwt jwt) {
        long id = userId(jwt);
        var rows = jdbc.query("""
            SELECT u.username,u.email,u.role,u.created_at,
                (SELECT count(*) FROM price_history p WHERE p.submitted_by_user_id=u.id),
                (SELECT count(*) FROM favorite_stations f WHERE f.user_id=u.id),
                (SELECT count(*) FROM favorite_promotions f WHERE f.user_id=u.id)
            FROM app_users u WHERE u.id=? AND NOT u.is_deleted
            """, (rs,n) -> new Summary(rs.getString(1),rs.getString(2),rs.getString(3),
                rs.getObject(4,LocalDateTime.class),rs.getLong(5),rs.getLong(6),rs.getLong(7)),id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return rows.get(0);
    }
    @PutMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void edit(@AuthenticationPrincipal Jwt jwt, @RequestBody EditRequest request) {
        if (request == null || request.username()==null || request.email()==null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String name=request.username().trim(), email=request.email().trim().toLowerCase(Locale.ROOT);
        if(name.length()<3 || name.length()>100 || email.length()>255 || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        lockAccount(jwt,request.currentPassword());
        try {
            jdbc.update("UPDATE app_users SET username=?,email=?,token_version=token_version+1 WHERE id=?",name,email,userId(jwt));
        } catch(DataIntegrityViolationException e) { throw new ResponseStatusException(HttpStatus.CONFLICT,"Email already registered"); }
    }
    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void password(@AuthenticationPrincipal Jwt jwt, @RequestBody PasswordRequest request) {
        if(request==null || request.newPassword()==null || request.newPassword().length()<12
                || request.newPassword().getBytes(StandardCharsets.UTF_8).length>72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        Account account=lockAccount(jwt,request.currentPassword());
        if(encoder.matches(request.newPassword(),account.hash())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a different password");
        jdbc.update("UPDATE app_users SET password_hash=?,token_version=token_version+1 WHERE id=?",encoder.encode(request.newPassword()),userId(jwt));
    }
}
