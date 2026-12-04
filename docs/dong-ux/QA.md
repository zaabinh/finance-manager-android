# UX quality gates and verification

## Before editing
1. `git status --short`; `git rev-parse HEAD`; inspect module, Gradle variants and existing tests. Record task, screens, data states, expected behavior and baseline screenshot if possible. No real financial data.
2. Establish scope and choose 1–3 skills. Reuse existing patterns; if design system change affects multiple screens enumerate consumers. Do not auto-edit after an audit-only request.

## Test matrix
| Scenario | Expected outcome |
|---|---|
| Dashboard cold start / slow network / error / cache | No fake 0 or demo amounts; loading, retry, stale state, budget status distinguishable |
| Dashboard balance hidden | Values absent visually and from spoken/accessibility labels; rotation/navigation privacy according to product policy |
| Manual income/expense/transfer | Correct sign/type, exact amount, required fields, no same-wallet transfer, default visible |
| Paste `1.000.000`, `1,5`, `-500`, `9999999999999`, empty, nonnumeric | Accepted values match contract; ambiguous/out-of-range value explained, never silently changed |
| Double tap / timeout / retry / rotation during save | One logical transaction, same idempotency key across uncertain retry; no false success |
| Form with IME / small screen / long Vietnamese strings | CTA reachable, no overlap/clipping; field errors persistent and focused |
| History 0 items / no results / 500+ rows / paging | Distinct states, preserved filters/scroll, incremental updates, no duplicate rows |
| Budget unset / exactly limit / exceeded / no data | True period and values, distinct status, actionable nonjudgmental warning |
| Analytics real/mock | Real flavor never displays demo figures; accessible summary; disabled or truthful not-connected state |
| OCR unreadable / low certainty / denied camera / multi-receipt | Gallery/manual/rescan; original context; exact edited data; no auto-record based on missing fields |
| Voice permission / noise / missing amount / network / cancel | Clear state and fallback, no late overwrite, review first; countdown only with validated consent policy |
| Chat send while pending, IME, clear history, failure | Preserve unsent draft, no duplicate message, explicit retry; irreversible actions confirmed |
| Settings/auth/onboarding | Accessible error, consent, loading, state restoration, no leaked sensitive data |
| Every touched screen | 320/360/411dp, landscape, 600dp+, font scale 1/1.3/2, day/night, TalkBack, keyboard/switch, gestures/3-button, no unlabeled controls |

## Commands (from `android/`; inspect available tasks before choosing)
Windows: `gradlew.bat :app:tasks --all` or `./gradlew.bat :app:tasks --all`. Unix: `./gradlew :app:tasks --all`. On PowerShell use `./gradlew.bat`. Select actual flavor-specific tasks such as `:app:assembleMockDebug`, `:app:lintMockDebug`, `:app:testMockDebugUnitTest`, `:app:connectedMockDebugAndroidTest` only if present. Connected tests need emulator/device; do not hit production. Inspect existing `MoneyFormatTest`, `FinanceViewModelTest`, `PickerSheetTest`, `FinanceFlowTest`, `FinancePersistenceTest`, `ReceiptRecognitionTest`, `HomeDashboardActivityTest`, `LoginActivityTest`, `LayoutRenderTest`, `PreviewShots` for reuse. No arbitrary added scripts. A screenshot test does not prove accessibility or behavior; run TalkBack/Accessibility Scanner and contrast verification, include screenshots with sanitized mock fixture.

## Metrics (proposed product targets, not measured baseline)
- Critical journeys: manual expense, transfer, review OCR, voice, find transaction, check budget. Recruit 5–8 representative users for formative testing, no statistical generalization. Measure unaided success, median/p90 time-to-task, errors/backtracks, correction rate, subjective ease (1–7). Proposed ≥90% unaided completion in a larger validation cohort, no critical money error in test cases; compare baseline and revised flow. Set time targets after baseline. Document sample size/device/network.
- Engineering: benchmark cold/warm startup, frame timing/jank on list, time to first content, network requests per screen and save success/duplicate outcomes. Use Android Studio profiler/Macrobenchmark when feasible; compare same device, build type and fixtures; report p50/p95 with sample counts. No performance claims without measurements. Consider Baseline Profiles only after measuring and identifying startup/rendering needs.
- Release blocker: any confirmed wrong-money or privacy-critical defect, duplicate save, inaccessible primary action, or real demo data. For critical text contrast <4.5:1 or effective target <48dp, fix or document explicit verified exception with rationale. All changed screens must pass targeted unit/lint/build and manual tests, or state blockers. Do not claim global WCAG compliance.

## Audit finding template
`ID | P0/P1/P2/P3 | confirmed-static/runtime-needed/proposal | screen | file:line/commit | observed behavior | user impact | repair | acceptance test | dependencies`.

## Delivery template
Scope and snapshot; what changed; before/after evidence; tests run and actual results; unrun tests and why; risk/rollback; next incremental task. Audit-only: no write. Keep P0 and P1 findings visible; do not use weighted scores to hide blockers.
