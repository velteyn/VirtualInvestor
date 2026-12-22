/**
 * The complete online game manual: static, dependency-free content.
 * No imports here so the manual bundle stays tiny and the sections stay
 * testable without a server, a socket, or the charting library. Bodies are
 * authored HTML (no user input ever flows through them).
 */
export interface ManualSection {
  id: string;
  title: string;
  body: string;
}

export const MANUAL_SECTIONS: ManualSection[] = [
  {
    id: 'getting-started',
    title: 'Getting started',
    body: `
      <p>Virtual Inve$tor is a live intraday trading game: you trade one session
      (15 minutes to 2 hours) against rival bots and bank market-makers, alone
      or with friends in a lobby room. Same seed, same market — every session
      is reproducible.</p>
      <h3>1. Register</h3>
      <p>On the front page click <b>Register</b>, pick a username and password,
      and choose a <b>bank</b>. The bank is your broker: it sets your fee per
      share, ticket minimum, derivatives rate, margin multiplier, and daily
      borrow fee — compare them before you commit.</p>
      <h3>2. Wait for approval, then log in</h3>
      <p>New accounts need game-master approval. Once approved, log in; the
      first login asks you to set your own password.</p>
      <h3>3. Join or start a game</h3>
      <p>The lobby lists live games with state, preset, time left, and seats.
      You can start a <b>single-player session</b> (starting capital $25,000–$1M,
      30/60/120 minutes, ARCADE / REALISTIC / HARDCORE preset), <b>create a
      room</b> (6 seats — you are master and start the clock), or <b>join</b>
      a room with a free seat.</p>`,
  },
  {
    id: 'trading-basics',
    title: 'Trading basics',
    body: `
      <p>The terminal shows a chart, a watchlist, an order ticket, your
      positions, rivals, and the news wire. Clicking a watchlist row switches
      the chart; right-clicking the chart prefills the ticket (nothing
      transmits until you press Transmit).</p>
      <h3>Order types</h3>
      <ul>
        <li><b>Market</b> — fills immediately at the current touch price.</li>
        <li><b>Limit</b> — fills at your price or better; waits otherwise.</li>
        <li><b>Stop</b> — rests until the market touches your stop price, then
        becomes a market order.</li>
        <li><b>Stop-limit</b> — triggers at the stop price, then works as a
        limit order at your limit price.</li>
      </ul>
      <p>Quantity must respect the instrument's quantity grid and minimum, and
      limit/stop prices must land on the tick grid. Orders beyond your buying
      power are refused with a reason — size down or free up cash.</p>
      <h3>Fills and closing</h3>
      <p>Fills appear in the positions strip with average price and live P&amp;L,
      plus fee totals and per-symbol realized gains in history. The
      <b>Close</b> button on a position sends an opposite-side market order
      for the full quantity.</p>`,
  },
  {
    id: 'stocks',
    title: 'Stocks',
    body: `
      <p>21 spot instruments (like <code>NVDO</code>) trade as shares. Buying
      long is the simplest trade: you pay cash, you own shares, you profit when
      the price rises. Selling what you own just reduces the position.</p>
      <h3>Short selling</h3>
      <p>Selling shares you don't own opens a <b>short</b>: you receive cash
      now and profit if the price falls, since buying back (covering) costs
      less. On REALISTIC, only flagged shortable names can be shorted, and
      crowded shorts cost a daily borrow fee; short-sale cash is held as
      restricted collateral until you cover. Unrestricted shorting exists
      only on ARCADE.</p>`,
  },
  {
    id: 'futures',
    title: 'Futures',
    body: `
      <p>One future per underlying (<code>NVDO-F</code>), settling in cash at
      the closing bell — no delivery, ever. A future tracks its underlying
      almost one-for-one, so it behaves like the share with built-in
      leverage.</p>
      <ul>
        <li><b>Locked margin:</b> opening a future locks the preset's initial
        margin (at least 20% of notional; 50% on REALISTIC) out of your free
        cash until you close.</li>
        <li><b>Mark-to-market:</b> gains and losses accrue continuously as the
        price moves — a losing future drains equity before the bell.</li>
        <li><b>Settlement:</b> at the closing auction every open future
        settles to the closing price and folds into realized P&amp;L.</li>
      </ul>
      <p>Futures are the cheapest way to ride direction, but leverage cuts
      both ways: a 5% move against you wipes 25% of the locked margin's
      notional.</p>`,
  },
  {
    id: 'options',
    title: 'Options',
    body: `
      <p>Calls and puts on the same underlyings, e.g.
      <code>NVDO-C640</code> (640 call) or <code>NVDO-P640.5</code> (640.5
      put). Strikes list at-the-money ± 3. A <b>call</b> pays when the
      underlying finishes above the strike; a <b>put</b> pays when it finishes
      below. Your worst case as a buyer is the premium you paid.</p>
      <h3>Three expiries per round</h3>
      <p>Each underlying lists three expiries: E1 (first third of the round),
      E2 (second third), and the bell. Symbols carry a suffix —
      <code>NVDO-C640-E1</code>, <code>NVDO-C640-E2</code> — and no suffix
      means the bell expiry. Each expiry cash-settles on its own tick:
      in-the-money contracts pay intrinsic value (call: mark minus strike;
      put: strike minus mark), out-of-the-money contracts expire worthless.</p>
      <h3>Trading and exercising</h3>
      <p>Pick the expiry in the ticket, read the strike ladder with live
      premia, bid/ask, and breakeven per strike. Premium moves from your cash
      at fill. Options are American-style: you can <b>exercise</b> an open
      position any time at intrinsic value with no fee — useful to lock a
      winner before expiry decay eats it.</p>`,
  },
  {
    id: 'margin-leverage',
    title: 'Margin and leverage',
    body: `
      <p>Margin lets you buy shares with borrowed money: with 50% initial
      margin (REALISTIC), $10,000 cash buys up to $20,000 of shares, booking
      a $10,000 <b>debit</b> secured by the shares. Sales repay the debit
      first, so closing winners visibly pays down the loan.</p>
      <ul>
        <li><b>Daily interest:</b> the debit accrues interest every round day
        at your bank's rate — leverage always has a meter running.</li>
        <li><b>Margin call:</b> when equity ÷ position value falls below the
        25% maintenance fraction, the system emits a call and force-closes
        positions, riskiest first, until you are back above the line.</li>
        <li><b>Shorts cost extra:</b> shorting needs the name to be
        borrow-available; hard-to-borrow names carry higher daily fees, and
        short proceeds sit as restricted collateral until you cover.</li>
      </ul>
      <p>Rule of thumb: margin doubles your punch and your bleed. Watch the
      margin ratio in the account header — a call warning appears a day
      before breach.</p>`,
  },
  {
    id: 'market-around-you',
    title: 'The market around you',
    body: `
      <p>Prices come from laddered order books per symbol, with bank
      market-makers quoting both sides. Makers fade and requote when the flow
      turns toxic, so size moves the market — especially in thin names.</p>
      <ul>
        <li><b>Rivals:</b> momentum, value, and scalper bots trade signatures
        you can learn; a news-reading hunter and a macro desk trade headlines
        with human-like delay. Click a rival's name for its dossier.</li>
        <li><b>News:</b> earnings events, rumors that confirm or deny, and
        volatility clustering hit the wire — read it, because the hunter
        does.</li>
        <li><b>Circuit breakers:</b> on REALISTIC a 10% move from reference
        halts the symbol for 50 ticks (derivatives halt with their
        underlying), then trading resumes off the new reference.</li>
        <li><b>Deterministic:</b> same seed, same market. Sessions are
        reproducible and bot economics are baselined.</li>
      </ul>`,
  },
  {
    id: 'costs-settlement',
    title: 'Costs and settlement',
    body: `
      <p>Every fill pays your bank's <b>fee per share</b> (with a ticket
      minimum) or the derivatives rate for futures and options — totals show
      beside your account, so costs stay visible. Per-symbol realized gains
      and markouts in history tell you what each trade actually earned.</p>
      <p>At the <b>closing bell</b> the system expires all futures and
      options for cash, marks everything to the closing price, force-closes
      margined positions, computes final equity, and ranks the leaderboard —
      no position survives the session.</p>`,
  },
  {
    id: 'glossary-faq',
    title: 'Glossary and FAQ',
    body: `
      <h3>Glossary</h3>
      <ul>
        <li><b>Bid / ask (touch):</b> the best resting buy / sell price; buys
        lift the ask, sells hit the bid.</li>
        <li><b>Premium:</b> the price of an option contract, paid in cash at
        fill.</li>
        <li><b>Intrinsic value:</b> what an option is worth exercised now —
        call: mark minus strike; put: strike minus mark (never below zero).</li>
        <li><b>Breakeven:</b> the underlying price where an option trade nets
        zero (strike ± premium for longs).</li>
        <li><b>Debit:</b> money borrowed on margin, accruing daily interest.</li>
        <li><b>Locked margin:</b> cash held against futures and shorts, freed
        on close or cover.</li>
        <li><b>Mark-to-market:</b> valuing a position at the current price so
        P&amp;L ticks with the market.</li>
      </ul>
      <h3>FAQ</h3>
      <p><b>Do I lose real money?</b> No — starting capital is play money and
      sessions reset every round.</p>
      <p><b>Why was my order refused?</b> Read the reason: usually buying
      power (size down), an unborrowable short, a halted symbol, or a price
      off the tick grid.</p>
      <p><b>Can I lose more than I started with?</b> Margin calls and
      liquidation keep losses near capital; the bell flattens everything.</p>`,
  },
];
