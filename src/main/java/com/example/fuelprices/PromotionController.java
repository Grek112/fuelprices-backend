package com.example.fuelprices;

import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/promotions")
public class PromotionController {

    private final PromotionRepository promotionRepository;
    private final JdbcTemplate jdbc;

    public PromotionController(
            PromotionRepository promotionRepository, JdbcTemplate jdbc
    ) {
        this.promotionRepository = promotionRepository;
        this.jdbc = jdbc;
    }

    @GetMapping("/{id}/image")
    public ResponseEntity<byte[]> getImage(@PathVariable Long id) {
        var rows = jdbc.query("SELECT image_data FROM promotions WHERE id=? AND active=true " +
                        "AND (valid_until IS NULL OR valid_until >= ?) AND image_data IS NOT NULL",
                (rs, row) -> rs.getBytes(1), id, LocalDate.now(ZoneId.of("Europe/Riga")));
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return PromotionImageData.response(rows.get(0));
    }

    @GetMapping
    public List<Promotion> getPromotions() {
        return promotionRepository
                .findByActiveTrueOrderByIdDesc()
                .stream()
                .filter(p -> p.getValidUntil() == null || !p.getValidUntil().isBefore(java.time.LocalDate.now(java.time.ZoneId.of("Europe/Riga"))))
                .toList();
    }
}