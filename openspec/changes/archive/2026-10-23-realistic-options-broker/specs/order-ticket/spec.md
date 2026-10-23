# Delta — order-ticket (change: realistic-options-broker)

## ADDED Requirements

### Requirement: Expiry picker and broker ladder

In Options mode the ticket SHALL offer an expiry selector (soon / mid / bell)
that re-filters the strike ladder to that expiry, and each ladder row SHALL
show bid/ask (or last premium when no quote), breakeven (`strike ± premium`),
and an ITM badge. An advanced toggle MAY reveal plain-language decay
("needs +X% by expiry", "loses ~Y per minute"); the default view stays plain.

#### Scenario: Switch expiry refilters ladder

- **WHEN** the player switches from soon to bell expiry
- **THEN** the ladder lists only bell-expiry strikes with their premia and breakevens

### Requirement: Exercise action with preview

For an open net-long option position the ticket SHALL offer Exercise with a
preview of the intrinsic payout at the current mark and a confirm step; on
confirm the position closes per the exercise capability.

#### Scenario: Exercise previews intrinsic

- **WHEN** the player opens Exercise on 5 long calls with mark 12.00 over strike
- **THEN** the preview shows a 60.00 credit before confirm

### Requirement: Max-loss and short-risk preview

The ticket preview SHALL state max loss for longs (premium + fee) and, for
shorts, the margin locked plus an explicit unlimited-risk warning; Transmit
stays disabled until affordable per the existing guard.

#### Scenario: Short shows margin lock

- **WHEN** the player quotes a short put
- **THEN** the preview names the locked margin and warns risk is uncapped
