# Performance and simplification implementation plan

_Archived Android and shared-library excerpts. The original cross-platform record remains in Git history._

> **For agentic workers:** Use superpowers:executing-plans with independent implementation tasks delegated where files do not overlap. Keep Gradle runs serialized through the local build runner.

**Goal:** Implement the source-backed performance and simplification opportunities approved in the conversation on a new branch.

**Architecture:** Remove redundant network, allocation and persistence work while preserving observable behavior. Reuse existing helpers, and keep platform-specific lifecycles and error semantics intact.

**Tech Stack:** Kotlin Multiplatform, Compose, Room, Ktor.

**Spec:** The preceding repository audit and the user's instruction to create a branch and implement that proposal. The sections below record the concrete implementation decisions.

## Global constraints

- Base: bbfcaa0c86d0cb4a00b28c69d4e1429c74f55f60; branch: perf/reduce-redundant-work.
- Preserve application ID, signer, version, proxy routing, credentials, media bytes, UI wording, message order and existing customizations.
- Keep PagerState in UI composition; preserve Fold7 rotation and timeline refresh behavior.
- Do not change model requests, tool execution, checkpoints or retry semantics while reducing AI database writes.
- No new runtime dependency is needed. No GPU encoder rewrite without measurements.
- Work in the user-requested new branch in the current clean checkout; retain the existing build caches.
- All changes remain on this branch. Publication is outside this implementation task.

## Review focus

- Cached image export preserves original bytes, MIME detection, stream ownership and cancellation.
- RSS discovery retains partial/failure behavior, cancellation and the presenter's feed cache; parallel probes are bounded.
- AI persistence retains optimistic messages, stable positions, support parts, checkpoint atomicity and recovery.

## Tasks

### Task 1: Network reuse and RSS simplification

Files: feature/subscription RSS service, source detection data source/presenter and tests; social/bluesky mapper and facets tests.

- [x] Add regression coverage for repeated handles, RSS single-response parsing, detection cancellation and bounded concurrency.
- [x] Reuse fetched feed metadata for icons; centralize feed/web/instance detection with injected operations and retain UI feed cache.
- [x] Bound RSS source probes to 3 and resolve repeated Bluesky handles once per parse; preserve facet order/offsets.
- [x] Run subscription and Bluesky JVM suites; review and commit.

### Task 2: Android image export, Ugoira reuse and preview helper

Files: app media viewer/download manager/Ugoira encoder/PostActionLayoutScreen and app tests.

- [x] Cover file export bytes, MIME and error behavior using existing download tests.
- [x] Stream a cached image file to the selected output; avoid a full-file ByteArray.
- [x] Reuse Ugoira output bitmap, Canvas, Paint, Rect and row pixel buffer across frames; preserve frame dimensions, alpha background, YUV strides and cleanup.
- [x] Replace Android's duplicated preview action functions with PostActionLayoutPreviewHelper.
- [x] Run affected Android tests and compilation; review and commit.

### Task 3: Incremental AI history and common callbacks

Files: feature/agent history provider/DAO and presenter helpers/tests.

- [x] Add behavioral tests for unchanged history, append, changed last-message support parts, optimistic messages and checkpoints.
- [x] Compare persisted message values and write only changed/new rows; avoid re-decoding old messages where stable IDs allow it. Keep transactions and persisted model boundaries.
- [x] Extract shared history callbacks for the four Agent presenters without collapsing their contexts or auto-run policies.
- [x] Run agent JVM tests; review and commit.

### Task 6: Integration

- [x] Review the whole branch and resolve substantive findings.
- [x] Run changed module suites, app tests, Pager/refresh regression tests, Android assembly.
- [x] Record exact verification and any environment limitations; confirm clean branch and final commits.

## Verification and completion — 2026-11-06

Implementation is committed on `perf/reduce-redundant-work`. No application version, application ID, signing configuration, model policy, dependency version, or publication target was changed.

### Results

| Check | Result |
| --- | --- |
| Subscription JVM suite | 69 passed, including one-response XML/HTML discovery, bounded probes, shared icons, cancellation and complete presenter cache |
| Bluesky JVM suite | 127 passed, including repeated handles and Unicode byte ranges |
| Agent JVM suite | 169 passed, including SQLite write counts, optimistic reconciliation, support cards, checkpoints and recovery |
| Android unit suite | 96 passed; PNG/GIF checks use Robolectric native graphics to exercise actual MIME decoding |
| Pager / refresh regression suites | 2 rotation tests and 4 refresh tests passed |
| Android build | `:app:assembleDebug` and `:app:compileDebugAndroidTestKotlin` passed |

### Review and implementation adjustments

- Independent review covered agent persistence and callbacks, RSS cache publication/order/cancellation, Android export ownership/MIME and frame reset.
- Shared RSS icon jobs are scoped to their discovery callers; failed discovery cancels outstanding icon work before instance fallback.
- Android test setup was corrected to use actual graphics decoding and actually revoke previously granted directory permission. The support-card persistence fixture now cites the card, matching existing message rendering rules.

### Reproduction and evidence

- Gradle used JDK 25 and Gradle 9.8.2 with the existing local network init script. Main-checkout Gradle jobs were serialized. The existing `kmpPartiallyResolvedDependenciesChecker` diagnostic was excluded, matching prior repository builds.

### Remaining limits

- Ugoira instrumentation compiled, but codec/color/timestamp behavior was not run on a device. An emulator in use by another session was left untouched.
- No frame-rate or end-to-end latency percentage is claimed. Verified reductions are reduced SQLite writes, deduplicated requests and reused/bounded image buffers.
- No release was published and no application was installed as part of this branch implementation.
