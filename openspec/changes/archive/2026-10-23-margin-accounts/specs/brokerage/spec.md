# brokerage Specification Delta

## ADDED Requirements

### Requirement: Published margin terms

Each bank SHALL publish a margin interest rate (per round day), a maintenance
fraction, and short-borrow terms (availability flag and fee rate per name
class), visible alongside the existing fee schedules before the player
chooses a bank.

#### Scenario: Margin terms visible before choice

- **WHEN** a player views the bank list
- **THEN** each bank shows its margin rate, maintenance fraction, and borrow terms
