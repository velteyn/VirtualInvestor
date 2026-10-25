# Design

## Context

See proposal.md for motivation. Current state: the web client is a Vite
single-page app (`web/index.html` → `web/src/main.ts` → launch pad → lobby →
terminal). The launch pad and lobby are full-page mounts (`root.innerHTML`).
The terminal dock already hosts Portfolio/Company/News tabs, but the user
explicitly wants the manual in a **separate browser tab** so it never
interferes with the live game. Content sources exist: `docs/market-rules.md`
plus the options, futures, and margin specs. No server API exists or is
needed for static guide content.

## Goals / Non-Goals

**Goals:**

- One-click Manual entry from the game's main pages (launch pad, lobby).
- Manual opens in a separate browser tab; the game page keeps all state.
- Complete player guide: setup, order types, stocks, futures, options,
  margin, market forces, costs, glossary/FAQ — plain language first.
- README gains a player-oriented manual pointer with section summaries.

**Non-Goals:**

- No in-terminal dock tab, no game-flow changes, no new server API.
- No interactive tutorials or videos; static readable guide only.
- No localization in this change (English only, structured for later i18n).

## Decisions

- **Separate static page (`web/manual.html` + content module), not an
  in-app view.** New Vite multi-page entry rendering static sections with
  anchor navigation. Alternative (in-terminal dock tab like Company) was
  rejected: the user wants it handy *without* touching game layout/state.
  Alternative (external docs site) was rejected: the game is self-contained
  and must work offline from repo-local content.
- **Plain anchor links (`<a href="manual.html" target="_blank"
  rel="noopener">`) as the entry point**, in the launch-pad header area and
  the lobby header next to player status. Chosen over `window.open` calls:
  anchors survive popup blockers, work with keyboard/middle-click, and need
  no JS state. Both entries point at the same built page.
- **Zero server dependency.** The manual page makes no API or socket calls,
  so it renders logged-out, mid-round, or offline. Content is compiled in
  from a single `manual-content.ts` module; rule numbers (50%/25%, 20%
  futures margin, E1/E2/bell) are written next to their source
  (`docs/market-rules.md`, specs) so future rule changes have one place to
  update.
- **README updated last**, after the manual page exists, with a "Player
  manual" section near the top linking the in-game Manual entry and
  summarizing chapters; install/run content untouched.

## Risks / Trade-offs

- [Content drift from engine rules] → Mitigation: each manual section cites
  its source spec/doc; the tasks include a source-check step against
  `docs/market-rules.md` and the options/margin/futures specs.
- [Vite multi-page build config] → Mitigation: add `manual.html` as a
  Rollup input; verify with `npm run build`; keep the manual free of app
  imports (no chart/socket code) so the bundle stays tiny.
- [Popup blockers] → Mitigation: real anchors with `target="_blank"`, not
  script-opened windows.

## Migration Plan

Additive only: new page + two header links + README section. Rollback is
deleting the entry points (manual page is unreachable). No data, protocol,
or config migration.

## Open Questions

None — content outline is fixed by the spec; wording is settled during
implementation review.
