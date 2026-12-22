# Proposal

## Why

New players land on the login/lobby with no discoverable guide: what stocks,
futures and options are, how to trade them, and what margin does to an
account. The README is developer-oriented (install/run) and the rules live in
`docs/market-rules.md`, which players never see in-game. A handy in-product
manual raises first-session success without touching game flow.

## What Changes

- A **Manual** entry point on the game main pages (launch pad and lobby
  header) that opens the complete online manual in a **separate browser tab**
  (`window.open`, `target="_blank"` + `noopener`) so it never interferes with
  the live terminal, reconnects, or round state.
- A new **game manual view** (static client-side content, no new server API)
  with sections:
  - Getting started: register, bank choice, approval, login, lobby, rooms,
    single-player start.
  - Trading basics: market/limit/stop/stop-limit orders, ticket, bid/ask,
    buying power, fills, closing positions.
  - Stocks: shares, long vs short, proceeds, borrow flags.
  - Futures: `XXX-F` one series per underlying, 20% locked margin,
    mark-to-market, cash settle at the bell.
  - Options: calls/puts, strikes (ATM ±3), expiries E1/E2/bell (`-E1`/`-E2`
    suffix, bare = bell), premium, bid/ask, breakeven, exercise at intrinsic,
    per-expiry cash settle.
  - Leverage and margin: 50% initial / 25% maintenance, debit + daily
    interest, margin calls and riskiest-first liquidation, short-borrow fees
    and restricted proceeds.
  - Market around you: order books, market makers, rival bots, news wire,
    circuit breakers/halts, determinism (same seed, same market).
  - Risk and costs: fees, realized P&L, settlement/flattening at the bell.
  - Glossary + FAQ.
- Manual content sourced from `docs/market-rules.md` and the
  options/margin/futures specs; concise plain language first, broker terms in
  parentheses.
- **README.md updated** at the end: player-oriented manual pointer plus short
  section summaries and links, keeping install/run instructions intact.

## Capabilities

### New Capabilities

- `game-manual`: in-game manual content, navigation entry point, and
  separate-tab presentation.

### Modified Capabilities

- None — no existing spec behavior changes; purely additive UI + docs.

## Impact

- Web: launch pad + lobby header entry point, new manual view/page, styles,
  DOM tests. No server, protocol, or engine changes.
- Docs: README.md player section; cross-links to `docs/market-rules.md`.
