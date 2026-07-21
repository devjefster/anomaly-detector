package com.cint.producer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DataPointGeneratorTest {

    private static final double MEAN = 50.0;
    private static final double STD_DEV = 5.0;
    private static final int TRIALS = 20_000;

    @Test
    void alwaysOutlierWhenProbabilityIsOne() {
        DataPointGenerator generator = new DataPointGenerator(MEAN, STD_DEV, 1.0);
        boolean sawPositive = false;
        boolean sawNegative = false;

        for (int i = 0; i < TRIALS; i++) {
            double value = generator.next();
            double magnitude = Math.abs(value - MEAN) / STD_DEV;
            assertTrue(
                    magnitude >= 8.0 && magnitude <= 12.0,
                    "outlier magnitude " + magnitude + " out of [8,12] sigma band");
            if (value > MEAN) {
                sawPositive = true;
            } else {
                sawNegative = true;
            }
        }

        assertTrue(sawPositive, "expected at least one positive-side outlier across " + TRIALS + " trials");
        assertTrue(sawNegative, "expected at least one negative-side outlier across " + TRIALS + " trials");
    }

    @Test
    void neverOutlierWhenProbabilityIsZero() {
        DataPointGenerator generator = new DataPointGenerator(MEAN, STD_DEV, 0.0);

        double sum = 0.0;
        double sumOfSquares = 0.0;
        for (int i = 0; i < TRIALS; i++) {
            double value = generator.next();
            // A true gaussian sample landing >= 8 sigma out is astronomically unlikely
            // (~1e-15), so this also guards against outliers leaking in when they shouldn't.
            double magnitude = Math.abs(value - MEAN) / STD_DEV;
            assertTrue(magnitude < 8.0, "unexpected outlier-range value with anomalyProbability=0: " + value);
            sum += value;
            sumOfSquares += value * value;
        }

        double sampleMean = sum / TRIALS;
        double sampleVariance = (sumOfSquares / TRIALS) - (sampleMean * sampleMean);
        double sampleStdDev = Math.sqrt(sampleVariance);

        assertEquals(MEAN, sampleMean, 0.5, "sample mean should approximate configured mean");
        assertEquals(STD_DEV, sampleStdDev, 0.5, "sample stddev should approximate configured stddev");
    }

    @Test
    void outlierProportionApproximatesConfiguredProbability() {
        DataPointGenerator generator = new DataPointGenerator(MEAN, STD_DEV, 0.5);

        int outlierCount = 0;
        for (int i = 0; i < TRIALS; i++) {
            double value = generator.next();
            double magnitude = Math.abs(value - MEAN) / STD_DEV;
            if (magnitude >= 8.0) {
                outlierCount++;
            }
        }

        double observedProbability = (double) outlierCount / TRIALS;
        assertEquals(0.5, observedProbability, 0.05, "observed outlier proportion should approximate 0.5");
    }
}
