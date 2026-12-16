package com.example.fuelprices;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class DataInitializer implements CommandLineRunner {

    private final StationRepository stationRepository;

    public DataInitializer(StationRepository stationRepository) {
        this.stationRepository = stationRepository;
    }

    @Override
    public void run(String... args) {
        // Seed only an empty database. Otherwise admin edits to an address must survive restart.
        if (stationRepository.count() > 0) {
            System.out.println("Stations in database: " + stationRepository.count());
            return;
        }

        addStationIfMissing(
                "Circle K Muitas",
                "Circle K",
                "Muitas iela 4, Rīga",
                56.9525845,
                24.1005965
        );

        addStationIfMissing(
                "Neste Skanstes",
                "Neste",
                "Skanstes iela 7, Rīga",
                56.965287,
                24.116638
        );

        addStationIfMissing(
                "Neste Dzirnavu",
                "Neste",
                "Dzirnavu iela 127, Rīga",
                56.9519684,
                24.1227762
        );

        addStationIfMissing(
                "Virši Arkādijs",
                "Virši",
                "Uzvaras bulvāris 16, Rīga",
                56.938398,
                24.089676
        );

        addStationIfMissing(
                "VIADA Brīvības",
                "VIADA",
                "Brīvības gatve 462, Rīga",
                56.9976245,
                24.2702376
        );

        System.out.println(
                "Stations in database: " + stationRepository.count()
        );
    }

    private void addStationIfMissing(
            String name,
            String brand,
            String address,
            double latitude,
            double longitude
    ) {

        boolean exists = stationRepository
                .findAll()
                .stream()
                .anyMatch(
                        station ->
                                address.equalsIgnoreCase(station.getAddress())
                );

        if (exists) {
            return;
        }

        Station station = new Station();

        station.setName(name);
        station.setBrand(brand);
        station.setAddress(address);
        station.setLatitude(latitude);
        station.setLongitude(longitude);

        stationRepository.save(station);

        System.out.println(
                "Added station: " + name
        );
    }
}