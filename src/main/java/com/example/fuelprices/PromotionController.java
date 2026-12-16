package com.example.fuelprices;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/promotions")
public class PromotionController {

    private final PromotionRepository promotionRepository;

    public PromotionController(
            PromotionRepository promotionRepository
    ) {
        this.promotionRepository = promotionRepository;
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