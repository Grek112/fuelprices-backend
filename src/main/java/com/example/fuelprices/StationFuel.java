package com.example.fuelprices;

import jakarta.persistence.*;

@Entity
@Table(name = "station_fuels")
public class StationFuel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "station_id")
    private Station station;

    @ManyToOne(optional = false)
    @JoinColumn(name = "fuel_type_id")
    private FuelType fuelType;

    @Column(nullable = false)
    private String displayName;

    @Column(nullable = false)
    private boolean active = true;

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public StationFuel() {
    }

    public StationFuel(
            Station station,
            FuelType fuelType,
            String displayName
    ) {
        this.station = station;
        this.fuelType = fuelType;
        this.displayName = displayName;
    }

    public Long getId() {
        return id;
    }

    public Station getStation() {
        return station;
    }

    public void setStation(Station station) {
        this.station = station;
    }

    public FuelType getFuelType() {
        return fuelType;
    }

    public void setFuelType(FuelType fuelType) {
        this.fuelType = fuelType;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }
}