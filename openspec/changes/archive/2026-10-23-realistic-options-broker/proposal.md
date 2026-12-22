# Proposal: realistic-options-broker

## Why

Options today feel thin: one expiry at the bell, ATM ±3 strikes, auto-settle only. Players get no expiry choice, no bid/ask, and no way to exercise — the two decisions that make real option trading (and WST 2001's short-expiry reinvest loop) fun.

## What Changes

- **Multi-expiry chains:** 3 expiries per round (soon / mid / bell), each cash-settled at its own tick. Symbols carry expiry (e.g. `NVDO-C640-E1`).
- **Manual exercise:** American-style cash exercise any time before expiry at intrinsic value; closes position immediately. Auto-settle stays as fallback at each expiry (ITM pays intrinsic, OTM lapses).
- **Broker-grade chain UI:** expiry selector, Call/Put toggle, strike ladder with bid/ask, breakeven (`strike ± premium`), ITM badge, and plain-language Greeks-lite (needs +X% by expiry, loses ~Y per minute) behind an advanced toggle.
- **Intuitive guards:** ticket preview shows max loss (longs) / margin lock + unlimited-risk warning (shorts); Exercise button with intrinsic preview and confirm.

## Capabilities

### New Capabilities
- `options-exercise`: manual cash exercise of an open option position at intrinsic value before expiry, with validation (position exists, positive qty, still listed) and settlement event.

### Modified Capabilities
- `options`: multi-expiry listing and per-expiry cash settlement (was: single expiry at bell, auto-only).
- `order-ticket`: expiry picker, bid/ask + breakeven ladder, plain-language decay display, exercise action with preview/confirm.

## Impact

- Core: `SeriesLister`, `SeriesSymbols` (expiry suffix), `OptionPricing` (time-to-expiry per leg), `Settlement` (per-expiry settle), `Account` (exercise close), `GameEvent` (Exercise event).
- Runtime/edge: chain API (`/symbols/chain` gains expiry), `RunningRound` quoting per expiry, fill history.
- Web: `ticket.ts` (expiry selector, ladder columns, exercise flow), portfolio outcomes.
- No breaking wire changes: expiry suffix is additive; old single-expiry symbols keep working as bell expiry.
