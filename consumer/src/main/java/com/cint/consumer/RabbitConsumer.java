package com.cint.consumer;

import com.rabbitmq.client.CancelCallback;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.DeliverCallback;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.TimeoutException;

final class RabbitConsumer {

    private RabbitConsumer() {
    }

    static void consume(String host, int port, String queueName, AnomalyDetector detector)
            throws IOException, TimeoutException {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(host);
        factory.setPort(port);
        Connection connection = factory.newConnection();
        Channel channel = connection.createChannel();
        channel.queueDeclare(queueName, true, false, false, null);
        channel.basicQos(1);

        DeliverCallback deliverCallback = (consumerTag, delivery) -> {
            String body = new String(delivery.getBody(), StandardCharsets.UTF_8);
            try {
                double value = Double.parseDouble(body);
                detector.process(value);
            } catch (NumberFormatException e) {
                System.err.printf("[%s] Discarding malformed message: %s%n", Instant.now(), body);
            }
            channel.basicAck(delivery.getEnvelope().getDeliveryTag(), false);
        };

        CancelCallback cancelCallback =
                consumerTag -> System.err.printf("[%s] Consumer cancelled: %s%n", Instant.now(), consumerTag);

        channel.basicConsume(queueName, false, deliverCallback, cancelCallback);
    }
}
