# Code change: Rename the NDV estimator

- Date: 2026-11-30
- Contributor: anton.yakovenko
- Assistance: AI-assisted
- AI tool/model: Codex

## Request summary

Rename the table-column NDV helper to `estimateNdv` and update all usages and tests.

## Change and assistance summary

AI assistance renamed the method, production and test callers, related test methods,
and optimizer plan references. The name makes clear that the table NDV is estimated
from partition statistics. The calculation and fallback behaviour are unchanged.

## Changed files

- `src/main/java/dk/itu/boomdb/CardinalityEstimator.java` — rename the method.
- `src/main/java/dk/itu/boomdb/Planner.java` — update filter and join estimation callers.
- `src/main/java/dk/itu/boomdb/GreedyJoinOrder.java` — update join ordering callers.
- `src/test/java/dk/itu/boomdb/CardinalityEstimatorTest.java` — update test names and calls.
- `src/test/java/dk/itu/boomdb/CatalogStoreTest.java` — update the legacy catalog fallback assertion.
- `docs/superpowers/plans/2026-11-22-exercise-11-optimizer.md` — update method references.

## Validation

- `mvn -B -Dtest=CardinalityEstimatorTest,CatalogStoreTest,GreedyJoinOrderTest,PlannerTest,Exercise10PlannerTest,Exercise11PlannerTest test` — 41 tests passed, no failures, errors, or skipped tests. The initial sandbox attempt could not write a Maven dependency lock; the retry with cache access passed.
- `git diff --check` — passed.

## Ownership checkpoint

- [ ] I reviewed this change and can explain its design, correctness, and trade-offs.
