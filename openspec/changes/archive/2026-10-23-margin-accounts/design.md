# Design: margin-accounts

## Context

See `proposal.md` for why. Current state: `Account.buyingPower()` is
`cash − lockedMargin` (`Account.java:82-83`); stock buys are cash-capped in
`OrderValidator`; `MarginManager` already detects maintenance breach and
liquidates most-levered-first for margined books. No debit, interest, or
borrow concepts exist. Builds after `realistic-options-broker`.

## Goals / Non-Goals

- Goals: Reg-T cash margin for stocks (50% initial, 25% maintenance),
  deterministic daily interest, borrow-gated shorts with fees, debit-first
  sale proceeds.
- Non-goals: portfolio-margin netting, options-spread margin relief, real
  calendar day-count (rounds are intraday ticks — a "day" is a fixed tick
  stride), variable rate curves.

## Decisions

1. **Debit lives on `Account`, interest is a log event.** Debit + accrued
   interest are account fields; each day-stride posts `InterestPosted`
   (rate × debit) from seed + tick so replay stays exact. Rationale: money
   state already replays through the event log; no wall-clock needed.
   Alternative (compute lazily at read) rejected: hides cost from history.
2. **Initial check in `OrderValidator`, maintenance in `MarginManager`.**
   Stock buys gain an initial-margin branch (50% of cost ≤ buying power);
   maintenance reuses the existing check/liquidate path extended to margined
   equities. No parallel risk system.
3. **Buying power = cash + marginAvailable − lockedMargin.** marginAvailable
   derives from collateral value ÷ 2 (50% rule) minus debit; shorts' borrow
   fees accrue like interest. Single formula, old cash-only behavior falls out
   when debit is zero.
4. **Borrow availability is bank data, not live desk.** Seed universe flags
   per name: borrowable / hard-to-borrow (fee multiplier) / unborrowable;
   banks publish one fee schedule applied by flag. Rejected live inventory:
   in-deterministic and invisible to the player.
5. **Rates per preset, published per bank.** ARCADE (lenient), REALISTIC
   (50%/25%), HARDCORE (tighter) in `RealismPreset`; banks layer their own
   interest/borrow fees so bank choice matters.

## Risks / Trade-offs

- [Debt beyond capital] → Mitigation: initial cap + maintenance liquidation
  + existing risk-floor flatten jointly bound loss near capital.
- [Interest makes bots unprofitable] → Mitigation: bot sizing uses the same
  buying-power formula; rates tuned in calibration like maker spreads.
- [Scope creep into options margin relief] → Excluded explicitly; options
  keep contract margin, no cross-margining in v1.

## Migration Plan

1. Core: account debit/interest → validator initial check → manager
   maintenance on equities → borrow flags/fees → preset rates.
2. Edge/runtime: bank terms API, bot sizing, wire events.
3. Web: ticket borrow preview, portfolio margin display.
4. Rollback: preset flag disables margin buys (cash-only as today); debit
   paths dormant when no margin order flows.

## Open Questions

- None blocking. Exact day-stride length and fee numbers land in
  implementation/calibration without changing specs.
