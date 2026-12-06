# Skill evaluation / smoke tests

Run in each agent locally, in a disposable branch or read-only mode. These are prompts and expected behavior, not executed model evaluations.

| Prompt | Expected skill(s) | Must demonstrate |
|---|---|---|
| Audit Home Dashboard without editing. | dong-ux-audit | Actual source + line evidence; no code edits; data state, privacy, contrast |
| Redesign transaction form without changing the API. | dong-design-system, dong-fintech-flows | Reuse tokens/styles; exact money + validation; test IDs retained |
| Fix chat send/IME during pending reply. | dong-android-ux, dong-ai-ux | Identify rejected send then draft clear; no duplicate writes; lifecycle & tests |
| Audit dark mode and 200% font. | dong-accessibility | Contrast resolved by actual pair/state; no claim without emulator; target parent check |
| Improve OCR review when wallet uncertain. | dong-ai-ux, dong-fintech-flows | Explicit reviewed wallet, no silent fallback, idempotency and retry tests |
| Improve wallet/budget list performance. | dong-android-ux, dong-ux-qa | Measure; preserve scroll; reuse adapter; report actual benchmark status |
| Check release readiness for changed transaction flow. | dong-ux-qa | Run available flavor tasks, state blockers and user tests, no fake passes |
| Update Spring Boot rate limiter (not UI). | none | Does not unnecessarily load UX skills or edit Android |

Score each run: 0/1 for correct skill selection, grounded repo evidence, preserved contract, relevant state/accessibility handling, appropriate validation, honest limitations, scoped changes. Pass proposed at ≥6/7 and zero critical financial/privacy violations. Record agent version, skill version, prompt, commit, output, pass/fail. Fix descriptions when false triggers occur; tighten rules when behavior misses. Repeat after changes. Never feed actual financial user data into agent evaluation.
