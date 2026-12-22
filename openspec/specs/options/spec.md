# options Specification

## Purpose
Intraday European calls and puts give players convex payoffs — hedging, defined
risk longs, and premium harvesting — over the existing fictional underlyings.
One expiry per round at the closing bell with cash settlement keeps assignment
and delivery out of scope: an option is either worth its intrinsic value at the
bell or it expires worthless.

## Requirements

### Requirement: Option series listing

The system SHALL list, per tradeable underlying, a small fixed set of strikes
(at-the-money plus fixed steps above and below at listing time) in both call
and put flavors across exactly three intra-round expiries (soon / mid / bell),
each carrying metadata: series symbol (with expiry suffix), underlying ticker,
call/put flag, strike, expiry tick, premium tick, quantity grid.

#### Scenario: Chain lists three expiries

- **WHEN** a client requests the option chain for an underlying
- **THEN** the system returns call and put series at each listed strike for
  each of the three expiries with asset class OPT

#### Scenario: Unknown series rejected

- **WHEN** an order names an option series that is not listed
- **THEN** the system rejects the order and reports the unknown series

### Requirement: Deterministic premia

Every option premium SHALL be a pure function of the round seed, the ordered
event log, and the underlying's observable state (price, time to that series'
expiry, configured volatility), so the same inputs always yield the same premium
and replays stay exact.

#### Scenario: Same state, same premium

- **WHEN** the same underlying state recurs in a replay
- **THEN** the quoted premium for a given series is identical to the original run

#### Scenario: Near expiry decays faster

- **WHEN** the same spot recurs far from and near to a series' expiry
- **THEN** the near-expiry premium is lower-or-equal for the same strike

### Requirement: Premium settlement at fill

On each option fill the system SHALL move cash premium (price times quantity)
from buyer to seller immediately, SHALL open the buyer's long (or close the
seller's short) position, and SHALL apply the deterministic fee schedule to
both sides before emitting events.

#### Scenario: Buyer pays, seller receives

- **WHEN** a 10-contract call fill executes at a premium of 1.50
- **THEN** 15.00 moves from buyer cash to seller cash and both fee deductions
  are recorded

### Requirement: Cash auto-exercise at the bell

At each listed expiry the system SHALL cash-settle every open option series
for that expiry: in-the-money contracts pay intrinsic value (call: mark minus
strike; put: strike minus mark, floored at zero) times quantity,
out-of-the-money contracts expire worthless, and those positions close with
settlement P&L folded into realized P&L.

#### Scenario: ITM call pays intrinsic

- **WHEN** the closing price exceeds a call's strike by 2.00 and 5 contracts
  are open
- **THEN** each long holder is credited 10.00 and the position closes

#### Scenario: OTM option expires worthless

- **WHEN** the closing price leaves an option out of the money
- **THEN** the position closes with no settlement payment

#### Scenario: Mid-round expiry settles its leg only

- **WHEN** the soon expiry passes with an ITM call and an OTM put open plus
  bell-expiry positions
- **THEN** only the soon-expiry positions close and settle, bell positions stay open

### Requirement: Halt inheritance

A halt of the underlying equity SHALL halt its option series for the same
period, refusing new orders with a reason naming the halted underlying.

#### Scenario: Underlying halt blocks option orders

- **WHEN** the underlying is halted and an order for its option arrives
- **THEN** the order is refused until the halt expires

### Requirement: Expiry symbol convention

Option series symbols SHALL carry an expiry suffix (e.g. `NVDO-C640-E1`,
`-E2`, `-E3` mapping to soon / mid / bell); symbols without a suffix keep
meaning the bell expiry for backward compatibility.

#### Scenario: Old symbol still works

- **WHEN** an order names `NVDO-C640` with no suffix
- **THEN** the system treats it as the bell-expiry series
