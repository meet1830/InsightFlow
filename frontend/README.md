# InsightFlow frontend

The React client uses strict TypeScript, Vite, Tailwind CSS and CSS Modules. Start with the [local development instructions](../docs/DEVELOPMENT.md#develop-locally) for the backend, identity provider and Vite proxy. From this directory, run `npm ci` after checkout, `npm run dev` for development and `npm run verify` before handoff.

## Where to make a change

| Responsibility | Start here |
| --- | --- |
| Bootstrapping and session-dependent page selection | [App](src/app/App.tsx) and [AccountPage](src/app/AccountPage.tsx) |
| Drawer, header, navigation, appearance and connectivity pill | [app/layout](src/app/layout) |
| Identity, sign-in UI and session revalidation | [features/account](src/features/account) |
| Conversation page and integration with reports | [ConversationWorkspace](src/app/ConversationWorkspace.tsx) |
| Questions, drafts, saved versions, history, evidence and charts | [features/conversations](src/features/conversations) |
| Glossary terms, editing and conflict handling | [features/glossary](src/features/glossary) |
| Team access and membership changes | [features/team](src/features/team) |
| Report selection, protected reads and PDF generation | [features/reports](src/features/reports) |
| Shared controls and HTTP infrastructure | [components/ui](src/components/ui) and [lib](src/lib) |

## How a follow-up works

1. [QuestionComposer](src/features/conversations/components/QuestionComposer.tsx) emits the submit event. The workspace connects it to [useConversation](src/features/conversations/hooks/useConversation.ts).
2. The hook builds the revision command. The latest known version detects stale writes. The selected base version identifies the branch to continue. [conversationApi](src/features/conversations/api/conversationApi.ts) sends the command with CSRF protection and verifies the saved response.
3. [loadTimeline](src/features/conversations/api/loadTimeline.ts) reads parent links and missing answers. [conversationTree](src/features/conversations/model/conversationTree.ts) calculates which versions to show. Switching branches must never repeat an analysis.
4. [ConversationTurn](src/features/conversations/components/ConversationTurn.tsx) renders a saved question and its evidence. The app supplies the report action as a child. Reports use the [reporting contract](src/features/conversations/reporting.ts) to reread authorized versions and transfer the selected chart kind to a fresh per-download map. PDF code receives that map explicitly.

## Boundaries and conventions

- Compose features in `app/`. A feature owns its components, hooks, API calls and contracts. Add a folder when there is code for it. Only reports currently need a cross-feature import, through `@/features/conversations/reporting`.
- Shared code in `lib/` and `components/` cannot depend on app pages or features. Keep pure model functions independent of React and browser state. Keep endpoint paths and transport options in feature API modules. Use [apiFetch](src/lib/http/apiFetch.ts) for application API requests. Health probes and static assets have separate lifecycles.
- Validate server responses at the boundary. Preserve owner checks on the server. Handle expiry, cancellation and stale responses explicitly. Never retry a submission automatically. Keep private drafts in memory and clear them on identity changes.
- Use one named React component per PascalCase TSX file. Use one custom hook per camelCase `useSomething.ts` file. Name callback props `onAction` and event handlers `handleAction`. Keep private props and small helpers with their owner. Group related domain contracts in descriptive `.types.ts` files. Prefer named exports and type-only imports. The lazy SQL viewer uses a default export. Keep shadcn primitive filenames consistent with its configuration.
- Use `@/` for imports outside the current directory. ESLint checks static feature boundaries, restricted presentation imports, type imports and React hooks. Register new features in [eslint.config.js](eslint.config.js). Review dynamic imports separately. Keep SQL formatting, chart rendering and PDF generation lazy.
- [index.css](src/index.css) imports Tailwind, [theme tokens](src/app/styles/theme.css), [global rules](src/app/styles/globals.css) and shared controls. Use Tailwind utilities for simple layout. Keep complex layout and responsive rules in a nearby `.module.css` file. Use semantic attributes for DOM queries. CSS Modules generate class names during the build.
- Put focused tests beside the unit they exercise. Keep workflows involving multiple features in `app/*.integration.test.tsx`. Use synthetic responses and restore mocks after each case. Include failure and access boundaries.

## Verification

`npm run verify` runs type checking, lint, Prettier, Vitest and the production build. For a focused run, use `npm test -- src/features/conversations/api/conversationApi.test.ts src/app/Versions.integration.test.tsx`. Browser checks are separate. Follow the [F024 manual checklist](../docs/features/F024-email-delivery.md#frontend-refactor-manual-checklist) for layout, session recovery and downloads.
