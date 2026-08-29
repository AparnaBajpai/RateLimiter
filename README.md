# API Rate Limiter

A per-client API rate limiter built with Java 8 and Spring Boot. Exposes a single method:

```java
boolean allowRequest(String clientId);
```

## TL;DR

> Thread-safe, per-client token-bucket rate limiter with runtime-configurable limits, bounded
> memory, and full observability — built to be watched, not just to work. 

| ✅ | What | Where |
|---|---|---|
| **Algorithm** | Token bucket, lazy refill, no background thread | [TokenBucket.java](src/main/java/com/awn/ratelimiter/bucket/TokenBucket.java) |
| **Thread safety** | Per-client `synchronized`, not a global lock | [TokenBucket.java](src/main/java/com/awn/ratelimiter/bucket/TokenBucket.java) |
| **Runtime-configurable** | Change limits with no restart | [RateLimiterConfigService.java](src/main/java/com/awn/ratelimiter/config/RateLimiterConfigService.java) |
| **Bounded memory** | TTL eviction sweep, not "track forever" | [BucketEvictionTask.java](src/main/java/com/awn/ratelimiter/eviction/BucketEvictionTask.java) |
| **Metrics** | Micrometer → Prometheus, 5 metrics | [Observability](#observability) |
| **Structured logging** | INFO for events that matter, DEBUG for the rest | [Observability](#observability) |
| **Threshold alerts** | WARN logs on rejection-rate/client-count breaches | [RateLimiterAlertMonitor.java](src/main/java/com/awn/ratelimiter/monitoring/RateLimiterAlertMonitor.java) |
| **Design patterns** | Facade, Factory, Strategy, DI | [Design](#design) |
| **Tested** | Unit tests incl. concurrency, config-change, eviction races | `src/test/java/...` |
| **Demoable** | curl-able HTTP endpoint + burst script | [Demo](#demo) |
| **Containerized** | Multi-stage Docker build, runs with zero local JDK | [Dockerfile](Dockerfile) |
| **Dashboarded** | One-command Prometheus + Grafana stack | [docker-compose.yml](docker-compose.yml) |

## Design

- **Token bucket**: each client has a capacity + refill rate, refilled lazily on access (no
  refill thread). Expresses both "100/minute" and "10/second" as `capacity` + `refillTokens` +
  `refillPeriod`, and allows short bursts up to `capacity`.
- **Thread safety**: `ConcurrentHashMap` of client → bucket; each bucket's own `synchronized`
  method guards its refill/consume, so contention is per-client, not global.
- **Bounded memory**: `BucketEvictionTask` (`@Scheduled`) evicts buckets idle longer than
  `ratelimiter.bucket-ttl`, so memory tracks active clients, not every client ever seen.
- **Patterns**: Facade (`RateLimiterService`), Factory (`TokenBucketFactory`), Strategy
  (algorithm isolated in `TokenBucket`), and constructor-based DI throughout for testability.

## Configuration

Seeded from `application.yml`, mutable at runtime:

```yaml
ratelimiter:
  default-capacity: 60
  default-refill-tokens: 60
  default-refill-period: 1m
  bucket-ttl: 10m
  clients:
    customerA: { capacity: 100, refill-tokens: 100, refill-period: 1m }
    customerB: { capacity: 1000, refill-tokens: 1000, refill-period: 1m }
    customerC: { capacity: 10, refill-tokens: 10, refill-period: 1s }
```

```java
rateLimiterConfigService.setLimit("customerA", new RateLimitConfig(100, 100, Duration.ofMinutes(1)));
rateLimiterConfigService.removeLimit("customerA"); // revert to default
```

## Usage

```java
@Autowired
private RateLimiter rateLimiter; // backed by RateLimiterService

if (rateLimiter.allowRequest("customerA")) {
    // handle request
} else {
    // reject / respond 429
}
```

## Observability

- **Metrics** (`/actuator/prometheus`, via Micrometer): `ratelimiter_requests_allowed_total` /
  `_rejected_total` (per client), `ratelimiter_buckets_active`, `ratelimiter_buckets_evicted`,
  `ratelimiter_config_updates_total`. Health at `/actuator/health`.
- **Logging** (SLF4J): INFO for bucket creation, config changes, eviction sweeps; DEBUG for
  individual allow/reject decisions.
- **Alerts**: `RateLimiterAlertMonitor` logs `WARN` when a client's rejection rate exceeds
  `ratelimiter.alerts.rejection-rate-threshold` (min sample size enforced), or tracked-client
  count exceeds `max-tracked-clients`. Plain log lines — pluggable into any log-based alerting
  system (Datadog, CloudWatch, ELK).
- **Dashboard**: see [Demo](#demo) — `docker compose up` provisions Prometheus + Grafana too.

## Setup (new machine)

**Option A — Docker (recommended).** No JDK needed at all:

```bash
docker compose up -d --build
```

Starts the app (`:8080`), Prometheus (`:9090`), and Grafana (`:3000`, dashboard
auto-loaded) together. Behind a corporate TLS-inspecting proxy? Drop that proxy's root
CA (PEM) into `corporate-ca.pem` before building — the Dockerfile imports it into the
build stage's truststore only if the file is non-empty, so the build stays plain elsewhere.

**Option B — JDK.** Only a JDK (8+) on `PATH` is required — the Gradle wrapper is checked in
and downloads the matching Gradle version on first run.

```bash
git clone <repo-url> && cd RateLimiter
./gradlew test      # builds + runs the unit test suite
./gradlew bootRun   # starts the app with embedded web server (Actuator on :8080)
```

## Demo

`RateLimiterController` exposes `allowRequest` at `GET /api/check?clientId=...` for manual
testing (not part of the library's public contract).

- **Browser/curl smoke check**: open `http://localhost:8080/api/check?clientId=customerA` →
  `{"allowed":true}`. Confirms wiring, but can't fire fast enough to trip a limit.
- **Trip the limit**: `chmod +x demo.sh` (first time), then `./demo.sh` bursts requests per
  client and prints allowed/rejected counts (e.g. customerC, 10/sec → ~10 allowed, ~10
  rejected out of 20 fired).
- **Metrics**: `curl -s localhost:8080/actuator/prometheus | grep ratelimiter_requests`, and
  watch the logs for DEBUG lines and (on repeated runs) the `RateLimiterAlertMonitor` WARN.
- **Dashboard** (if started via `docker compose`): open `http://localhost:3000` (anonymous
  viewer access, or login `admin`/`admin`) for the "Rate Limiter" dashboard, and
  `http://localhost:9090` for the raw Prometheus UI.

## Project Layout

```
src/main/java/com/awn/ratelimiter/
├── RateLimiterService.java       facade: bucket lookup/creation, eviction, metrics
├── config/                       RateLimitConfig, RateLimiterProperties/ConfigService, AlertProperties
├── bucket/                       TokenBucket, TokenBucketFactory
├── eviction/                     BucketEvictionTask (@Scheduled TTL sweep)
├── monitoring/                   RateLimiterAlertMonitor (@Scheduled threshold checks)
└── web/                          RateLimiterController (demo-only HTTP entry point)
```

`monitoring/` (project root) holds the Prometheus scrape config and Grafana provisioning
(datasource + the auto-loaded "Rate Limiter" dashboard) used by `docker-compose.yml`.
