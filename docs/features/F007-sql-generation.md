# F007 — SQL generation

M1 · Ask and verify · R2, R3 · Done · 2026-12-21

Depends on accepted [F005 schema discovery](F005-schema-discovery.md) and [F006 model integration](F006-model-integration.md). On 2026-12-21 the developer explicitly approved both recommendations below and authorized implementation.

## Goal

Given an analyst's question and current metadata, produce one inspectable PostgreSQL candidate or ask one focused clarification when the answer depends on a missing definition. Demonstrate detail lookups, filters, stable ordering and newly discovered projections without question-specific Java branches.

## Approved design

1. An internal Java service checks analyst access before discovery or model use. Reject blank questions. Call `SchemaDiscovery.discover()` once per request. Stop before model use if discovery fails or returns no tables.
2. Send the question and compact JSON metadata for all eight synthetic tables, including qualified names, columns, types, comments, keys and relationships. Include newly discovered objects automatically. Keep untrusted input separate from the versioned `sql-generation-v1` instructions. Send no sample rows, identity details or credentials.
3. Make one typed `ModelGateway.generate` call under F006's deadline. Ask for explicit columns, qualified tables, stable ties and separate data values. Map the response record into mutually exclusive outcomes.
   - **Candidate** carries nonblank SQL with JDBC positional placeholders, ordered typed values and any assumptions. For example, “Latest five orders” could yield `SELECT id, placed_at, status FROM public.orders ORDER BY placed_at DESC, id DESC LIMIT ?` with integer 5.
   - **Clarification** carries a nonblank question with no SQL or values. For “Most ordered products”, ask whether to count units or distinct orders.
   - **Failure** preserves discovery or gateway failure categories. Treat mixed, empty or malformed replies as invalid output. Keep F006 call metadata when available. Never log questions, SQL, values or raw replies.
4. Treat even a well-formed candidate as untrusted. F008 checks syntax, supported operations, objects against fresh metadata and parameter compatibility. F009 binds and executes validated queries only. F007 has no execution path.

## Approved trade-offs

- **Schema context.** Use the full small snapshot. Selecting tables first saves tokens as the catalog grows but can omit a new column or a relationship. Revisit selection when input size or measured cost warrants it.
- **Response contract.** Use typed parameters and a distinct clarification outcome now. Plain SQL text is simpler to generate but leaves later code to recover values from literals and distinguish follow-up questions from SQL. The typed contract adds checks for inconsistent fields and value types.

Defer parser choice and supported SQL grammar to F008, workspace and HTTP to F010, glossary and conversational follow-up to M2, analytical correctness to F015 and repair to F018.

## Acceptance checks

1. With offline provider fixtures, inspect the outgoing question and metadata and decode the latest-five example through the real gateway adapter. Verify tie-breaking and the separate limit value.
2. Add a synthetic column to orders as the fixture owner. Ask for it and verify the next prompt includes it and the fixture candidate projects it. Drop it and verify it disappears from the next prompt without restart.
3. Verify ambiguity returns only a clarification. Simulate mixed output, malformed parameters, timeout and rate limiting. Expect classified failures with no retry or leaked content.
4. Deny anonymous and admin-only callers before discovery or generation. Verify discovery failure prevents model use.
5. Include instruction-like comments and a write statement in a model fixture. Verify comments stay in input and no candidate reaches JDBC. Only discovery reads are expected.
6. Keep normal CI offline. Separately inspect a synthetic live response for a new projection without executing it. Fixtures verify the contract alone and cannot establish Gemini's generation quality.

## Learning question

Why can a typed response with bound parameters still contain an unsafe query, and what must F008 establish before F009 can use it?

## Implementation walkthrough

Follow `generation.api.SqlGenerator.generate` from the analyst check through discovery and JSON serialization to the gateway. Discovery finishes before the model call. The private `Reply` record checks the fields for each outcome during decoding. Spring AI needs optional-field annotations because the required fields differ by outcome. Only the discriminator is always required in the generated schema. The constructor enforces the remaining rules, so a mixed reply becomes `INVALID_OUTPUT`.

`Parameter` converts integers to Java long values and accepts booleans and text. Decimal, date and offset timestamp strings become `BigDecimal`, `LocalDate` and `OffsetDateTime`. Nulls and unsupported types fail decoding. Placeholder count, SQL safety and analytical correctness remain unchecked. An unsafe candidate can reach the caller. There is no database executor or HTTP route in this module.

## Manual checklist

Use JDK 25 from `backend/insightflow-app`. Start Docker for the schema test. The offline checks use a local Gemini HTTP fixture and require no API key.

- Run `./mvnw -Dtest=SqlGeneratorTest test`. In the debugger inspect the candidate in `returnsOrderedParametersAndStableProjection`. Expect descending placement time and ID, one integer value of 5 and prompt version `sql-generation-v1`. Inspect `returnsOnlyClarification` for the units versus orders question.
- For a failure experiment run `./mvnw -Dtest=SqlGeneratorTest#rejectsMalformedReplies test`. Expect one request per case and `INVALID_OUTPUT` for mixed fields and an impossible date. Check the logs for metadata only.
- Run `./mvnw -Dtest=SchemaDiscoveryTest test`. Inspect the two requests in `refreshesPromptAndNeverExecutesCandidates`. The first contains the new column and comment in the user input. The second omits both. The returned DELETE remains untrusted text. Anonymous calls are denied.
- Review the separate live result below or repeat with `GEMINI_API_KEY` exported and `./mvnw -Dtest=SqlGenerationLiveIT test`. One quota-consuming call uses only a synthetic orders table. Expect a projection of sales_channel from public.orders. No generated SQL runs.

## Verification on 2026-12-21

- Initial focused tests misclassified a slow local 429 response as a timeout. Increased the fixture deadline from one to three seconds with a five-second delayed reply. Production retains the F006 deadline. The first full run caught a test matching the system instruction itself. The assertion now checks the complete injected comment.
- Initial live test returned INVALID_OUTPUT. Inspection showed Spring AI required every field even when the prompt required omission. Marked conditional fields optional and added a generated-schema regression assertion.
- Final `./mvnw -o -B -ntp spotless:apply verify` passed all 62 tests with zero failures, errors or skips. Includes PostgreSQL and Redis Testcontainers, architecture checks and offline Gemini fixtures. Spotless, packaging and JaCoCo reporting completed.
- Separate `./mvnw -o -B -ntp -Dtest=SqlGenerationLiveIT test` passed after the fix. One synthetic projection with gemini-3.5-flash-lite and sql-generation-v1 took 2,716 ms with 652 input tokens and 59 output tokens. This checks projection text only. It establishes neither SQL validity nor general model accuracy.
- Reviewed changes and checked whitespace. Frontend checks were skipped because no browser or HTTP contract changed.

## Acceptance

The developer explicitly accepted F007 on 2026-12-21 and will push and merge the branch. Full catalog prompts grow with schema size. Revisit selection if measured costs warrant it. F008 is next for discussion and must validate every candidate before F009 can execute it.
