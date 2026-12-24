## Summary

<!-- What does this change do, and why? Keep it to a few sentences. -->

## Layer and ownership

<!-- Check all that apply -->
- [ ] `kotlin/ktpane-ui` (Compose components, theme tokens, fonts)
- [ ] `kotlin/ktpane-sdk` (typed desktop API)
- [ ] `runtime/web` or host bridge (WebView, IME, media, fonts, Tauri)
- [ ] `src/` CLI or `templates/` (project generation, upgrades, capabilities)
- [ ] `website/` or `docs/` (catalog, examples, parameter docs, guides)
- [ ] Tests only

<!-- If this spans layers, briefly explain why they must move together. -->

## Upstream reference (if applicable)

<!-- If inspired by Panel UI or shadcn/ui, link the component and describe what was borrowed
     (composition, tokens, parameters) and what intentionally differs in Compose Multiplatform. -->

## Verification

<!-- CI runs manually via workflow_dispatch. List the exact commands you ran locally and their results. -->
<!-- For UI, focus, scroll, IME, media or host behavior, include concrete positive AND negative cases,
     whether a simulated bridge or a real desktop WebView was used, and remaining untested platforms. -->

- Commands run:
- Manual / browser / desktop checks (before → after, edge cases):
- Untested or intentionally excluded:

## Checklist

- [ ] Public signatures are preserved or a migration is documented; new parameters have defaults and KDoc.
- [ ] Component examples / parameter docs in `website/data/` (and catalog mapping in `website/comparison.py` if relevant) were updated and checked with `website/check.py`.
- [ ] Reusable components contain no app-specific strings, hardcoded business rules or fixed product page sizes.
- [ ] No credentials, personal paths, account details or private text appear in the diff, screenshots or logs.
