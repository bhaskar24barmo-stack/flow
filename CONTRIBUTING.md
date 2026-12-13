# Contributing to WhisperFlow AI

Thank you for contributing to WhisperFlow AI. Please follow these conventions so changes remain small, secure, testable, and easy to review.

## Branch Naming

- `main` — stable, deployable branch. **Never force-push to `main`.**
- `feat/<short-description>` — new features or capabilities (e.g., `feat/ime-fallback`, `feat/backend-transcribe-route`)
- `fix/<short-description>` — bug fixes (e.g., `fix/overlay-drag-bounds`, `fix/rls-policy-check`)
- `docs/<short-description>` — documentation-only updates (e.g., `docs/secrets-guide`)
- `chore/<short-description>` — CI, dependency updates, or tooling maintenance (e.g., `chore/android-ci-cache`)

## Commit Conventions

Use [Conventional Commits](https://www.conventionalcommits.org/):

```text
<type>(<optional-scope>): <short imperative summary>
```

Common types:
- `feat`: user-facing feature
- `fix`: bug fix
- `docs`: documentation changes
- `refactor`: code restructuring without behavior change
- `test`: adding or updating tests
- `chore`: build, CI, or dependency maintenance
- `ci`: GitHub Actions or workflow updates

Examples:
- `feat(android): add editable preview bubble before text insertion`
- `fix(backend): enforce rate limiting on /api/transcribe`
- `docs: document Android release keystore secrets`

### Commit Hygiene
- Keep commits **small, focused, and reviewable** (one logical change per commit).
- Never commit `.env*` files (except `.env.example`), `local.properties`, keystores (`*.jks`, `*.keystore`), or API keys.
- **Never force-push to `main`.**

## Development Workflow

1. **Plan first**: Write a brief plan before making non-trivial changes.
2. **Respect module boundaries**: Keep `/android`, `/backend`, `/supabase`, and `/docs` cleanly separated.
3. **Verify locally before opening a PR**:
   - **Android**:
     ```bash
     cd android
     ./gradlew lintDebug testDebugUnitTest assembleDebug
     ```
   - **Backend**:
     ```bash
     cd backend
     npm ci
     npm run typecheck
     npm run lint
     npm test
     npm run build
     ```
4. **Update documentation**: Update `README.md` and `/docs` whenever setup steps, environment variables, or app behavior change.

## Privacy & Security Requirements

Every pull request must uphold WhisperFlow AI's core privacy guarantees:
- No hardcoded secrets anywhere in the repository.
- Android must never contain AI provider keys or `SUPABASE_SERVICE_ROLE_KEY`.
- No silent microphone recording; a visible indicator must be shown whenever the microphone is active.
- Never read or type into password or sensitive fields.
- Dictation history remains on-device unless the user explicitly opts in to sync.

## Physical Device Testing (Android)

Changes touching Android overlay UI, microphone capture, foreground services, roaming behavior, or accessibility insertion **must** include the physical-device test checklist in the PR description and be marked `"needs device test"` until verified on real hardware.
