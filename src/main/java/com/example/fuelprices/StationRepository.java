package com.example.fuelprices;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StationRepository
        extends JpaRepository<Station, Long> {
}