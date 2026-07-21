package com.cint.producer;

import java.io.IOException;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.TimeoutException;

public final class ProducerApp {

    public static void main(String[] args) throws InterruptedException {
        String host = env("RABBITMQ_HOST", "rabbitmq");
        int port = Integer.parseInt(env("RABBITMQ_PORT", "5672"));
        String queueName = env("QUEUE_NAME", "data-points");
        double mean = Double.parseDouble(env("MEAN", "50.0"));
        double stdDev = Double.parseDouble(env("STD_DEV", "5.0"));
        long publishIntervalMs = Long.parseLong(env("PUBLISH_INTERVAL_MS", "500"));
        double anomalyProbability = Double.parseDouble(env("ANOMALY_PROBABILITY", "0.05"));

        DataPointGenerator generator = new DataPointGenerator(mean, stdDev, anomalyProbability);
        RabbitPublisher publisher = connectWithRetry(host, port, queueName);

        System.out.printf(
                Locale.US,
                "Producer started. queue=%s mean=%.2f stdDev=%.2f interval=%dms anomalyProbability=%.2f%n",
                queueName, mean, stdDev, publishIntervalMs, anomalyProbability);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                publisher.close();
            } catch (IOException | TimeoutException e) {
                // best-effort cleanup on shutdown
            }
        }));

        while (true) {
            double value = generator.next();
            try {
                publisher.publish(value);
                System.out.printf(Locale.US, "[%s] Published: %.2f%n", Instant.now(), value);
            } catch (IOException e) {
                System.err.printf(Locale.US, "[%s] Failed to publish: %s%n", Instant.now(), e.getMessage());
            }
            Thread.sleep(publishIntervalMs);
        }
    }

    private static RabbitPublisher connectWithRetry(String host, int port, String queueName) throws InterruptedException {
        long backoffMs = 1000;
        while (true) {
            try {
                return RabbitPublisher.connect(host, port, queueName);
            } catch (IOException | TimeoutException e) {
                System.err.printf(
                        "[%s] RabbitMQ not ready (%s), retrying in %dms%n", Instant.now(), e.getMessage(), backoffMs);
                Thread.sleep(backoffMs);
                backoffMs = Math.min(backoffMs * 2, 10_000);
            }
        }
    }

    private static String env(String key, String defaultValue) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
