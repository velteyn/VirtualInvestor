# VirtualInvestor

A self-contained, realistic intraday trading game — free software forever
([GPL-3.0-or-later](LICENSE)). A deterministic market simulation runs on a Java
server; you trade a live market against rival bots and bank market-makers, solo
or with friends in lobby rooms. Sessions are durable and resumable.

![Live terminal — margin portfolio and options expiry ladder](screenshots/screen2.png)
![Terminal at the open](screenshots/screen1.png)

## What you get

- **A market that behaves like one**: 21 spot instruments (20 shares plus the
  VNDX index) and listed derivatives — one future per underlying, plus calls
  and puts at ATM ± 3 strikes across three intra-round expiries (soon, mid,
  and the closing bell), all cash-settled. Laddered order books,
  toxicity-aware market makers that fade and requote, momentum/value/scalper
  rivals, a news-reading hunter and a macro desk that trade headlines with
  human-like delay — plus earnings surprises, rumors that confirm or deny, and
  volatility that clusters.
- **Real trading**: market, limit, stop and stop-limit orders over a live
  socket, fees and buying-power guards, short selling with borrow gates and
  restricted proceeds, Reg-T margin accounts (50% initial / 25% maintenance)
  with daily debit interest and margin calls, circuit breakers, per-symbol
  realized gains and fill history with markouts.
- **Leverage and convexity**: futures with locked margin and mark-to-market
  equity; long/short calls and puts with premium settlement, bid/ask
  breakeven ladders, manual American-style cash exercise at intrinsic value,
  and automatic cash settlement at each expiry — all deterministic and
  replay-exact, all flattened at the bell.
- **A portfolio in sections**: one tab with Shares / Futures / Calls / Puts
  sections — futures show margin and variation, options show strike,
  intrinsic/time split, moneyness and payoff — under a unified account header
  with debit, accrued interest, collateral, and the equity ÷ position-value
  margin ratio.
- **Multiplayer rooms**: lobby with live games, 6-seat rooms, master start,
  backfill bots for empty seats, locked rosters once the clock runs.
- **Deterministic**: same seed, same market — every session is reproducible,
  and bot economics are baselined in `docs/calibration.md`.

## Prerequisites

- Java 21 (JDK) and Maven 3.9+
- Node.js 20+ and npm
- Docker with the Compose plugin (for PostgreSQL)

## Install and run

First time here? `./install.sh` (Ubuntu) or `install.bat` (Windows) does steps
1–4 plus the newsroom weights for you — start with `./install.sh check` (or
`install.bat check`) for a prerequisites report. Or follow along manually:

**1. Database** (required by the server):

```bash
cd infra && docker compose up -d db
```

**2. Server** — from the repo root, install the modules once, then start the edge:

```bash
cd server && mvn -q install -DskipTests
cd edge && VI_ADMIN_PASSWORD=choose-a-password mvn spring-boot:run
```

The API listens on `http://localhost:8080`. `VI_ADMIN_PASSWORD` is the
game-master password (used to approve players and settle rounds early) — pick
your own; without it nobody can approve accounts.

**3. Web terminal** — in a second terminal:

```bash
cd web && npm install
npm run dev
```

Open `http://localhost:5173/`.

**4. Newsroom sidecar** (optional — headlines gain LLM-written stories):

```bash
cd infra && ./narrator/fetch-model.sh   # one-time weights download (~1.9 GB)
docker compose --profile narrator up -d narrator
```

Then start the edge with `VI_NARRATOR=llama` (see `docs/news.md`). Without
the sidecar, headlines publish with template bodies; the market never waits
for prose.

**The easy way** — scripted stack control, both platforms:

| | Ubuntu | Windows |
|---|---|---|
| First-time setup (with sanity `check`) | `./install.sh` | `install.bat` |
| Start everything (db, sidecar, edge, web) | `./run.sh` | `run.bat` |
| Stop everything (data kept) | `./stop.sh` | `stop.bat` |

`run.sh`/`run.bat` take `--no-newsroom` to skip the sidecar. They default to
`VI_ADMIN_PASSWORD=changeme` with a loud warning when unset — set a real one
(launching `mvn spring-boot:run` directly leaves admin login disabled until
`VI_ADMIN_PASSWORD` is set). Logs land in `.run/edge.log` and `.run/web.log`;
the services restart automatically after a Docker daemon restart
(`restart: unless-stopped`).

## Play your first game

1. **Register** on the login page (pick a bank — it sets your fee tariff,
   margin rate, and borrow terms), then approve the account: open
   `http://localhost:5173/admin.html`, log in with your `VI_ADMIN_PASSWORD`,
   and approve the player. The **Manual** link on the login page and in the
   lobby opens the complete player guide in a separate tab.
2. **Log in** → you land in the **lobby**, listing live games.
3. **Single-player session**: pick capital / length / preset and start — the
   terminal opens and the clock runs at once.
