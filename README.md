# Real-Time Data Anomaly Detector

A small Producer/Consumer system that streams numeric data points through RabbitMQ and
flags statistical anomalies in real time using a rolling Z-score.

## Architecture

```
┌────────────┐        ┌──────────────┐        ┌────────────┐
│  Producer  │──────► │   RabbitMQ   │──────► │  Consumer  │
│ (Java 25)  │ publish│ data-points  │ consume│ (Java 25)  │
└────────────┘  queue └──────────────┘  queue └────────────┘
                                                     │
                                                     ▼
                                          console log (OK / ANOMALY)
```

- **RabbitMQ** — the message queue. A single durable queue, `data-points`, carries
  messages from producer to consumer.
- **Producer** — generates floating-point numbers from a normal distribution and
  occasionally injects a large, intentional outlier, publishing each as a plain-text
  message to the queue.
- **Consumer** — consumes messages one at a time, maintains a rolling window of the
  most recent points, computes a Z-score for each new point against that window, and
  logs whether it's normal or anomalous.

## Prerequisites

- Docker and Docker Compose
- JDK 25 (only needed if running `./mvnw test`/`verify` directly, outside Docker — see
  "Testing" below)

## Running it

```bash
docker compose up --build
```

This builds the producer and consumer images, starts RabbitMQ, waits for it to report
healthy, then starts both services. Watch the `consumer` logs for output; the
`producer` logs show what it published. The RabbitMQ management UI is available at
[http://localhost:15672](http://localhost:15672) (guest/guest).

Stop everything with `docker compose down`.

## Configuration

All configuration is via environment variables (set in `docker-compose.yml`).

| Service  | Variable               | Default        | Meaning                                            |
|----------|-------------------------|----------------|-----------------------------------------------------|
| both     | `RABBITMQ_HOST`          | `rabbitmq`     | RabbitMQ hostname                                   |
| both     | `RABBITMQ_PORT`          | `5672`         | RabbitMQ AMQP port                                  |
| both     | `QUEUE_NAME`             | `data-points`  | Queue name                                          |
| producer | `MEAN`                   | `50.0`         | Mean of the generated normal distribution           |
| producer | `STD_DEV`                | `5.0`          | Standard deviation of the generated distribution    |
| producer | `PUBLISH_INTERVAL_MS`    | `500`          | Delay between published points, in milliseconds     |
| producer | `ANOMALY_PROBABILITY`    | `0.05`         | Probability each point is an intentional outlier    |
| consumer | `WINDOW_SIZE`            | `50`           | Number of recent points kept in the rolling window  |
| consumer | `Z_THRESHOLD`            | `3.0`          | Z-score above which a point is flagged as anomalous |

## Sample output

```
[2026-07-19T10:15:32.104Z] Data point: 48.71 | Status: OK | Z-score: 0.31
[2026-07-19T10:15:32.607Z] Data point: 52.03 | Status: OK | Z-score: 0.44
[2026-07-19T10:15:33.109Z] Data point: 94.86 | Status: ANOMALY DETECTED! | Z-score: 9.12 | ALERT: Significant deviation detected.
[2026-07-19T10:15:33.611Z] Data point: 49.95 | Status: OK | Z-score: 0.02
```

## Testing

Each module has its own unit tests (JUnit 5, no Docker needed) and integration tests
(Testcontainers, spins up a real `rabbitmq:3.13-management` container):

```bash
cd producer && ./mvnw test     # or cd consumer && ./mvnw test
```

runs the fast unit tests only (`RollingWindow`/`AnomalyDetector` math and edge cases in
`consumer`, `DataPointGenerator`'s distribution/outlier invariants in `producer`).

```bash
cd producer && ./mvnw verify   # or cd consumer && ./mvnw verify
```

additionally runs the `*IT.java` integration tests against a real broker — requires a running
Docker daemon. `RabbitPublisher` and `RabbitConsumer` create their own RabbitMQ connections
internally and aren't unit-testable in isolation without changing production code, so they're
only exercised here, end-to-end.

## Design notes

- **Message format**: each message body is just the plain-text decimal value (e.g.
  `"63.482193"`). A single scalar doesn't need a JSON envelope, and it keeps both
  services trivially simple to read and test.
- **Z-score baseline excludes the current point**: for each new point `x_t`, the mean
  and standard deviation are computed from the window *as it stood before* `x_t`
  arrives. `x_t` is only added to the window after being scored. This matters because
  including `x_t` in its own baseline would let a large outlier inflate the standard
  deviation enough to mask itself.
- **Sample standard deviation** (dividing by `n - 1`) is used since the window is a
  sample of the stream, not the full population.
- **Warm-up period**: with fewer than 2 prior points, there isn't enough data for a
  standard deviation, so the consumer logs `Status: OK` with `Z-score: 0.00` until the
  window has at least 2 points.
- **Zero-variance edge case**: if every point in the window is identical (`σ = 0`),
  any new point equal to that value scores `Z = 0`; any point that differs is treated
  as an immediate anomaly, since it represents a deviation from an otherwise constant
  series.
- **Delivery**: the consumer acknowledges each message only after processing it
  (`basicAck` after `process()`), so a crash mid-message causes RabbitMQ to redeliver
  rather than lose it. Both services retry their initial RabbitMQ connection with
  backoff, as a defense-in-depth on top of the compose `depends_on` health-check gate.

## Up Next

### Additional tooling for a production version

- **Testing**: JUnit 5 for unit tests (`RollingWindow`, `AnomalyDetector` math and edge
  cases, `DataPointGenerator`'s distribution/outlier invariants) and
  [Testcontainers](https://testcontainers.com/) for integration tests against a real
  RabbitMQ container — see the "Testing" section above. Mockito was considered but ended
  up unused: `RabbitPublisher`/`RabbitConsumer` create their own RabbitMQ connections
  internally with no injectable seam, so mocking them would have required production-code
  changes; they're covered by the Testcontainers integration tests instead.
  `AnomalyDetector` (print-only, no return value) is unit-tested by capturing and parsing
  its stdout output.
- **Linting/formatting**: Spotless (with the Google Java Format or Palantir profile)
  for consistent formatting, Checkstyle for style enforcement, SpotBugs or PMD for
  static analysis and bug pattern detection.
- **Build/CI**: GitHub Actions (or equivalent) running `mvnw verify` on every PR;
  OWASP Dependency-Check or Snyk for dependency vulnerability scanning; a shared
  parent POM if the number of Java modules grows.
- **API tooling**: not directly applicable here since the services communicate over
  AMQP rather than HTTP, but if a management/metrics HTTP endpoint were added later,
  OpenAPI/Springdoc would be the natural choice.

### Kubernetes deployability

The current design would need several additions to run well on Kubernetes:

- **Externalize the broker**: an in-cluster RabbitMQ StatefulSet (via the RabbitMQ
  Cluster Operator) or a managed broker (CloudAMQP, Amazon MQ) instead of a
  docker-compose sidecar container.
- **Config/secrets**: move the environment variables in `docker-compose.yml` into a
  `ConfigMap`, and RabbitMQ credentials into a `Secret`, rather than plaintext env
  vars.
- **Deployments**: a `Deployment` per service with resource `requests`/`limits`,
  liveness/readiness probes (e.g. a simple TCP or AMQP-connectivity check), and
  `PodDisruptionBudget`s.
- **Autoscaling**: [KEDA](https://keda.sh/) with its RabbitMQ scaler would let the
  consumer scale out based on queue depth rather than CPU — a much better fit for a
  queue-driven workload than the default HPA.
- **Packaging**: a Helm chart (or Kustomize overlays) to templatize the above across
  environments.
- **Consumer state caveat**: see below — the rolling window is per-instance, so
  naive horizontal scaling of the consumer changes its anomaly-detection semantics.

### Most obvious missing technical requirements

- **Dead-letter handling**: there's currently no dead-letter queue or retry/backoff
  policy for messages that repeatedly fail processing (e.g. malformed bodies) —
  they're logged and dropped. A DLQ plus a bounded retry count would be needed for a
  real service.
- **Message schema & versioning**: the plain-text payload works for a single scalar,
  but any evolution (adding metadata, multiple metrics) needs a defined, versioned
  schema (JSON Schema, Avro, or Protobuf) so producer/consumer changes don't silently
  break each other.
- **Real alerting**: anomalies are currently only logged to stdout. A production
  service would push alerts to Slack, PagerDuty, or a webhook, and probably persist
  anomaly history to a database for audit/trend analysis rather than console-only.
- **Observability**: no metrics or structured logs today. Micrometer + Prometheus +
  Grafana (queue depth, processing latency, anomaly rate) and structured JSON logging
  would be needed to operate this for real.
- **Horizontal scaling changes detection semantics**: the rolling window lives in a
  single consumer process's memory. Running multiple consumer replicas against the
  same queue (for throughput) would split the stream across independent windows,
  changing what "anomaly" means. A real deployment would need either a single
  consumer with a fast per-message code path, or a centralized/partitioned window
  (e.g. backed by Redis) if true horizontal scaling is required.
- **Security**: RabbitMQ currently uses default guest/guest credentials with no TLS —
  fine for local docker-compose, not for anything beyond it.
- **Idempotency**: the consumer doesn't deduplicate messages, so at-least-once
  delivery (the RabbitMQ default with manual acks) means a redelivered message after
  a crash is processed and logged twice.
