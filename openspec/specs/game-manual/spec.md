# game-manual Specification

## Purpose

The in-game manual gives every player a handy, always-available guide to
using the game and trading stocks, futures and options, without ever
disturbing the live session.

## Requirements

### Requirement: Manual entry point on main pages

The launch pad and the lobby header SHALL each show a Manual entry that is
visible before and during play so a player can reach the guide from the
game's main pages.

#### Scenario: Manual reachable from launch pad

- **WHEN** a player views the launch pad before login
- **THEN** a Manual entry is visible alongside login/register

#### Scenario: Manual reachable from lobby

- **WHEN** a logged-in player views the lobby
- **THEN** a Manual entry is visible in the lobby header next to player status

### Requirement: Manual opens in a separate tab

Activating the Manual entry SHALL open the manual in a separate browser tab
and SHALL NOT clear, reload, or otherwise disturb the game page, round
state, socket, or reconnect flow.

#### Scenario: Manual does not disturb the game

- **WHEN** a player opens Manual from the lobby or launch pad
- **THEN** the manual appears in a new tab and the game page keeps its state

### Requirement: Manual covers getting started and trading basics

The manual SHALL explain account setup (register, bank choice, approval,
login), lobby and rooms, order types (market, limit, stop, stop-limit),
the ticket, bid/ask, buying power, fills, and closing positions.

#### Scenario: New player learns the loop

- **WHEN** a first-time player reads the getting-started and basics sections
- **THEN** they can register, join or start a game, place each order type,
  and close a position

### Requirement: Manual explains stocks, futures and options

The manual SHALL describe shares (long vs short), futures (`XXX-F`, locked
margin, mark-to-market, bell settle), and options (calls/puts, strikes,
E1/E2/bell expiries, premium, breakeven, exercise, per-expiry settle).

#### Scenario: Player picks the right instrument

- **WHEN** a player reads the instruments sections
- **THEN** they can state the payoff, cost, and settlement of a share, a
  future, and a call or put

### Requirement: Manual explains margin, market and costs

The manual SHALL explain leverage (50% initial / 25% maintenance, debit and
daily interest, calls, riskiest-first liquidation, short-borrow fees),
market forces (books, makers, rivals, news, halts, determinism), and costs
(fees, realized P&L, bell flattening) in plain language first.

#### Scenario: Player understands leverage risk

- **WHEN** a player reads the margin and market sections
- **THEN** they can state what triggers a margin call and what it costs to
  hold debit or a short overnight

### Requirement: README points to the manual

The README SHALL gain a player-oriented section linking the in-game manual
with short summaries of its sections, while keeping install/run content.

#### Scenario: Reader finds the manual from README

- **WHEN** a reader opens the README
- **THEN** a manual section links the in-game Manual entry and summarizes
  what each manual chapter covers
