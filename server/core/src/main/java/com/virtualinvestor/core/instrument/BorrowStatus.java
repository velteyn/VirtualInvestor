package com.virtualinvestor.core.instrument;

/**
 * Stock-borrow availability for short selling (margin-accounts 3.1). Distinct
 * from shortability: an instrument can be shortable yet hard or impossible to
 * borrow, which prices (or blocks) the short via borrow fees.
 */
public enum BorrowStatus {
    /** Freely borrowable; accrues the bank's base borrow fee while short. */
    BORROWABLE,
    /** Borrowable at a premium fee (crowded, low-float names). */
    HARD_TO_BORROW,
    /** Not borrowable: shorts are refused with a borrow reason. */
    UNBORROWABLE
}
