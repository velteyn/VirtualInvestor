# Tasks

## 1. Core symbols and listing

- [x] 1.1 Extend `SeriesSymbols` with `-E1/-E2/-E3` expiry suffix (bare = bell) and verify `SeriesSymbolsTest` covers parse/round-trip plus backward compat
- [x] 1.2 Fan out `SeriesLister` to three expiries with expiry ticks and verify chain tests list calls/puts per strike per expiry
- [x] 1.3 Document the expiry convention in `docs/` and verify the documented symbol examples parse as written

## 2. Pricing and settlement per expiry

- [x] 2.1 Thread per-expiry tenor through `SeriesMarks`/`OptionPricing` call sites and verify `OptionPricingTest` shows near-expiry ≤ far-expiry premium
- [x] 2.2 Scope `Settlement.settleOptions` by expiry and drive it at E1/E2/bell ticks, verifying `SettlementDerivativesTest` settles only the due leg mid-round
- [x] 2.3 Quote and warm up every expiry in `RunningRound`/`WarmupGenerator` and verify `DerivativesDeterminismTest` replay stays exact

## 3. Manual exercise

- [x] 3.1 Implement `Account.exerciseOption` (net-long check, intrinsic credit, close) and verify `AccountDerivativesTest` covers ITM credit, OTM lapse, short rejection
- [x] 3.2 Add `GameEvent.OptionExercised` + codec/persistence and verify `GameEventCodecTest` round-trips it
- [x] 3.3 Expose the exercise command on the socket path with auth and verify an integration test exercises a live position

## 4. Ticket and chain UI

- [x] 4.1 Add expiry selector + per-expiry ladder with bid/ask, breakeven, ITM badge in `ticket.ts` and verify `ticket.test.ts` covers refilter and breakeven math
- [x] 4.2 Add Exercise button with intrinsic preview + confirm and verify the preview/validation tests pass
- [x] 4.3 Add max-loss (longs) and margin-lock + risk warning (shorts) previews and verify guard tests pass

## 5. Integration and rollout

- [x] 5.1 Run `mvn test` (core/runtime/persist/edge) plus web `npm test -- --run` and `npm run build`, all green
- [x] 5.2 Playtest a full round: buy soon-expiry call, exercise ITM early, hold bell-expiry to auto-settle, confirm history shows each outcome distinctly
