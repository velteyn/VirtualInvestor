# Tasks

## 1. Manual page scaffold and entry points

- [x] 1.1 Add `web/manual.html` plus a dependency-free content module and register the page as a Vite multi-page input, and verify `npm run build` emits the manual page.
- [x] 1.2 Add Manual anchors (`target="_blank" rel="noopener"`) to the launch pad and the lobby header, and verify a DOM test shows both entries and that activating one leaves game state intact.
- [x] 1.3 Style the manual with anchor navigation readable on desktop and mobile, and verify the built page renders all top-level sections with working anchors.

## 2. Manual content

- [x] 2.1 Write the getting-started and trading-basics sections (register, bank, approval, login, lobby/rooms, order types, ticket, bid/ask, buying power, fills, closing) source-checked against current UI, and verify a DOM test asserts each section heading exists.
- [x] 2.2 Write the stocks, futures and options sections (symbol conventions `XXX-F`, `-E1`/`-E2`/bare=bell, strikes, premium, breakeven, exercise, settlement) source-checked against `docs/market-rules.md` and the options/futures specs, and verify every rule number matches its source.
- [x] 2.3 Write the margin/market/costs sections plus glossary and FAQ (50%/25%, debit interest, calls, liquidation, borrow fees, books/makers/rivals/news/halts, fees, P&L, bell flattening) source-checked against the margin spec and market rules, and verify every rule number matches its source.

## 3. README and final verification

- [x] 3.1 Add the README player-manual section linking the in-game Manual entry with per-chapter summaries, and verify install/run content is untouched and links resolve.
- [x] 3.2 Run the full web verification (`npm run build` plus web tests) and re-check manual rule numbers against sources, and verify everything is green.
