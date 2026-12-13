# Design: AI-Assisted Pull Request Review Agent

## Problem

Pull request review requires repetitive context gathering across diffs, files, repository search, and metadata. A single unguarded model call is difficult to audit, unsafe to give write access, and vulnerable to unbounded cost.

## Goals

- Acknowledge valid webhooks within 200 ms and process reviews asynchronously.
- Guarantee at-least-once job handling with idempotency by repository, pull request number, and head SHA.
- Bound every review by iterations, tokens, cost, and wall-clock time.
- Validate and audit every model-requested tool call.
- Default all external writes to dry-run.

## Non-goals

- Auto-merge, arbitrary repository writes, multi-tenant billing, and execution of pull request code.
- Kafka or another message broker.

## Capacity assumptions

- Initial peak: 10 webhook requests per second and 50 concurrent reviews.
- Typical review context: 500 KB, retained audit data: 250 KB per review.
- At 10,000 reviews per day, audit growth is approximately 2.5 GB per day before retention or compression.
- Webhook p99 target: 200 ms. Review latency has no interactive SLO and is bounded to 10 minutes.
- Availability target: 99.9 percent monthly. RPO: 0 for committed jobs. RTO: 30 minutes.

## Architecture

The system is a modular monolith. PostgreSQL is the durable source of truth, Redis is an optional fast path for delivery deduplication and budget counters, and stateless workers claim jobs using `FOR UPDATE SKIP LOCKED`.

PostgreSQL is a CP choice for job transitions. During a database network partition, ingress fails closed rather than acknowledging work that was not made durable. Redis budget checks fail closed and defer work because overspending is worse than delayed review. Fixture mode remains available when GitHub or the LLM provider is unavailable.

## Hardest part

The hardest component is the bounded agent loop. The model can propose actions, but the runtime owns authority. It enforces a fixed allow-list, validates arguments, detects repeated calls, updates budgets, records each step, and stops on any configured bound.

## Failure modes

1. LLM or GitHub outage: circuit breaker opens, the job becomes `DEFERRED`, and a later claim retries it.
2. Worker crash after claim: the lease expires and another worker safely reclaims the job. The unique job key and posting marker prevent duplicate review comments.
3. Database partition: webhook enqueue returns an error and GitHub retries delivery. No accepted job is lost.

## Alternatives

Kafka was rejected because one pull request event has one consumer workflow, replay has little product value, and expected throughput is far below stream-processing scale. A durable job table provides the required at-least-once processing and idempotency with fewer operational failure modes.

## Rollout

Start in fixture and dry-run modes. Enable live GitHub reads next, validate cost and quality dashboards, then enable posting for a small repository allow-list. Roll back by disabling the posting flag; no data migration rollback is required.
