## Summary

<!-- Briefly describe what this PR changes and why. -->

## Scope

- [ ] `/android`
- [ ] `/backend`
- [ ] `/supabase`
- [ ] `/docs` or CI/config

## Verification Checklist

- [ ] **Tests**: Relevant unit/integration tests pass (`./gradlew testDebugUnitTest` and/or `npm test`).
- [ ] **Lint & Typecheck**: Lint and type checks pass (`./gradlew lintDebug` and/or `npm run lint` + `npm run typecheck`).
- [ ] **Build**: Build succeeds (`./gradlew assembleDebug` and/or `npm run build`).
- [ ] **Docs**: `README.md`, `.env.example`, and `/docs` updated if setup, env vars, or behavior changed.
- [ ] **Privacy & No Secrets**:
  - [ ] No hardcoded API keys, tokens, keystores, or `.env` files committed.
  - [ ] Android contains zero AI provider keys and zero `SUPABASE_SERVICE_ROLE_KEY`.
  - [ ] No silent recording; visible microphone indicator preserved.
  - [ ] Password / sensitive fields are skipped and never read or typed into.

## Physical Device Checklist (Required if Android UI / Service / Accessibility Touched)

> If these were not run on a physical phone yet, mark the PR **"needs device test"** and do not claim hardware verification.

- [ ] Overlay permission granted; floating character renders and drags cleanly across apps.
- [ ] Hold-to-talk microphone capture shows visible active indicator and stops immediately on release.
- [ ] Accessibility insertion types into a standard text field (e.g., WhatsApp/Messages) and respects existing text/selection.
- [ ] Password field dictation is blocked/skipped with user feedback.
- [ ] Clipboard fallback works when Accessibility service is disabled.
- [ ] Roaming / idle sleep & wake transitions behave as expected without ANRs or crashes.
