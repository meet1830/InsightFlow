# F006 — Model integration

M1 · Ask and verify · R3 · Done · 2026-12-21

Depends on accepted [F001](F001-project-foundation.md). On 2026-12-21 the developer chose Gemini with live application calls enabled by default and a free-tier key in the ignored root `.env` file. The developer also approved a dedicated `ModelGateway` interface backed by Spring AI to isolate provider details and support deterministic tests. The developer approved the failure policy on 2026-12-21. F006 moved from Approved to In development.

## Approved model IDs

- Text output uses [`gemini-3.5-flash-lite`](https://ai.google.dev/gemini-api/docs/models/gemini-3.5-flash-lite) for typed responses.
- Embeddings use [`gemini-embedding-2`](https://ai.google.dev/gemini-api/docs/models/gemini-embedding-2). Configure the ID in F006. The typed text example needs no embedding call. Defer vector storage and retrieval to a feature that needs them.

## Goal and scope

Give F007 a way to request a typed response through Spring AI and handle failure without knowing provider details. Demonstrate the contract with a synthetic prompt asking for a short label. F007 owns schema selection, SQL generation and clarification. Validation, execution, UI, streaming and live quality benchmarks remain separate.

## Approved design

- Expose one synchronous internal Java interface. The caller supplies a versioned prompt, separate input and an expected Java record type. Return the decoded value and call metadata or a classified failure. Keep Spring AI types inside the adapter. Direct Spring AI calls would save an interface but spread provider error handling across future callers.
- Use Gemini with a configurable model ID. This avoids local model setup. A local model keeps inputs on the developer machine but adds runtime and hardware requirements. Verify Spring AI compatibility with the existing Boot build before pinning dependencies.
- Enable live calls by default for application requests with synthetic inputs only. Pass `GEMINI_API_KEY` from the root `.env` to the Compose backend only. Document environment setup for direct Java runs. Never call Gemini at startup. Allow explicit disablement. Use test fixtures only in tests. Stub the provider response below decoding so tests exercise the same parsing and validation as live calls.
- Use a configurable 15-second model deadline and one attempt. This bounds waiting and avoids duplicate charges at the cost of surfacing transient failures. The SQL timeout is independent.
- Record prompt version, model ID, outcome, elapsed time and available token counts. Omit prompt bodies, responses, secrets and raw provider errors. Structural validity gives no permission to execute anything.

## Acceptance checks

1. Start without model credentials and run normal CI without external model calls. A request with live calls disabled or a missing key returns an explicit unavailable outcome.
2. Decode a valid fixture into a required nonblank label. Verify reported token counts and distinguish missing usage from zero.
3. Supply malformed JSON, a missing label and a blank label. Each returns invalid output without partial success.
4. Delay a local stub past a short test deadline. Verify a timeout, one attempt and a successful subsequent call. Simulate a provider outage and distinguish it from invalid output.
5. Check duration and outcome on success and failure. Verify sentinel secrets and content stay out of logs and error details.
6. Document a separately enabled synthetic smoke test. Report live verification separately, including when skipped.
7. Distinguish rate limiting from provider outages. Missing credentials allow startup and return unavailable on request.

## Implementation and learning notes

Follow `model.api.ModelGateway.generate` into `model.internal.GeminiGateway`. Spring AI 2.1.0 generates format instructions from the requested record and sends separate system and user messages. Jackson checks the reply shape and Jakarta Validation checks field constraints. Callers must still verify domain rules. The gateway returns a sealed success or failure with metadata. One synchronous call keeps the path straightforward but occupies the caller's thread until completion or timeout.

The SDK timeout applies to transport. Prompt preparation and validation also take time. Spring AI represents missing Gemini usage as all zeros. With a nonempty prompt we treat a zero total as unknown while preserving zero completion tokens when the total is positive. No embedding request or SQL was executed.

**Interview question** — Why disable retries in both Spring AI and the SDK, and how would you prove that a rate-limited request consumed only one attempt?

## Manual checklist

Use JDK 25 from `backend/insightflow-app`. No frontend or database setup is required for these checks.

- Run `./mvnw -Dtest=GeminiGatewayTest test`. Inspect SUCCESS, INVALID_OUTPUT, RATE_LIMITED and UNAVAILABLE logs. Expect metadata only.
- Run `./mvnw -Dtest=GeminiGatewayTest#timeoutAllowsNextCall test`. The stub delays the first reply beyond one second. Expect TIMEOUT followed by SUCCESS and two requests total.
- For a live check, supply `GEMINI_API_KEY` through the IDE environment or export it in your shell. Run `./mvnw -Dtest=GeminiLiveIT test`. Expect one quota-consuming request for “A cotton T-shirt” and a nonblank label validated by the test. The test explicitly uses the approved default model and 15-second timeout.
The application has no public model endpoint.

## Verification

- The initial offline run exposed missing usage reported as zero. Added handling and regression coverage. The first full verification had 17 errors while PostgreSQL was starting. The model tests passed on that run.
- Separate `./mvnw -q -Dtest=GeminiLiveIT test` passed once with the configured key and synthetic input on gemini-3.5-flash-lite. The gateway recorded 2,570 ms, 173 input tokens and 12 output tokens. This single connectivity check does not measure model quality.
- Final `./mvnw -B -ntp spotless:apply verify` passed with 47 tests including 12 gateway cases, no failures, errors or skips. Spotless and JaCoCo completed.
- `docker compose config --quiet` and `bash scripts/smoke.sh` passed with live calls disabled for smoke testing. Live and Compose checks preceded the final numeric-to-text rejection and Surefire isolation changes. The full Maven run covered those changes.
- Reviewed changed files and ran `git diff --check`.

## Acceptance

The developer explicitly accepted F006 on 2026-12-21. Embedding calls remain deferred until a feature needs them. The developer will push and merge this branch before the F007 SQL generation discussion.
