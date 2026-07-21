package com.cint.producer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.GetResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Exercises RabbitPublisher against a real broker, since it creates its own Connection/Channel
 * internally and can't be unit-tested with a mocked Channel without changing its constructor's
 * visibility.
 */
@Testcontainers
class ProducerIT {

    @Container
    static GenericContainer<?> rabbitmq = new GenericContainer<>(DockerImageName.parse("rabbitmq:3.13-management"))
            .withExposedPorts(5672)
            // The container's TCP port opens before the broker is ready to negotiate AMQP; the
            // default port-only wait strategy races that startup gap, so wait for the broker's
            // own readiness log line instead.
            .waitingFor(Wait.forLogMessage(".*Server startup complete.*\\n", 1));

    private Connection verificationConnection;
    private Channel verificationChannel;

    @BeforeEach
    void openVerificationChannel() throws IOException, TimeoutException {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(rabbitmq.getHost());
        factory.setPort(rabbitmq.getMappedPort(5672));
        verificationConnection = factory.newConnection();
        verificationChannel = verificationConnection.createChannel();
    }

    @AfterEach
    void closeVerificationChannel() throws IOException, TimeoutException {
        verificationChannel.close();
        verificationConnection.close();
    }

    @Test
    void publishedMessagesRoundTripInOrderAsPlainTextDecimals() throws IOException, TimeoutException {
        String queueName = "producer-it-" + UUID.randomUUID();
        double[] values = {63.482193, -12.5, 0.0};

        try (RabbitPublisher publisher =
                RabbitPublisher.connect(rabbitmq.getHost(), rabbitmq.getMappedPort(5672), queueName)) {
            for (double value : values) {
                publisher.publish(value);
            }
        }

        for (double expected : values) {
            GetResponse response = verificationChannel.basicGet(queueName, true);
            assertNotNull(response, "expected a message on the queue for value " + expected);
            String body = new String(response.getBody(), StandardCharsets.UTF_8);
            assertEquals(Double.toString(expected), body);
        }

        assertNull(
                verificationChannel.basicGet(queueName, true),
                "queue should be empty after draining all published messages");
    }
}
