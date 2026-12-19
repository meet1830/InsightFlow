# InsightFlow contributor instructions

Build an independent, backend-focused Java full-stack analytics application with Spring Boot and Spring AI. Deliver the four cumulative milestones in the 2.0 roadmap. Keep the first release simple and teach production engineering through each feature. The developer owns scope, architecture, technology selection and manual acceptance. Codex owns implementation, automated verification, documentation and the learning handoff.

## Start or resume a session

Every session, read these files in order from the repository root.

1. `AGENTS.md` defines the working agreement.
2. `docs/REQUIREMENTS_2.0.md` defines the product, learning goals, requirements R1–R6 and engineering baseline.
3. `docs/ROADMAP.md` defines milestones M1–M4, feature outcomes, dependencies and demonstration checks.
4. `docs/PROGRESS.md` records the current stage, outstanding decisions, blockers and next action. Follow its active feature link and resume at the recorded stage.

If manual acceptance is pending, surface the checklist and unresolved issues. When asked to pick the next feature, respect the tracker's next action and choose the first unblocked roadmap entry in the current milestone. Check relevant Done records, implementation and tests before proposing changes. A roadmap entry never authorizes coding or cleanup.

Keep `docs/REQUIREMENTS.md` as the original comparison baseline. Historical feature records preserve prior work and do not override newer product decisions. For DataAgent examples start with `docs/DATAAGENT_REFERENCE.md`. Inspect linked sources or `../DataAgent` only for unanswered questions. Keep DataAgent read-only and write independent code.

## Work one feature at a time

Use these statuses in the tracker. Keep one permanent `docs/features/Fxxx-name.md` per feature. Create it when discussion starts, never for the entire backlog in advance.

1. **Backlog → In discussion.** Link the feature from the tracker. Record its milestone and requirement IDs. Document its goal, exclusions, dependencies, observable acceptance criteria and relevant alternatives. Explain the trade-offs and recommend an approach. Ask only for decisions needed now.
2. **Approved.** Record the developer's explicit design approval and rationale before coding. Recommendations in the requirements are proposals until approved. Reuse approved decisions unless new evidence or changed requirements justify revisiting them.
3. **In development.** Implement the approved scope end to end. Handle routine implementation choices independently. If a new architectural decision arises, explain its impact and pause only the affected work for discussion.
4. **Awaiting manual testing.** Run the relevant checks, fix failures and review the diff. Record implementation highlights, actual verification results, limitations and the manual checklist. If blocked, record what remains unverified and why.
5. **Changes requested.** Reproduce reported issues, fix them, add regression coverage where appropriate and repeat verification. Update the same feature record.
6. **Done.** Only after the developer explicitly accepts the feature, record acceptance and move its link to Done in `PROGRESS.md`. Keep the file at its original path. Record remaining technical debt and the next action.

## Git workflow

Use one local Conventional Commit per accepted feature, including its implementation, tests and updated records. Include the feature ID in the subject. Review the staged files and exclude unrelated changes and local secrets. Push only when the developer requests it.

## Engineering and verification

- Favor descriptive names, straightforward control flow and explicit SQL columns. Keep responsibilities focused, explain non-obvious decisions and name tests by behavior.
- Follow the approved stack and repository conventions. Keep module responsibilities clear. Introduce dependencies for a concrete use case and avoid unrelated refactors.
- Enforce permissions and data scope in application services. Treat model output and retrieved content as untrusted. Validate every generated query and correction before execution, use restricted analytics credentials and keep secrets and sensitive data out of logs and fixtures.
- Test success, failure and access boundaries. For API or streaming changes, check both producer and consumer. Run affected builds, tests and configured quality checks. Use deterministic model fixtures in normal CI and keep live model evaluation separate.
- Record commands and outcomes accurately. Distinguish passed, failed and skipped checks. Report only measured performance and AI quality figures with their test conditions.

## Handoff and documentation

Give the developer reproducible setup steps, inputs, expected results and a relevant failure experiment. Include a brief walkthrough of the implementation, the main trade-off and an interview question the developer should be able to answer.

Keep `PROGRESS.md` current at each transition so a fresh session can resume without chat history. Keep detailed decisions, contracts, tests and learning notes in the feature record. Update `docs/REQUIREMENTS_2.0.md` for approved product or design changes and `docs/ROADMAP.md` for changes to feature scope, dependencies or order. Preserve IDs and existing feature paths. Reserve `DATAAGENT_REFERENCE.md` for verified findings about the original project.
