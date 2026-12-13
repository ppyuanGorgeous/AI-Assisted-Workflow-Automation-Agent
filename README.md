# AI-Assisted Pull Request Review Agent

A Java 21 and Spring Boot application that accepts GitHub pull request webhooks, queues review jobs in PostgreSQL, and runs a bounded agent to produce structured review findings. Redis supports budget enforcement and delivery deduplication. Fixture context and a deterministic local model are the defaults.

## Features

- HMAC verification for GitHub webhook payloads and handling for opened, synchronized, and reopened pull requests.
- Durable job claiming with `FOR UPDATE SKIP LOCKED`, processing leases, and retry/deferred states.
- An explicit tool allow-list, JSON-schema argument validation, repeated-call detection, and independent iteration, token, cost, and time limits.
- Persisted review results, tool/model steps, and intended comments.
- Optional GitHub context and OpenAI Responses integration, with timeouts, retries, and circuit breakers.
- Gated review-comment posting, correlation IDs, Prometheus metrics, and OpenTelemetry tracing.

## Architecture

```text
GitHub webhook -> webhook-ingress -> PostgreSQL job queue -> review-worker
                                                        -> agent-core
                                                        -> connectors
                                                        -> findings and audit rows
Redis: budget and deduplication support
```

| Module | Responsibility |
| --- | --- |
| `common` | Review models and shared exceptions |
| `agent-core` | Model/tool loop, validation, and execution bounds |
| `connectors` | Fixture/GitHub context and review-comment delivery |
| `review-worker` | Job processing, persistence, and Redis budget checks |
| `webhook-ingress` | Spring Boot entry point, webhook API, and security |
| `cli` | Offline fixture-based review command |

## Run the offline CLI

Install Java 21 and run from the repository root:

```bash
bash ./gradlew :cli:run --args="https://github.com/example/payments/pull/42"
```

The CLI parses the URL but reviews bundled fixture data using a deterministic model. It does not fetch that pull request or post a comment.

## Run the service

Install Docker with Compose, then:

```bash
cp .env.example .env
# Set DATABASE_PASSWORD, MANAGEMENT_PASSWORD, WEBHOOK_SECRET,
# and GRAFANA_PASSWORD to your local values.
docker compose up --build
```

| Entry point | Address |
| --- | --- |
| GitHub webhook | `POST http://localhost:8080/webhooks/github` |
| Application health | `http://localhost:8080/actuator/health` |
| Prometheus | `http://localhost:9090` |
| Grafana | `http://localhost:3000` |
| Jaeger | `http://localhost:16686` |

Webhook requests require `X-Hub-Signature-256`, `X-GitHub-Delivery`, and `X-GitHub-Event` headers. Health is public; other exposed Actuator endpoints require the configured operator account through HTTP Basic authentication.

To stop the stack while retaining its named data volumes:

```bash
docker compose down
```

## Configuration

The main configuration is [application.yml](webhook-ingress/src/main/resources/application.yml).

| Setting | Purpose |
| --- | --- |
| `CONTEXT_MODE` | `fixture` by default; `github` selects live GitHub context |
| `LLM_MODE` | `fake` by default; `openai` selects the OpenAI client |
| `GITHUB_TOKEN`, `OPENAI_API_KEY` | Credentials for the selected live integrations |
| `POSTING_ENABLED` | Global external-comment switch, default `false` |
| `ALLOWED_REPOSITORIES` | Repository allow-list used by the posting tool |
| `review.bounds.*` | Iteration, token, cost, repeated-call, and wall-clock limits |
| `review.openai.*` | Model, base URL, and input/output token cost settings |

Use process environment or Spring configuration overrides for application settings. Settings absent from the Compose `app.environment` section require a Compose override to reach the container.

Posting requires the global switch, an allowed repository, and a job with `dryRun=false`. Webhook ingestion creates dry-run jobs. The default workflow records intended comments without publishing them. Configure model pricing before relying on cost-based limits for live calls.

## Build and test

```bash
bash ./gradlew clean test
bash ./gradlew :webhook-ingress:bootJar
```

Tests cover the agent runtime, CLI, signature verification, posting controls, and persistence/budget behavior. PostgreSQL/Redis integration tests use Testcontainers and are skipped when Docker is unavailable. The CLI and fixture tests need no live provider credentials.

Deployment templates are in `deploy/helm/` and `deploy/terraform/`; observability configuration is in `observability/`. See [the design notes](docs/design.md) for queue, failure-handling, and deployment details.
