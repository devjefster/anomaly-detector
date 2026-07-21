package com.cint.consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class RollingWindowTest {

    @Test
    void constructorRejectsCapacityBelowTwo() {
        assertThrows(IllegalArgumentException.class, () -> new RollingWindow(0));
        assertThrows(IllegalArgumentException.class, () -> new RollingWindow(1));
        assertThrows(IllegalArgumentException.class, () -> new RollingWindow(-5));
    }

    @Test
    void meanAndSampleStdDevMatchHandComputedReference() {
        RollingWindow window = new RollingWindow(10);
        for (double value : new double[] {2, 4, 4, 4, 5, 5, 7, 9}) {
            window.add(value);
        }

        // sum = 40, n = 8 -> mean = 5.0
        // sum of squared deviations = 9 + 1 + 1 + 1 + 0 + 0 + 4 + 16 = 32
        // sample variance (n-1) = 32 / 7 -> stddev = sqrt(32/7)
        assertEquals(8, window.size());
        assertEquals(5.0, window.mean(), 1e-9);
        assertEquals(Math.sqrt(32.0 / 7.0), window.sampleStdDev(), 1e-9);
    }

    @Test
    void evictsOldestValueBeyondCapacity() {
        RollingWindow window = new RollingWindow(3);
        window.add(2);
        window.add(4);
        window.add(6);
        window.add(8); // evicts the 2

        // remaining window is {4, 6, 8}: mean = 6, sample variance = (4+0+4)/2 = 4 -> stddev = 2
        assertEquals(3, window.size());
        assertEquals(6.0, window.mean(), 1e-9);
        assertEquals(2.0, window.sampleStdDev(), 1e-9);
    }

    @Test
    void zeroVarianceWindowHasExactlyZeroStdDev() {
        RollingWindow window = new RollingWindow(5);
        for (int i = 0; i < 5; i++) {
            window.add(3.0);
        }

        assertEquals(0.0, window.sampleStdDev());
    }
}
