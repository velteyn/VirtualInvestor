# margin-accounts Specification

## Purpose

Cash margin accounts let players borrow against collateral to buy more stock
than cash alone allows — the real-broker leverage loop of borrow, buy bigger,
repay on sale, and keep gains net of interest. Borrowing is bounded, priced
daily, and liquidated on breach so losses stay near capital.

## Requirements

### Requirement: Margin stock purchase

A player with margin enabled SHALL be able to buy shares up to twice the
available cash (50% initial margin): the cash portion settles from cash and
the remainder books as a debit balance secured by the purchased shares. An
order whose initial margin (50% of cost) exceeds buying power SHALL be
rejected with a margin reason.

#### Scenario: 2x purchase books debit

- **WHEN** a player with 10,000 cash buys 20,000 of shares
- **THEN** cash falls by 10,000, a 10,000 debit books, and the shares open

#### Scenario: Over-limit buy rejected

- **WHEN** a buy order needs more initial margin than buying power
- **THEN** the order is refused with a margin reason and nothing books

### Requirement: Daily interest on debit

Debit balances SHALL accrue interest per bank rate each round day, posted as a
separate interest line that increases the debit (or reduces cash when no
debit remains). Rates and posting SHALL be deterministic from seed and log so
replays agree.

#### Scenario: Interest posts daily

- **WHEN** a 10,000 debit sits overnight at the bank's daily rate
- **THEN** the debit grows by rate × 10,000 with an interest event

### Requirement: Maintenance call and liquidation

When equity ÷ position value falls below the 25% maintenance fraction, the
system SHALL emit a margin-call event and force-close positions
most-risky-first until the ratio is restored or the book is flat.

#### Scenario: Breach liquidates riskiest first

- **WHEN** a margined account breaches maintenance
- **THEN** a call emits and positions close riskiest-first until compliant

### Requirement: Short-borrow gate and fees

Short stock sales SHALL require the bank to flag the name borrow-available;
while short, a per-day borrow fee accrues on the short value. A name flagged
hard-to-borrow carries a higher fee; an unborrowable name rejects shorts with
a borrow reason.

#### Scenario: Crowded short costs more

- **WHEN** a player shorts a hard-to-borrow name
- **THEN** the fill succeeds and the higher daily borrow fee accrues

#### Scenario: Unborrowable short rejected

- **WHEN** a player shorts an unborrowable name
- **THEN** the order is refused with a borrow reason

### Requirement: Sale repays debit first

Cash proceeds from any sale SHALL first reduce the debit balance (plus accrued
interest) before increasing free cash, so closing winners visibly repays the
loan and keeps the net gain.

#### Scenario: Sale repays then frees cash

- **WHEN** a margined player sells shares for 12,000 against a 10,000 debit
- **THEN** the debit clears and 2,000 lands in free cash

### Requirement: Short proceeds restricted

Cash credited from a short stock sale SHALL be held as restricted collateral —
excluded from free buying power — until the short position closes, on top of
the 50% initial margin the seller must post from buying power. Covering
(buying back) SHALL release the restriction and apply any remaining gain or
loss to free cash.

#### Scenario: Short proceeds do not raise buying power

- **WHEN** a player shorts 10,000 of shares
- **THEN** 10,000 credits as restricted collateral, buying power falls by the
  5,000 initial margin, and the restricted cash cannot fund new orders

#### Scenario: Cover releases restriction

- **WHEN** the player covers the short for 9,000
- **THEN** the restriction lifts and the 1,000 gain lands in free cash
