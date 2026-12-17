package com.example.fuelprices;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class AccountDeletionController {
    static final String LOCK_SQL = "SELECT pg_advisory_xact_lock(173021, 1)";
    static final String ACTIVE_SQL = "SELECT role,password_hash,token_version FROM app_users WHERE id=? AND NOT is_deleted FOR UPDATE";
    static final String COUNT_ADMINS_SQL = "SELECT count(*) FROM app_users WHERE role='ADMIN' AND NOT is_deleted";
    static final String DELETE_SQL = "UPDATE app_users SET is_deleted=true,deleted_at=LOCALTIMESTAMP,token_version=token_version+1,password_hash='!deleted!' WHERE id=? AND NOT is_deleted";
    private final JdbcTemplate jdbc;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public AccountDeletionController(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public record SelfDelete(String currentPassword, boolean confirmed) {}
    public record AdminDelete(boolean confirmed) {}
    private record Account(String role, String hash, long version) {}
    private record Actor(long id, Account account) {}

    private Account active(long id, HttpStatus missing) {
        var rows = jdbc.queryForList(ACTIVE_SQL, id);
        if (rows.isEmpty()) throw new ResponseStatusException(missing, "ERR_USER_NOT_FOUND");
        Map<String,Object> row = rows.get(0);
        return new Account((String)row.get("role"), (String)row.get("password_hash"),
                ((Number)row.get("token_version")).longValue());
    }

    private Actor lockActor(Jwt jwt) {
        if (jwt == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        long id;
        try { id = Long.parseLong(jwt.getSubject()); }
        catch (RuntimeException e) { throw new ResponseStatusException(HttpStatus.UNAUTHORIZED); }
        // Same transaction-scoped lock as AdminUsersController.changeRole: concurrent deletions/demotions
        // cannot each observe the other administrator and leave the system without one.
        jdbc.execute(LOCK_SQL);
        Account account = active(id, HttpStatus.UNAUTHORIZED);
        Object version = jwt.getClaim("ver");
        if (!(version instanceof Number v) || v.longValue() != account.version()
                || !account.role().equals(jwt.getClaimAsString("role")))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return new Actor(id, account);
    }

    private void deactivate(long id, Account target) {
        if ("ADMIN".equals(target.role())) {
            Long count = jdbc.queryForObject(COUNT_ADMINS_SQL, Long.class);
            if (count == null || count <= 1)
                throw new ResponseStatusException(HttpStatus.CONFLICT, "ERR_LAST_ADMIN");
        }
        // Keep the user ID, name, email and all history/favorites. Never reassign authors.
        // The old credential is destroyed and token version is advanced.
        if (jdbc.update(DELETE_SQL, id) != 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "ERR_USER_ALREADY_DELETED");
    }

    @PostMapping("/api/auth/me/delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteSelf(@AuthenticationPrincipal Jwt jwt, @RequestBody SelfDelete request) {
        if (request == null || !request.confirmed() || request.currentPassword() == null
                || request.currentPassword().isEmpty()
                || request.currentPassword().getBytes(StandardCharsets.UTF_8).length > 72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ERR_REQUIRED");
        Actor actor = lockActor(jwt);
        if (!encoder.matches(request.currentPassword(), actor.account().hash()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "ERR_INVALID_CREDENTIALS");
        deactivate(actor.id(), actor.account());
    }

    @PostMapping("/api/admin/users/{id}/delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteOther(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                            @RequestBody AdminDelete request) {
        if (request == null || !request.confirmed() || id <= 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ERR_REQUIRED");
        Actor actor = lockActor(jwt);
        if (!"ADMIN".equals(actor.account().role()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "ERR_ACCESS_DENIED");
        if (id == actor.id())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Use self-deletion with current password");
        deactivate(id, active(id, HttpStatus.NOT_FOUND));
    }
}
