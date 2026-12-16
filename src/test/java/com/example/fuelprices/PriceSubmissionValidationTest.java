package com.example.fuelprices;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PriceSubmissionValidationTest {
    @Test void priceLimitsAndScale() {
        for (String value : new String[]{"0.300", "5.000", "1.644"})
            assertTrue(PriceSubmissionValidation.validPrice(new BigDecimal(value)), value);
        for (String value : new String[]{"0.299", "5.001", "1.1234", "1.6000", "-1"})
            assertFalse(PriceSubmissionValidation.validPrice(new BigDecimal(value)), value);
        assertFalse(PriceSubmissionValidation.validPrice(null));
    }
    @Test void gpsLimits() {
        assertTrue(PriceSubmissionValidation.validAccuracy(100.0));
        assertFalse(PriceSubmissionValidation.validAccuracy(100.01));
        assertFalse(PriceSubmissionValidation.validAccuracy(-1.0));
        assertFalse(PriceSubmissionValidation.validAccuracy(Double.NaN));
        assertFalse(PriceSubmissionValidation.validCoordinates(91.0, 24.0));
        assertTrue(PriceSubmissionValidation.validCoordinates(56.94873, 24.18579));
        assertEquals(0.0, PriceSubmissionValidation.distanceMeters(56.0, 24.0, 56.0, 24.0), 0.001);
        assertTrue(PriceSubmissionValidation.distanceMeters(56.0, 24.0, 56.001, 24.0) < 300);
        assertTrue(PriceSubmissionValidation.distanceMeters(56.0, 24.0, 56.003, 24.0) > 300);
    }
}
