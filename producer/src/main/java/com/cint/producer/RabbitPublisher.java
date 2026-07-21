package com.cint.producer;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;

final class RabbitPublisher implements AutoCloseable {

    private final String queueName;
    private final Connection connection;
    private final Channel channel;

    private RabbitPublisher(String queueName, Connection connection, Channel channel) {
        this.queueName = queueName;
        this.connection = connection;
        this.channel = channel;
    }

    static RabbitPublisher connect(String host, int port, String queueName) throws IOException, TimeoutException {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(host);
        factory.setPort(port);
        Connection connection = factory.newConnection();
        Channel channel = connection.createChannel();
        channel.queueDeclare(queueName, true, false, false, null);
        return new RabbitPublisher(queueName, connection, channel);
    }

    void publish(double value) throws IOException {
        channel.basicPublish("", queueName, null, Double.toString(value).getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public void close() throws IOException, TimeoutException {
        channel.close();
        connection.close();
    }
}
