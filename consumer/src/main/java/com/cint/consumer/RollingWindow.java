package com.cint.consumer;

import java.util.ArrayDeque;
import java.util.Deque;

final class RollingWindow {

    private final int capacity;
    private final Deque<Double> values = new ArrayDeque<>();
    private double sum = 0.0;
    private double sumOfSquares = 0.0;

    RollingWindow(int capacity) {
        if (capacity < 2) {
            throw new IllegalArgumentException("capacity must be at least 2");
        }
        this.capacity = capacity;
    }

    int size() {
        return values.size();
    }

    double mean() {
        return sum / values.size();
    }

    double sampleStdDev() {
        double m = mean();
        double variance = (sumOfSquares - values.size() * m * m) / (values.size() - 1);
        return Math.sqrt(Math.max(variance, 0.0));
    }

    void add(double value) {
        values.addLast(value);
        sum += value;
        sumOfSquares += value * value;
        if (values.size() > capacity) {
            double removed = values.removeFirst();
            sum -= removed;
            sumOfSquares -= removed * removed;
        }
    }
}
