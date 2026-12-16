package com.example.fuelprices;

import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class FuelController {

    private final FuelTypeRepository fuelTypeRepository;
    private final StationFuelRepository stationFuelRepository;
    private final StationRepository stationRepository;

    public FuelController(
            FuelTypeRepository fuelTypeRepository,
            StationFuelRepository stationFuelRepository,
            StationRepository stationRepository
    ) {
        this.fuelTypeRepository = fuelTypeRepository;
        this.stationFuelRepository = stationFuelRepository;
        this.stationRepository = stationRepository;
    }

    @GetMapping("/fuel-types")
    public List<FuelType> getFuelTypes() {
        return fuelTypeRepository.findAll();
    }

    @PostMapping("/fuel-types")
    public FuelType createFuelType(
            @RequestBody FuelType fuelType
    ) {
        return fuelTypeRepository.save(fuelType);
    }

    @GetMapping("/stations/{stationId}/fuels")
    public List<StationFuel> getStationFuels(
            @PathVariable Long stationId
    ) {
        return stationFuelRepository.findByStation_Id(stationId);
    }

    @PostMapping("/stations/{stationId}/fuels/{fuelTypeId}")
    public StationFuel addFuelToStation(
            @PathVariable Long stationId,
            @PathVariable Long fuelTypeId,
            @RequestBody Map<String, String> body
    ) {

        Station station = stationRepository
                .findById(stationId)
                .orElseThrow();

        FuelType fuelType = fuelTypeRepository
                .findById(fuelTypeId)
                .orElseThrow();

        String displayName =
                body.getOrDefault(
                        "displayName",
                        fuelType.getName()
                );

        StationFuel stationFuel =
                new StationFuel(
                        station,
                        fuelType,
                        displayName
                );

        return stationFuelRepository.save(stationFuel);
    }
}