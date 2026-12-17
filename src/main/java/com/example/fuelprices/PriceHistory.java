package com.example.fuelprices;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "price_history")
public class PriceHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "station_fuel_id", nullable = false)
    private StationFuel stationFuel;

    @Column(nullable = false, precision = 6, scale = 3)
    private BigDecimal price;

    @Column(name = "recorded_at", nullable = false)
    private LocalDateTime recordedAt;

    @Column(name = "submitted_by_user_id", nullable = false)
    private Long submittedByUserId;

    @Column(name = "previous_price", precision = 6, scale = 3)
    private BigDecimal previousPrice;

    public BigDecimal getPreviousPrice() { return previousPrice; }

    public void setPreviousPrice(BigDecimal previousPrice) { this.previousPrice = previousPrice; }

    public PriceHistory() {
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

    public LocalDateTime getRecordedAt() {
        return recordedAt;
    }

    public void setRecordedAt(LocalDateTime recordedAt) {
        this.recordedAt = recordedAt;
    }

    public Long getSubmittedByUserId() {
        return submittedByUserId;
    }

    public void setSubmittedByUserId(Long submittedByUserId) {
        this.submittedByUserId = submittedByUserId;
    }
}