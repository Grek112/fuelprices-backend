package com.example.fuelprices;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/stations")
public class StationController {

    private final StationRepository stationRepository;

    public StationController(
            StationRepository stationRepository
    ) {
        this.stationRepository = stationRepository;
    }

    @GetMapping
    public List<Station> getAllStations() {
        return stationRepository.findAll();
    }

    @PostMapping
    public Station createStation(
            @RequestBody Station station
    ) {
        return stationRepository.save(station);
    }

    @GetMapping("/{id}")
    public Station getStation(
            @PathVariable Long id
    ) {
        return stationRepository
                .findById(id)
                .orElseThrow();
    }
}