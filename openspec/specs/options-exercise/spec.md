# options-exercise Specification

## Purpose

Manual cash exercise lets a player close an open option position at intrinsic
value before expiry — the one broker action the sim is missing. This covers
locking in an ITM winner or salvaging value without waiting for the book.

## Requirements

### Requirement: Cash exercise before expiry

The holder of a net-long open option position SHALL be able to exercise it at
any tick before its expiry for cash: long calls receive
`max(mark - strike, 0)` per contract, long puts receive
`max(strike - mark, 0)` per contract, the position closes, and settlement P&L
folds into realized P&L with no fee. Exercising an OTM (zero-intrinsic)
position SHALL close it for zero with no payment.

#### Scenario: Exercise ITM call early

- **WHEN** a player holding 5 long `NVDO-C640-E1` exercises with the mark at 652.00
- **THEN** the player is credited 60.00, the position closes, and an exercise event emits

#### Scenario: Exercise OTM lapses quietly

- **WHEN** a player exercises an OTM put with zero intrinsic
- **THEN** the position closes with no payment and a lapse event emits

### Requirement: Exercise validation

The system SHALL reject exercise with a reason when there is no net-long open
position in the named series, the quantity is not positive, or the series has
already expired.

#### Scenario: Short cannot exercise

- **WHEN** a net-short holder requests exercise
- **THEN** the system rejects with a reason naming the missing long position
