package com.example.fuelprices;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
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
@RequestMapping("/api/admin/users")
public class AdminUsersController {
    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    public AdminUsersController(JdbcTemplate jdbc, AppUserRepository users) { this.jdbc=jdbc; this.users=users; }
    private void admin(Jwt jwt) {
        if (jwt == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var viewer=users.findById(Long.valueOf(jwt.getSubject())).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!"ADMIN".equals(viewer.getRole()) || !"ADMIN".equals(jwt.getClaimAsString("role")))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
    private AppUser target(long id) { return users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)); }
    private void editable(long id) {
        var roles=jdbc.queryForList("SELECT role FROM app_users WHERE id=? FOR UPDATE", String.class,id);
        if(roles.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if(!"REPORTER".equals(roles.get(0))) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Protected account");
    }
    private int offset(int page) { if(page<0 || page>10000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST); return page*20; }
    public record UserItem(long id,String username,String email,String role,LocalDateTime createdAt) {}
    public record UserPage(List<UserItem> items,boolean hasNext) {}
    public record UserEdit(String username,String email,String password) {}
    public record FavoriteItem(long id,String kind,String title,String detail,LocalDateTime recordedAt,String action) {}
    public record FavoritePage(List<FavoriteItem> items,boolean hasNext) {}
    @GetMapping
    public UserPage list(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="") String search,@RequestParam(defaultValue="0") int page) {
        admin(jwt); if(search.length()>255) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String term="%"+search.toLowerCase(Locale.ROOT).trim()+"%";
        var rows=jdbc.query("SELECT id,username,email,role,created_at FROM app_users WHERE lower(username) LIKE ? OR lower(email) LIKE ? ORDER BY id DESC LIMIT 21 OFFSET ?",
            (rs,n)->new UserItem(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getObject(5,LocalDateTime.class)),term,term,offset(page));
        return new UserPage(rows.stream().limit(20).toList(),rows.size()>20);
    }
    private String name(UserEdit r) {
        if(r==null || r.username()==null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String n=r.username().trim(); if(n.length()<3 || n.length()>100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid username"); return n;
    }
    private String email(UserEdit r) {
        if(r.email()==null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String e=r.email().trim().toLowerCase(Locale.ROOT);
        if(e.length()>255 || !e.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid email"); return e;
    }
    private String hash(String password) {
        if(password==null || password.length()<12 || password.getBytes(StandardCharsets.UTF_8).length>72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid password length");
        return encoder.encode(password);
    }
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public void create(@AuthenticationPrincipal Jwt jwt,@RequestBody UserEdit r) {
        admin(jwt); String n=name(r), e=email(r), h=hash(r.password());
        if(users.existsByEmailIgnoreCase(e)) throw new ResponseStatusException(HttpStatus.CONFLICT,"Email already registered");
        try { var u=new AppUser(); u.setUsername(n);u.setEmail(e);u.setPasswordHash(h);users.saveAndFlush(u); }
        catch(DataIntegrityViolationException ex) { throw new ResponseStatusException(HttpStatus.CONFLICT,"Unable to create account"); }
    }
    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void update(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@RequestBody UserEdit r) {
        admin(jwt); editable(id); String n=name(r), e=email(r);
        var existing=users.findByEmailIgnoreCase(e); if(existing.isPresent() && !existing.get().getId().equals(id)) throw new ResponseStatusException(HttpStatus.CONFLICT,"Email already registered");
        try {
            if(r.password()!=null && !r.password().isEmpty()) jdbc.update("UPDATE app_users SET username=?,email=?,password_hash=?,token_version=token_version+1 WHERE id=?",n,e,hash(r.password()),id);
            else jdbc.update("UPDATE app_users SET username=?,email=?,token_version=token_version+1 WHERE id=?",n,e,id);
        } catch(DataIntegrityViolationException ex) { throw new ResponseStatusException(HttpStatus.CONFLICT,"Unable to update account"); }
    }
    public record RoleChange(String role, String expectedRole, boolean confirmed) {}
    @PutMapping("/{id}/role")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void changeRole(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@RequestBody RoleChange r) {
        admin(jwt);
        if (r == null || !r.confirmed() || !("ADMIN".equals(r.role()) || "REPORTER".equals(r.role()))
                || !("ADMIN".equals(r.expectedRole()) || "REPORTER".equals(r.expectedRole())))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid role or confirmation");
        long viewerId = Long.parseLong(jwt.getSubject());
        if (viewerId == id) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Cannot change own role");
        // Serialize role changes and recheck the caller after acquiring the lock.
        jdbc.execute("LOCK TABLE app_users IN SHARE ROW EXCLUSIVE MODE");
        var caller = jdbc.queryForList("SELECT role FROM app_users WHERE id=? AND token_version=?",String.class,viewerId,((Number)jwt.getClaim("ver")).longValue());
        if (caller.isEmpty() || !"ADMIN".equals(caller.get(0))) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var roles = jdbc.queryForList("SELECT role FROM app_users WHERE id=? FOR UPDATE",String.class,id);
        if (roles.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        String previous = roles.get(0);
        if (!previous.equals(r.expectedRole())) throw new ResponseStatusException(HttpStatus.CONFLICT,"Role has changed");
        if (previous.equals(r.role())) return;
        if ("ADMIN".equals(previous) && jdbc.queryForObject("SELECT count(*) FROM app_users WHERE role='ADMIN'",Long.class) <= 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Last administrator");
        jdbc.update("UPDATE app_users SET role=?,token_version=token_version+1 WHERE id=?",r.role(),id);
    }
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@AuthenticationPrincipal Jwt jwt,@PathVariable long id) {
        admin(jwt); editable(id);
        jdbc.update("DELETE FROM favorite_stations WHERE user_id=?",id);
        jdbc.update("DELETE FROM favorite_promotions WHERE user_id=?",id);
        jdbc.update("DELETE FROM favorite_activity WHERE user_id=?",id);
        jdbc.update("UPDATE price_history SET submitted_by_user_id=NULL WHERE submitted_by_user_id=?",id);
        jdbc.update("DELETE FROM app_users WHERE id=?",id);
    }
    @GetMapping("/{id}/favorites")
    public FavoritePage favorites(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@RequestParam(defaultValue="0") int page) {
        admin(jwt); target(id);
        String sql="""
            SELECT * FROM (
              SELECT s.id,'STATION' kind,s.name title,s.address detail,f.created_at recorded_at,'CURRENT' action
                FROM favorite_stations f JOIN stations s ON s.id=f.station_id WHERE f.user_id=?
              UNION ALL
              SELECT p.id,'PROMOTION',p.title,p.brand,f.created_at,'CURRENT'
                FROM favorite_promotions f JOIN promotions p ON p.id=f.promotion_id WHERE f.user_id=?
            ) q ORDER BY recorded_at DESC, kind, id DESC LIMIT 21 OFFSET ?
            """;
        var rows=jdbc.query(sql,(rs,n)->new FavoriteItem(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getTimestamp(5).toLocalDateTime(),rs.getString(6)),id,id,offset(page));
        return new FavoritePage(rows.stream().limit(20).toList(),rows.size()>20);
    }
    @GetMapping("/{id}/favorite-activity")
    public FavoritePage activity(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@RequestParam(defaultValue="0") int page) {
        admin(jwt); target(id);
        var rows=jdbc.query("SELECT id,kind,title,detail,recorded_at,action FROM favorite_activity WHERE user_id=? ORDER BY recorded_at DESC,id DESC LIMIT 21 OFFSET ?",
            (rs,n)->new FavoriteItem(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getObject(5,LocalDateTime.class),rs.getString(6)),id,offset(page));
        return new FavoritePage(rows.stream().limit(20).toList(),rows.size()>20);
    }
}
