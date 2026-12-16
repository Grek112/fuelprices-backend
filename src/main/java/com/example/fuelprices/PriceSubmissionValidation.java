package com.example.fuelprices;

import java.math.BigDecimal;

final class PriceSubmissionValidation {
    private PriceSubmissionValidation() {}
    static boolean validPrice(BigDecimal price) {
        return price != null && price.scale() <= 3
                && price.compareTo(new BigDecimal("0.300")) >= 0
                && price.compareTo(new BigDecimal("5.000")) <= 0;
    }
    static boolean validCoordinates(Double lat, Double lon) {
        return lat != null && lon != null && Double.isFinite(lat) && Double.isFinite(lon)
                && lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180;
    }
    static boolean validAccuracy(Double accuracy) {
        return accuracy != null && Double.isFinite(accuracy) && accuracy >= 0 && accuracy <= 100;
    }
    static double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1), dLon = Math.toRadians(lon2 - lon1);
        double a = Math.pow(Math.sin(dLat / 2), 2) + Math.cos(Math.toRadians(lat1))
                * Math.cos(Math.toRadians(lat2)) * Math.pow(Math.sin(dLon / 2), 2);
        a = Math.max(0, Math.min(1, a));
        return 6371000.0 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
