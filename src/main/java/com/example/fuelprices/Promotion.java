package com.example.fuelprices;

import jakarta.persistence.*;

import java.time.LocalDate;

@Entity
@Table(name = "promotions")
public class Promotion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String brand;

    @Column(nullable = false)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false)
    private String category;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    @Column(name = "image_name")
    private String imageName;

    @Column(nullable = false)
    private Boolean active = true;

    public Promotion() {
    }

    public Long getId() {
        return id;
    }

    public String getBrand() {
        return brand;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getCategory() {
        return category;
    }

    public LocalDate getValidUntil() {
        return validUntil;
    }

    public String getImageName() {
        return imageName;
    }

    public Boolean getActive() {
        return active;
    }
}