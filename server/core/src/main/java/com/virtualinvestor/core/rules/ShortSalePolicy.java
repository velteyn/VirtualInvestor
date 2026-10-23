package com.virtualinvestor.core.rules;

import com.virtualinvestor.core.domain.OrderSide;
import com.virtualinvestor.core.instrument.BorrowStatus;

/**
 * Whether an instrument may be sold short. A sell that would leave a participant net short
 * is refused for a non-shortable instrument; sells that only reduce a long are always allowed.
 * A shortable-but-unborrowable name is refused with a borrow reason.
 */
public final class ShortSalePolicy {

    private final boolean shortable;
    private final BorrowStatus borrow;

    public ShortSalePolicy(boolean shortable) {
        this(shortable, BorrowStatus.BORROWABLE);
    }

    public ShortSalePolicy(boolean shortable, BorrowStatus borrow) {
        this.shortable = shortable;
        this.borrow = borrow == null ? BorrowStatus.BORROWABLE : borrow;
    }

    public boolean shortable() {
        return shortable;
    }

    public ValidationResult check(OrderSide side, long currentNetQty, long orderQuantity) {
        if (side != OrderSide.SELL) {
            return ValidationResult.ok();
        }
        long resultingNetQty = currentNetQty - orderQuantity;
        if (resultingNetQty < 0L && !shortable) {
            return ValidationResult.reject("short selling is not available for this instrument");
        }
        if (resultingNetQty < 0L && borrow == BorrowStatus.UNBORROWABLE) {
            return ValidationResult.reject("short selling is not available: not borrowable");
        }
        return ValidationResult.ok();
    }
}
