package com.cint.consumer;

import java.time.Instant;
import java.util.Locale;

final class AnomalyDetector {

    private final RollingWindow window;
    private final double threshold;

    AnomalyDetector(int windowSize, double threshold) {
        this.window = new RollingWindow(windowSize);
        this.threshold = threshold;
    }

    void process(double value) {
        double zScore = 0.0;
        boolean anomaly = false;

        // Score x_t against the window as it stood *before* x_t arrives, so an
        // outlier can't inflate its own baseline and mask itself.
        if (window.size() >= 2) {
            double mean = window.mean();
            double stdDev = window.sampleStdDev();
            if (stdDev > 0) {
                zScore = Math.abs(value - mean) / stdDev;
            } else if (value != mean) {
                zScore = Double.POSITIVE_INFINITY;
            }
            anomaly = zScore > threshold;
        }

        window.add(value);
        log(value, zScore, anomaly);
    }

    private void log(double value, double zScore, boolean anomaly) {
        String timestamp = Instant.now().toString();
        if (anomaly) {
            System.out.printf(
                    Locale.US,
                    "[%s] Data point: %.2f | Status: ANOMALY DETECTED! | Z-score: %.2f | ALERT: Significant deviation detected.%n",
                    timestamp, value, zScore);
        } else {
            System.out.printf(
                    Locale.US, "[%s] Data point: %.2f | Status: OK | Z-score: %.2f%n", timestamp, value, zScore);
        }
    }
}
