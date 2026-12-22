package com.virtualinvestor.core.participant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.virtualinvestor.core.domain.OrderSide;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AccountMarginTest {

    private static final double EPS = 1e-9;

    @Test
    void borrowRaisesCashAndDebitTogether() {
        Account account = new Account("h1", 10_000.0);
        account.borrow(10_000.0);

        assertEquals(20_000.0, account.cash(), EPS);
        assertEquals(10_000.0, account.debit(), EPS);
        assertEquals(0.0, account.interestAccrued(), EPS);
    }

    @Test
    void marginedBuyAndRepayOnSale() {
        Account account = new Account("h1", 10_000.0);
        account.borrow(10_000.0);
        account.applyFill("NVDO", OrderSide.BUY, 200L, 100.0);

        assertEquals(0.0, account.cash(), EPS);
        assertEquals(10_000.0, account.debit(), EPS);

        // Sale for 24,000 clears the loan and frees the gain.
        account.applyFill("NVDO", OrderSide.SELL, 200L, 120.0);
        assertEquals(0.0, account.debit(), EPS);
        assertEquals(14_000.0, account.cash(), EPS);
        assertTrue(account.position("NVDO").isFlat());
    }

    @Test
    void partialSaleRepaysDebitFirst() {
        Account account = new Account("h1", 10_000.0);
        account.borrow(10_000.0);
        account.applyFill("NVDO", OrderSide.BUY, 200L, 100.0);

        account.applyFill("NVDO", OrderSide.SELL, 100L, 110.0);
        assertEquals(0.0, account.debit(), EPS);
        assertEquals(1_000.0, account.cash(), EPS);
        assertEquals(100L, account.position("NVDO").netQty());
    }

    @Test
    void interestGrowsDebitAndTallies() {
        Account account = new Account("h1", 10_000.0);
        account.borrow(10_000.0);

        assertEquals(100.0, account.accrueInterest(0.01), EPS);
        assertEquals(10_100.0, account.debit(), EPS);
        assertEquals(100.0, account.interestAccrued(), EPS);
        assertEquals(0.0, new Account("h2", 10_000.0).accrueInterest(0.01), EPS);
    }

    @Test
    void repayUsesFreeCash() {
        Account account = new Account("h1", 10_000.0);
        account.borrow(6_000.0);

        assertEquals(6_000.0, account.repay(10_000.0), EPS);
        assertEquals(0.0, account.debit(), EPS);
        assertEquals(10_000.0, account.cash(), EPS);
    }

    @Test
    void invalidMarginAmountsRejected() {
        Account account = new Account("h1", 10_000.0);
        assertThrows(IllegalArgumentException.class, () -> account.borrow(0.0));
        assertThrows(IllegalArgumentException.class, () -> account.borrow(-5.0));
        assertThrows(IllegalArgumentException.class, () -> account.accrueInterest(-0.01));
        assertThrows(IllegalArgumentException.class, () -> account.creditProceeds(-1.0));
        assertThrows(IllegalArgumentException.class, () -> account.repay(-1.0));
        assertThrows(IllegalArgumentException.class, () -> account.accrueBorrowFee(-1.0));
    }

    @Test
    void borrowFeesCapitalizeIntoDebit() {
        Account account = new Account("h1", 10_000.0);
        account.applyFill("NVDO", OrderSide.SELL, 100L, 100.0);

        assertEquals(50.0, account.accrueBorrowFee(50.0), EPS);
        assertEquals(50.0, account.debit(), EPS);
        assertEquals(50.0, account.borrowFeesAccrued(), EPS);
        // Proceeds stay restricted; only the fee touched the debit.
        assertEquals(10_000.0, account.cash(), EPS);
        assertEquals(0.0, account.accrueBorrowFee(0.0), EPS);
    }

    @Test
    void fillBeyondCashBooksDebitAutomatically() {
        Account account = new Account("h1", 10_000.0);
        // Pre-approved margined buy: the shortfall becomes broker debt.
        account.applyFill("NVDO", OrderSide.BUY, 200L, 100.0);

        assertEquals(0.0, account.cash(), EPS);
        assertEquals(10_000.0, account.debit(), EPS);
        assertEquals(200L, account.position("NVDO").netQty());
    }

    @Test
    void shortProceedsAreRestrictedUntilCover() {
        Account account = new Account("h1", 10_000.0);
        account.applyFill("NVDO", OrderSide.SELL, 100L, 100.0);

        // Proceeds never touch free cash or buying power.
        assertEquals(10_000.0, account.cash(), EPS);
        assertEquals(10_000.0, account.restrictedCollateral(), EPS);
        assertEquals(10_000.0, account.buyingPower(), EPS);
        // Opening cash plus flat short economics at entry.
        assertEquals(10_000.0, account.equity(Map.of("NVDO", 100.0)), EPS);

        // Cover cheaper: held proceeds return, the gain frees up.
        account.applyFill("NVDO", OrderSide.BUY, 100L, 90.0);
        assertEquals(0.0, account.restrictedCollateral(), EPS);
        assertEquals(11_000.0, account.cash(), EPS);
        assertEquals(1_000.0, account.realizedPnl(), EPS);
        assertTrue(account.position("NVDO").isFlat());
    }

    @Test
    void shortLossComesOutOfReleasedProceeds() {
        Account account = new Account("h1", 10_000.0);
        account.applyFill("NVDO", OrderSide.SELL, 100L, 100.0);
        account.applyFill("NVDO", OrderSide.BUY, 100L, 110.0);

        assertEquals(0.0, account.restrictedCollateral(), EPS);
        assertEquals(9_000.0, account.cash(), EPS);
        assertEquals(-1_000.0, account.realizedPnl(), EPS);
    }
}
