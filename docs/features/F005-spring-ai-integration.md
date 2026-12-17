# F005 — Spring AI integration

**Done · Accepted on 2026-12-17**

## Goal and dependencies

Prove that the backend can send a versioned prompt to one provider, decode a typed response and report failures safely. Follow the [Core requirements](../REQUIREMENTS.md#3-v01-core) and [F001 package boundaries](F001-project-foundation.md). Retain the Java 25 and Spring Boot 4.2.0 baseline.

Use a synthetic integration test to exercise the adapter. No user-facing endpoint, additional runtime classification call, database access or tool calling. F006 owns planning and correction. F007 owns authorization of plans and SQL execution. F008 owns the workspace and streaming.

## Approved provider and models · 2026-12-17

The developer chose the Google Gemini Developer API to use an existing free plan. Use `gemini-3.5-flash-lite` for chat. Defer `gemini-embedding-001` until retrieval needs embeddings. F005 adds no embedding client or indexing.

The original `gemini-2.5-flash-lite` returned HTTP 200 for model metadata but rejected generation with HTTP 404 for new users. The developer approved switching to 3.5 Flash-Lite if available on the free tier. [Google’s pricing](https://ai.google.dev/gemini-api/docs/pricing#gemini-3.5-flash-lite) lists free standard input and output. The live test confirmed generation. No automatic fallback.

[Google’s availability notice](https://ai.google.dev/gemini-api/docs/deprecations) lists May 14, 2028 as the embedding model shutdown date. Recheck embedding availability before indexing. Use synthetic examples only for live verification given [free-tier data use](https://ai.google.dev/gemini-api/docs/pricing).

## Approved custom gateway · 2026-12-17

The developer approved an internal `ModelGateway` interface in the analysis feature. `SpringAiModelGateway` wraps Spring AI’s `ChatClient`. The extra interface lets planning tests substitute a fake and keeps prompt handling, typed decoding, timeouts, usage reporting and failure mapping in one place.

Callers select an application-owned prompt version, supply data and name the expected Java response type. The adapter renders classpath templates, separates instructions from untrusted input, requests structured output and checks the decoded record. Neither schema compliance nor model text authorizes an action.

## Approved runtime and testing policy

- Disable live calls by default. When enabled, require a backend-only API key at runtime. Keep the model ID configurable.
- Make one attempt with a 30-second timeout and no automatic retry. This conserves free-tier quota but exposes transient failures to the caller. Record prompt version, model, elapsed time, outcome and optional token counts. Omit prompts, replies, secrets and raw provider errors.
- Use a fake gateway for callers and a local HTTP stub for the real adapter. Run a separate opt-in live test to verify credentials and provider compatibility without exposing a public chat route.

## Observable acceptance criteria

- Normal Maven verification and Compose startup require no model key or external model traffic. Disabled calls fail explicitly. Enabling live mode without credentials gives a sanitized configuration error.
- A test-only prompt asks for the region in “Show sales in Maharashtra”. Verify the outgoing versioned template and schema against the stub and decode a record with region Maharashtra. The opt-in live test uses the same synthetic example.
- Reject malformed JSON, missing fields, unexpected instructions in extra fields and refusals. Simulate authentication failure, rate limiting, timeout and provider outage. Verify distinct safe outcomes and a single attempt per call.
- Verify duration and outcome on success and failure, preserve missing usage as unknown and check logs for fixture secrets and content. Keep Spring AI imports out of analytics and public APIs. No model response can trigger SQL.

## Implementation and verification · 2026-12-17

Spring AI 2.1.0 compiled with Java 25 and Spring Boot 4.2.0. Direct chat and Google GenAI dependencies let `GeminiConfiguration` create a managed SDK client only when enabled. The SDK timeout is 30 seconds. Both retry policies allow one attempt. A transient outage can therefore fail the operation without consuming further quota.

The caller supplies a versioned prompt descriptor and input. `SpringAiModelGateway` loads the instructions from the classpath, sends the input as a separate message and derives the provider schema from the response type. It requires a completed generation and decodes JSON locally with strict record checks. Failure categories and structured log fields keep provider details out of exceptions. Omit token counts when the integration reports no usage. The example prompt lives in test resources only. F006 supplies the first application prompt.

The HTTP stub showed that the SDK transmits `responseJsonSchema`. The original test expected `responseSchema` and was corrected against the captured request. The stub covers invalid and extra fields, duplicate keys, trailing JSON, refusals, authentication, missing model, quota, timeout and outage. The simulated timeout uses 500 ms. No database or user-facing interface changed.

- Live `./ops/scripts/test-gemini.sh` on 3.5 Flash-Lite received HTTP 503 on the first run. A separate invocation passed one synthetic region assertion with 25 input and 11 output tokens. This checks connectivity and decoding only.
- Passed `./mvnw -ntp spotless:apply clean verify` in the backend. All 31 tests passed with no skips, including 11 gateway tests and the existing architecture checks. Spotless passed after reformatting edits and JaCoCo generated its report.
- Passed `./ops/scripts/smoke.sh` with default AI settings, including backend outage and recovery. Shell syntax, whitespace and a check for the local key in changed files passed.
- Hosted CI and broader model quality evaluation remain outside this local check.

## Manual checks

1. With Java 25, run `(cd backend/insightflow-app && ./mvnw -ntp -Dtest=SpringAiModelGatewayTest test)`. Expect success without a key. The stub produces intentional failure outcomes. Check that model events include duration and outcome without prompt or reply content.
2. Follow the [Gemini setup](../../README.md#gemini-chat-integration). Run `./ops/scripts/test-gemini.sh` and look for `region-v1`, `gemini-3.5-flash-lite`, SUCCESS and one passing test. The assertion verifies Maharashtra. There is no UI step.
3. For a failure experiment, run `(cd backend/insightflow-app && ./mvnw -ntp -Dtest=SpringAiModelGatewayTest#classifiesSingleAttempt test)`. Expect one request per case, including RATE_LIMIT for 429, MODEL_UNAVAILABLE for 404 and TIMEOUT for the delayed stub. No live quota is used.

**Interview question.** Why validate a response locally after supplying a JSON schema? The provider can refuse, truncate or return unexpected content. A correctly shaped record can still name an unauthorized field. F007 must validate semantics and access before execution.

## Acceptance · 2026-12-17

The developer explicitly accepted the Gemini gateway and its verification results. F006 will use the gateway for structured query planning and define when a malformed plan can be corrected. Keep transient provider retries deferred to F015. The gateway currently groups all non-STOP completions under `REFUSED`, including truncated output. Revisit that distinction when defining the F006 correction policy.
