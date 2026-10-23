# Design: realistic-options-broker

## Context

See `proposal.md` for why. Current state: `SeriesSymbols` encodes
`UNDER-Cstrike` / `-Pstrike` with no expiry; `SeriesLister` emits ATM ±3 per
underlying; `OptionPricing.premium` takes a single years-to-bell; `Settlement`
sweeps all options once at the bell; the ticket ladder filters one chain by
Call/Put (`ticket.ts`). Chain API (`RoundController.chain`) returns the full
listed chain per underlying.

## Goals / Non-Goals

- Goals: 3 intra-round expiries with per-expiry settle, manual cash exercise
  at intrinsic, expiry-aware ticket with bid/ask + breakeven + plain decay.
- Non-goals: multi-leg spreads, physical delivery, assignment of shorts
  (shorts cash-settle symmetrically), live IV/Greeks engine (decay text is
  derived from the existing formula, not a new model).

## Decisions

1. **Expiry encoding: `-E1/-E2/-E3` suffix, bare = bell.** E1 ≈ 1/3 round,
   E2 ≈ 2/3, E3 = bell tick. Rationale: additive, regex-extendable, old
   clients/symbols keep working. Alternative (date strings) rejected: rounds
   are intraday ticks, not calendar days.
2. **Lister fans out, strikes unchanged.** Same ATM ±3 grid per expiry (3x
   series count, ~42 options/equity max). RejectedExpiry-specific widths —
   more realistic but harder to explain in the terminal (WST lesson).
3. **Pricing threads per-expiry tenor.** `yearsLeft(expiryTick)` replaces the
   single years-to-bell in `SeriesMarks`/`WarmupGenerator`/`RunningRound`
   quoting. Pure function stays replay-exact; near expiries naturally decay
   faster with zero model change.
4. **Settlement sweeps per expiry.** `Settlement.settleOptions` gains an
   expiry filter; the round driver calls it at E1, E2, bell ticks. Same
   intrinsic math, same events, scoped by suffix.
5. **Exercise = new account operation + new event.** `Account.exerciseOption`
   (validates net-long, credits intrinsic at current mark, closes) plus
   `GameEvent.OptionExercised` mirroring `OptionSettled`; new `exerciseOption`
   socket command reusing the order auth path. Rejected overloading
   Sell-orders: exercise has no counterparty/fee and needs distinct history.
6. **Ticket reads bid/ask from existing depth.** Ladder already tracks
   per-series marks; extend the touch map to series symbols (makers already
   quote them) for bid/ask columns, falling back to mark/reference. No new
   stream needed.

## Risks / Trade-offs

- [3x series → 3x quotes/books] → Mitigation: makers already quote only
  near-money series; keep the same cap per expiry, refresh cadence unchanged.
- [Replay/log growth] → per-expiry settles are deterministic ticks; exercise
  is an ordered log event like a fill.
- [Old clients send bare symbols] → treated as E3; chain still returns them.

## Migration Plan

1. Core: symbols → lister → pricing tenor → per-expiry settle → exercise op.
2. Runtime/edge: quoting per expiry, chain expiry field, exercise command.
3. Web: expiry selector → ladder columns → exercise flow → previews.
4. Rollback: gate listing to E3-only (single flag) restores today's behavior;
   E-suffixed symbols reject as unknown on old servers.

## Open Questions

- None blocking. Tuning (exact E1/E2 fractions, maker quote depth per expiry)
  can land during implementation without changing specs.
