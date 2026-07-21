package com.cint.consumer;

import java.io.IOException;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeoutException;

public final class ConsumerApp {

    public static void main(String[] args) throws InterruptedException {
        String host = env("RABBITMQ_HOST", "rabbitmq");
        int port = Integer.parseInt(env("RABBITMQ_PORT", "5672"));
        String queueName = env("QUEUE_NAME", "data-points");
        int windowSize = Integer.parseInt(env("WINDOW_SIZE", "50"));
        double threshold = Double.parseDouble(env("Z_THRESHOLD", "3.0"));

        AnomalyDetector detector = new AnomalyDetector(windowSize, threshold);

        System.out.printf(
                Locale.US,
                "Consumer started. queue=%s windowSize=%d threshold=%.2f%n",
                queueName, windowSize, threshold);

        connectWithRetry(host, port, queueName, detector);

        // basicConsume delivers asynchronously on RabbitMQ's client thread pool;
        // park the main thread forever so the JVM stays alive.
        new CountDownLatch(1).await();
    }

    private static void connectWithRetry(String host, int port, String queueName, AnomalyDetector detector)
            throws InterruptedException {
        long backoffMs = 1000;
        while (true) {
            try {
                RabbitConsumer.consume(host, port, queueName, detector);
                return;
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
