package com.example.fuelprices;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "current_prices",
        uniqueConstraints = {
                @UniqueConstraint(columnNames = "station_fuel_id")
        }
)
public class CurrentPrice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "station_fuel_id", nullable = false)
    private StationFuel stationFuel;

    @Column(nullable = false, precision = 6, scale = 3)
    private BigDecimal price;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    public CurrentPrice() {
    }

    @Column(name = "is_demo", nullable = false)
    private boolean demo = false;

    public boolean isDemo() { return demo; }
    public void setDemo(boolean demo) { this.demo = demo; }

    public Long getId() {
        return id;
    }

    public StationFuel getStationFuel() {
        return stationFuel;
    }

    public void setStationFuel(StationFuel stationFuel) {
        this.stationFuel = stationFuel;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}