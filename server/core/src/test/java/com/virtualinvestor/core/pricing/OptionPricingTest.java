package com.virtualinvestor.core.pricing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.virtualinvestor.core.instrument.SeriesSymbols;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

class OptionPricingTest {

    private static final double TOLERANCE = 1e-9;

    @Test
    void sameInputsGiveSamePremium() {
        assertEquals(
                OptionPricing.call(640.0, 640.0, 0.002, 0.45),
                OptionPricing.call(640.0, 640.0, 0.002, 0.45),
                TOLERANCE);
    }

    @Test
    void putCallParityWithZeroRate() {
        double spot = 640.0;
        double strike = 620.0;
        double call = OptionPricing.call(spot, strike, 0.002, 0.45);
        double put = OptionPricing.put(spot, strike, 0.002, 0.45);
        assertEquals(spot - strike, call - put, 1e-6);
    }

    @Test
    void atExpiryPremiumIsIntrinsic() {
        assertEquals(20.0, OptionPricing.call(640.0, 620.0, 0.0, 0.45), TOLERANCE);
        assertEquals(0.0, OptionPricing.call(600.0, 620.0, 0.0, 0.45), TOLERANCE);
        assertEquals(20.0, OptionPricing.put(600.0, 620.0, 0.0, 0.45), TOLERANCE);
    }

    @Test
    void premiumIsSane() {
        double call = OptionPricing.call(640.0, 640.0, 0.002, 0.45);
        assertTrue(call > 0.0 && call < 640.0, () -> "atm call premium out of range: " + call);
        assertTrue(OptionPricing.call(640.0, 700.0, 0.002, 0.45) < call);
        assertTrue(OptionPricing.put(640.0, 580.0, 0.002, 0.45) < OptionPricing.put(640.0, 640.0, 0.002, 0.45));
    }

    @Test
    void nearExpiryPremiumIsLowerOrEqual() {
        // Same spot/strike/vol: a nearer expiry (E1 tenor) carries less time
        // value than a farther one (bell tenor), for both calls and puts.
        double near = 0.002 / 3.0;
        double far = 0.002;
        assertTrue(OptionPricing.call(640.0, 640.0, near, 0.45)
                <= OptionPricing.call(640.0, 640.0, far, 0.45));
        assertTrue(OptionPricing.put(640.0, 640.0, near, 0.45)
                <= OptionPricing.put(640.0, 640.0, far, 0.45));
        assertTrue(OptionPricing.call(640.0, 660.0, near, 0.45)
                <= OptionPricing.call(640.0, 660.0, far, 0.45));
    }

    @Test
    void invalidInputsRejected() {
        assertThrows(IllegalArgumentException.class, () -> OptionPricing.call(-1.0, 640.0, 0.002, 0.45));
        assertThrows(IllegalArgumentException.class, () -> OptionPricing.put(640.0, 0.0, 0.002, 0.45));
        assertThrows(IllegalArgumentException.class, () -> OptionPricing.call(640.0, 640.0, -0.1, 0.45));
        assertThrows(IllegalArgumentException.class, () -> OptionPricing.call(640.0, 640.0, 0.002, -0.5));
    }

    @Test
    void optionMarkFallsBackToFormula() {
        assertEquals(12.5, SeriesMarks.optionMark(OptionalDouble.of(12.5), 11.0), TOLERANCE);
        assertEquals(11.0, SeriesMarks.optionMark(OptionalDouble.empty(), 11.0), TOLERANCE);
    }

    @Test
    void seriesReferenceSkipsUnusableSpots() {
        var future = SeriesSymbols.parse("NVDO-F").orElseThrow();
        var call = SeriesSymbols.parse("NVDO-C640").orElseThrow();

        assertEquals(640.0, SeriesMarks.seriesReference(future, 640.0, 0.002, 0.45).orElseThrow(), TOLERANCE);
        assertTrue(SeriesMarks.seriesReference(future, 0.0, 0.002, 0.45).isEmpty());
        assertTrue(SeriesMarks.seriesReference(future, -5.0, 0.002, 0.45).isEmpty());
        assertTrue(SeriesMarks.seriesReference(call, Double.NaN, 0.002, 0.45).isEmpty());
        assertTrue(SeriesMarks.seriesReference(call, 640.0, -0.1, 0.45).isEmpty());

        double premium = SeriesMarks.seriesReference(call, 640.0, 0.002, 0.45).orElseThrow();
        assertTrue(premium > 0.0);
    }
}
