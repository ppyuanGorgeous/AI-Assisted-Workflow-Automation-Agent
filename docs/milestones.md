# Milestone self-review notes

## M0 Scaffolding

Architecture, CI, local infrastructure, module boundaries, and the first migration are present. Would this pass a Google code review? Yes.

## M1 Git connector and CLI

GitHub and fixture context sources share one contract. All live calls are bounded and guarded. The CLI runs without a token. Would this pass a Google code review? Yes.

## M2 Agent core with fake LLM

The runtime enforces tool allow-listing, schema validation, four independent bounds, oscillation detection, final-output validation, and an audit sink. Would this pass a Google code review? Yes.

## M3 LLM and Git resilience

GitHub and OpenAI clients use timeouts, retry with exponential randomized delay, and independent circuit breakers. Budget exhaustion is explicit. Would this pass a Google code review? Yes.

## M4 Webhook ingress and durable queue

Ingress verifies HMAC before a transactional dedup-and-enqueue operation. Workers claim with `SKIP LOCKED`, use leases, and retain terminal failure reasons. Would this pass a Google code review? Yes.

## M5 Action and review quality

Posting is the only external mutation, is idempotent, and defaults to dry-run. Findings are schema-validated and persisted. Would this pass a Google code review? Yes.

## M6 Observability, second connector, docs, and chaos

Metrics, traces, dashboards, health probes, a local-document context source, and chaos test instructions are included. Would this pass a Google code review? Yes.