4. **Trade** NVDO (or click any watchlist row to chart PEAR, VOLT, TRLL,
   SOCL): set quantity in the ticket, Buy/Sell, Transmit. Use the ticket's
   Shares / Futures / Options modes — futures show locked margin, options
   offer Soon / Mid / Bell expiries over a live strike ladder with premia,
   bid/ask, breakeven and exercise. Previews show the fee, borrow or premium
   before you transmit. New sessions open with a pre-open and auction phase
   — the ticket tells you when the market turns continuous (~2 minutes on a
   30-minute game).
5. Watch **Rivals** (leaderboard), **News** (the wire that moves prices),
   **Portfolio** (positions, margin header, gains, fill history), and
   **Company** (per-symbol profiles).

## Play with friends

1. One player **creates a room** from the lobby (master, seat 1 of 6).
2. Others **join** from the lobby — empty seats backfill with bots.
3. The master **starts**; everyone refreshes into the same live terminal.
4. Late joiners are refused once the clock runs; unstarted rooms expire after
   30 minutes.

## Player manual

The game ships a complete online manual: click **Manual** on the login page
or in the lobby header and it opens in a separate browser tab (the live
game is untouched). Served at `/manual.html` next to the terminal.

- **Getting started** — register, bank choice, approval, login, lobby, rooms.
- **Trading basics** — market/limit/stop/stop-limit orders, ticket, buying
  power, fills, closing positions.
- **Stocks** — long vs short, borrow flags, restricted proceeds.
- **Futures** — `XXX-F`, 20% locked margin, mark-to-market, bell settle.
- **Options** — calls/puts, ATM ± 3 strikes, E1/E2/bell expiries
  (`-E1`/`-E2`, bare = bell), premium, breakeven, exercise, per-expiry
  settle.
- **Margin and leverage** — 50% initial / 25% maintenance, debit interest,
  calls, riskiest-first liquidation, borrow fees.
- **The market around you** — books, makers, rivals, news, halts,
  determinism.
- **Costs and settlement** — fees, realized P&L, bell flattening.
- **Glossary and FAQ**.

## LAN party

LAN players connect freely — no accounts, tunnels, or per-machine setup beyond
a browser:

- Everyone opens `http://<host-lan-ip>:5173/` (e.g. `http://192.168.1.145:5173/`),
  registers, and plays. The web terminal proxies API and socket traffic to the
  game server itself, so **only port 5173** needs to be reachable; the database
  listens on localhost only.
- The host approves accounts at `/admin.html` as usual.
- If a browser shows Vite's `Blocked request` (403), the host's LAN address
  changed (DHCP): add it to `allowedHosts` in `web/vite.config.ts` and
  re-run `npm run dev`.
- The database change above takes effect on the next
  `docker compose up -d db` (data is kept in the `pgdata` volume).

## Configuration

| Setting | Where | Default |
|---|---|---|
| API / game server | `server/edge` | `localhost:8080` |
| Web terminal | `web` (`npm run dev`) | `localhost:5173` (proxies `/api` → `:8080`) |
| PostgreSQL | `infra/docker-compose.yml` | `localhost:5432` |
| Game-master password | `VI_ADMIN_PASSWORD` env | empty (admin login disabled); `run.sh`/`run.bat` fall back to `changeme` |
| Narrator mode | `VI_NARRATOR` env | `template` (also `llama`, `disabled`); `run.sh` uses `llama` with the sidecar |

## Development

```bash
cd server && mvn test          # full server suite (core → edge)
cd server && mvn -pl runtime -am test -Dtest=MarketRealismTest   # market watch
cd web && npm test             # terminal unit tests (Vitest)
cd web && npm run build        # typecheck + production build
```

Docs live in `docs/` (`game-session.md`, `market-rules.md`, `liquidity.md`,
`news.md`, `calibration.md`, …) and planning in `openspec/` (active changes
plus the archive of everything built so far).

```
server/            Maven multi-module server
  core/            deterministic, framework-free market simulation
  game/            round lifecycle, ranking, settlement
  persist/         event log, snapshots, player accounts
  runtime/         the live world loop (bots, toxicity, news wiring)
  edge/            Spring Boot REST + WebSocket edge
  narrator/        LLM sidecar client + template fallback for newsroom prose
web/               TypeScript terminal (Vite + openalgo-charts), admin page, manual page
infra/             docker-compose.yml (PostgreSQL + optional narrator sidecar)
openspec/          specs, active changes, and the archive
```

## Contributing

Bug reports, balance notes with numbers, and small focused pull requests are
welcome — see [CONTRIBUTING.md](CONTRIBUTING.md) for the checks every change
must pass (`mvn test`, `npm test`, `npm run build`), plus the commit and docs
conventions. Please follow the [Code of Conduct](CODE_OF_CONDUCT.md), and
report vulnerabilities privately per [SECURITY.md](SECURITY.md).

## License

VirtualInvestor is free software: you can redistribute and modify it under the
terms of the [GNU General Public License v3.0 or later](LICENSE). Your freedom
to run, study, share, and modify the game cannot be taken away — including by
us. See `LICENSE` for the full text.
