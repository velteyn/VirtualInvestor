# Proposal: margin-accounts

## Why

Leverage today comes only from contracts (futures notional, short-option
margin lock) — there is no way to borrow cash to buy stock outright, the core
real-broker loop (borrow → buy bigger → repay → keep gains, minus interest).
Adding Reg-T-style margin accounts closes that gap with one intuitive,
well-understood mechanic.

## What Changes

- **Margin-enabled stock buying:** buy shares up to 2x cash (50% initial
  margin, Reg-T style); the borrowed part books as a debit balance.
- **Daily interest:** debit balances accrue per-bank interest each tick/day,
  posted as a separate line (visible cost of leverage, deterministic for replay).
- **Maintenance + liquidation:** 25% maintenance (per preset); breach triggers
  a margin call event and most-risky-first force-close until restored — reuses
  the `MarginManager` pattern.
- **Short-stock borrow gate:** shorts require the bank's borrow desk to flag
  the name shortable/available, with a per-tick borrow fee while short;
  crowded names can go hard-to-borrow (fee up) or unshortable.
- **Buying-power rewrite:** `cash − lockedMargin` becomes
  `cash + marginAvailable − lockedMargin`, capped by the 50% initial rule.

## Capabilities

### New Capabilities
- `margin-accounts`: cash borrowing against collateral, debit balances, daily
  interest posting, maintenance calls and liquidation, short-borrow
  availability and fees.

### Modified Capabilities
- `participant-risk-limits`: buying-power and sizing rules admit margin debt;
  risk floor counts debit and accrued interest.
- `brokerage`: banks publish margin interest rate, maintenance fraction, and
  short-borrow terms alongside existing fee schedules.
- `portfolio`: account view shows debit, interest accrued, and margin ratios.

## Impact

- Core: `Account` (debit balance, interest accrual), `MarginManager`
  (maintenance on margined equities), `OrderValidator` (initial-margin check
  for stock buys), `RealismPreset` (50%/25% per preset), `GameEvent`
  (MarginCall/InterestPosted/BorrowFee events).
- Edge/runtime: bank terms API gains margin fields; bot sizing respects the
  same limits.
- Web: ticket preview shows borrow amount + interest estimate; portfolio shows
  margin ratio and call warnings.
- Sequencing: builds after `realistic-options-broker` (buying-power change
  lands on the stable options sizing math).
