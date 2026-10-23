# Tasks

## 1. Core debit and interest

- [x] 1.1 Add debit balance + accrued interest to `Account` with debit-first sale application and verify unit tests cover buy-borrow, repay-on-sale, interest growth
- [x] 1.2 Post deterministic daily `InterestPosted` events from seed + tick stride and verify replay reproduces balances exactly

## 2. Validation and liquidation

- [x] 2.1 Add the 50% initial-margin branch for stock buys in `OrderValidator` and verify over-limit buys reject with a margin reason
- [x] 2.2 Hold short-sale proceeds as restricted collateral (excluded from buying power) with release on cover, and verify tests cover proceeds-restriction plus gain/loss on cover
- [x] 2.3 Extend `MarginManager` maintenance to margined equities (most-risky-first) and verify breach emits a call and flattens to compliance
- [x] 2.4 Wire 50%/25% (per preset) through `RealismPreset` with bank rate overlays and verify preset tests pin the fractions

## 3. Short borrow

- [x] 3.1 Add per-name borrow flags (borrowable / hard-to-borrow / unborrowable) to the universe/bank data and verify unborrowable shorts reject with a borrow reason
- [x] 3.2 Accrue daily borrow fees on short value with history events and verify fee math and hard-to-borrow multiplier in tests

## 4. API, bots, and UI

- [x] 4.1 Publish margin/borrow terms on the bank API and account frames (debit, interest, ratio) and verify the wire carries them
- [x] 4.2 Update ticket preview (borrow amount + interest estimate) and portfolio header (ratio + call warning) and verify web tests cover both
- [x] 4.3 Keep bot sizing on the shared buying-power formula and verify no bot exceeds margin in soak tests

## 5. Integration and rollout

- [x] 5.1 Run `mvn test` (core/runtime/persist/edge) plus web `npm test -- --run` and `npm run build`, all green
- [x] 5.2 Playtest: 2x margined buy → overnight interest post → partial sale repays debit → forced breach liquidates riskiest first
