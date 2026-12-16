package com.example.fuelprices;

import jakarta.persistence.*;

import java.time.LocalDate;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.List;

@Entity
@Table(name = "promotions")
public class Promotion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String brand;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "promotion_stations",
        joinColumns = @JoinColumn(name = "promotion_id"),
        inverseJoinColumns = @JoinColumn(name = "station_id"))
    private Set<Station> scopedStations = new LinkedHashSet<>();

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

    public List<Long> getStationIds() { return scopedStations.stream().map(Station::getId).sorted().toList(); }
    private Station singleStation() { return scopedStations.size() == 1 ? scopedStations.iterator().next() : null; }
    public Long getStationId() { var station = singleStation(); return station == null ? null : station.getId(); }
    public String getStationName() { var station = singleStation(); return station == null ? null : station.getName(); }
    public String getStationAddress() { var station = singleStation(); return station == null ? null : station.getAddress(); }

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