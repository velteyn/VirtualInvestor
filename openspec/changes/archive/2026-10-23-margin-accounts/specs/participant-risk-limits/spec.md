# participant-risk-limits Specification Delta

## MODIFIED Requirements

### Requirement: Orders sized relative to equity

Each participant SHALL size its orders as a bounded fraction of its current
equity, where buying power for margined stock buys equals
cash + marginAvailable − lockedMargin capped by the 50% initial-margin rule,
and sizing SHALL count debit and accrued interest against equity. Derivative
sizing is unchanged (notional exposure plus margin as a hard cap).

#### Scenario: Margin extends buying power

- **WHEN** a player with 10,000 cash and no positions sizes a stock buy
- **THEN** up to 20,000 of cost is sizable subject to the fraction bound

#### Scenario: Size falls as equity falls

- **WHEN** a participant's equity halves
- **THEN** its order sizes fall proportionally rather than staying constant

#### Scenario: Size is capped

- **WHEN** a participant has ample equity
- **THEN** its order size is capped at a maximum so no single order is unbounded

#### Scenario: Oversized futures order refused

- **WHEN** a futures order's notional exceeds the bounded fraction of equity
- **THEN** the order is refused with a sizing reason

#### Scenario: Short option blocked without margin

- **WHEN** a short option order would exceed available margin for its exposure
- **THEN** the order is refused with a margin reason
