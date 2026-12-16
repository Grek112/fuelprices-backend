package com.example.fuelprices;

import org.springframework.data.jpa.repository.JpaRepository;

public interface FuelTypeRepository
        extends JpaRepository<FuelType, Long> {
}