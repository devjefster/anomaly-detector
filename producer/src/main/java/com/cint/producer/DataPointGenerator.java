package com.cint.producer;

import java.util.Random;

final class DataPointGenerator {

    private final Random random = new Random();
    private final double mean;
    private final double stdDev;
    private final double anomalyProbability;

    DataPointGenerator(double mean, double stdDev, double anomalyProbability) {
        this.mean = mean;
        this.stdDev = stdDev;
        this.anomalyProbability = anomalyProbability;
    }

    double next() {
        if (random.nextDouble() < anomalyProbability) {
            return nextOutlier();
        }
        return random.nextGaussian() * stdDev + mean;
    }

    private double nextOutlier() {
        // Push the value 8-12 standard deviations away so it's a clear anomaly
        // once the consumer's rolling window is warm (threshold is typically Z > 3).
        double magnitude = 8.0 + random.nextDouble() * 4.0;
        double sign = random.nextBoolean() ? 1.0 : -1.0;
        return mean + sign * magnitude * stdDev;
    }
}
