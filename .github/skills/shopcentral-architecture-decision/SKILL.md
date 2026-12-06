---
name: shopcentral-architecture-decision
description: Analyze a ShopCentral architecture question and create or review an ADR with alternatives, trade-offs, security, operations, and migration consequences. Use for design choices and solution architecture work.
---
# ShopCentral Architecture Decision

## Process

1. State the decision to make, business/user outcome, constraints, and non-goals.
2. Read the relevant refined requirements, [System Design](../../../docs/architecture/SYSTEM-DESIGN.md), implementation evidence, and known gaps. Verify current code/runtime before labeling a component implemented.
3. Identify at least two credible options, including "defer" or "do not add" where reasonable. Do not assume microservices, Kafka, Redis, Kubernetes, CQRS, or a service mesh are automatically preferable.
4. Compare options on service/data ownership, consistency, failure behavior, security/privacy, operational burden, deployment, testing, cost, and reversibility.
5. Recommend the simplest option that meets the requirements. State consequences, risks, mitigations, and conditions that would trigger revisiting the decision.
6. If the user asks for an ADR, use the repository's existing ADR convention if one exists. Otherwise use a small Markdown record with: title/status/date, context, decision drivers, options, decision, consequences, security/operations, migration, and validation.
7. Update related diagrams/docs only when the decision is accepted or the user explicitly requests those edits. Keep target architecture and current implementation clearly distinguished.

## Output quality

Be specific to ShopCentral. Prefer measurable acceptance criteria and an incremental rollout plan over broad technology lists. Mark assumptions and unanswered questions; ask the user before making consequential product, identity, data-retention, or platform choices.
