package com.cint.consumer;

import static org.junit.jupiter.api.Assertions.fail;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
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
 * Exercises RabbitConsumer against a real broker, since its message-handling logic is embedded
 * in a static method that creates its own Connection/Channel and can't be unit-tested with mocks
 * without extracting that logic out of the production code. Each test uses a unique queue name
 * since the container (and RabbitConsumer's connections against it) are never torn down between
 * test methods.
 */
@Testcontainers
class ConsumerIT {

    @Container
    static GenericContainer<?> rabbitmq = new GenericContainer<>(DockerImageName.parse("rabbitmq:3.13-management"))
            .withExposedPorts(5672)
            // The container's TCP port opens before the broker is ready to negotiate AMQP; the
            // default port-only wait strategy races that startup gap, so wait for the broker's
            // own readiness log line instead.
            .waitingFor(Wait.forLogMessage(".*Server startup complete.*\\n", 1));

    private Connection publishConnection;
    private Channel publishChannel;

    @BeforeEach
    void openPublishChannel() throws IOException, TimeoutException {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(rabbitmq.getHost());
        factory.setPort(rabbitmq.getMappedPort(5672));
        publishConnection = factory.newConnection();
        publishChannel = publishConnection.createChannel();
    }

    @AfterEach
    void closePublishChannel() throws IOException, TimeoutException {
        publishChannel.close();
        publishConnection.close();
    }

    @Test
    void validMessagesAreConsumedAndAcked() throws IOException, TimeoutException, InterruptedException {
        String queueName = "consumer-it-" + UUID.randomUUID();
        publishChannel.queueDeclare(queueName, true, false, false, null);
        for (String body : new String[] {"48.71", "52.03", "94.86"}) {
            publishChannel.basicPublish("", queueName, null, body.getBytes(StandardCharsets.UTF_8));
        }

        AnomalyDetector detector = new AnomalyDetector(50, 3.0);
        RabbitConsumer.consume(rabbitmq.getHost(), rabbitmq.getMappedPort(5672), queueName, detector);

        awaitQueueDrained(queueName);
    }

    @Test
    void malformedMessageIsAckedAndDroppedRatherThanRequeued()
            throws IOException, TimeoutException, InterruptedException {
        String queueName = "consumer-it-" + UUID.randomUUID();
        publishChannel.queueDeclare(queueName, true, false, false, null);
        publishChannel.basicPublish("", queueName, null, "not-a-number".getBytes(StandardCharsets.UTF_8));

        AnomalyDetector detector = new AnomalyDetector(50, 3.0);
        RabbitConsumer.consume(rabbitmq.getHost(), rabbitmq.getMappedPort(5672), queueName, detector);

        awaitQueueDrained(queueName);
    }

    private void awaitQueueDrained(String queueName) throws IOException, InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
        while (Instant.now().isBefore(deadline)) {
            if (publishChannel.messageCount(queueName) == 0) {
                return;
            }
            Thread.sleep(100);
        }
        fail("queue " + queueName + " did not drain within the timeout");
    }
}
