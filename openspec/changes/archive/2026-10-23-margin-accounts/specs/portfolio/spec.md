# portfolio Specification Delta

## ADDED Requirements

### Requirement: Margin account display

The account header SHALL show debit balance, accrued interest, and the
equity ÷ position-value margin ratio with a call warning when within a
day of breach; proceeds application (debit-first) SHALL be visible in the
fill history.

#### Scenario: Margined header shows ratio

- **WHEN** a player holds margined shares
- **THEN** the header shows debit, interest, and the margin ratio
