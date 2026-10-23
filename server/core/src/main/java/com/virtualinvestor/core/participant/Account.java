package com.virtualinvestor.core.participant;

import com.virtualinvestor.core.domain.OrderSide;
import com.virtualinvestor.core.instrument.SeriesSymbols;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Cash, positions and P&L for one participant. Fills are applied through {@link #applyFill},
 * which maintains the average entry price, realizes profit when a position is reduced or
 * flipped, and moves cash. Futures fills go through {@link #applyFuturesFill}, which locks
 * margin instead of exchanging notional; option fills go through {@link #applyOptionFill},
 * which settles premium like an equity fill. Equity is cash plus restricted
 * collateral plus the mark-to-market value of open positions (unrealized P&L
 * for futures, whose entry exchanges no cash), net of any margin debit.
 */
public final class Account {

    private final String participantId;
    private final Map<String, Position> positions = new LinkedHashMap<>();

    private double cash;
    private double realizedPnl;
    private double feesPaid;
    /** Margin loan owed to the broker (Reg-T cash borrowing); zero when unlevered. */
    private double debit;
    /** Cumulative interest posted on the debit, for display (portfolio-tab). */
    private double interestAccrued;
    /** Cumulative stock-borrow fees capitalized into the debit. */
    private double borrowFeesAccrued;
    /** Short proceeds held as collateral; released when the short closes. */
    private double restrictedCollateral;
    private final Map<String, Double> realizedBySymbol = new LinkedHashMap<>();
    private final Map<String, Double> lockedBySymbol = new LinkedHashMap<>();

    public Account(String participantId, double openingCash) {
        this.participantId = Objects.requireNonNull(participantId, "participantId");
        if (openingCash < 0.0) {
            throw new IllegalArgumentException("openingCash must not be negative");
        }
        this.cash = openingCash;
    }

    public String participantId() {
        return participantId;
    }

    public double cash() {
        return cash;
    }

    public double realizedPnl() {
        return realizedPnl;
    }

    /** Broker fees paid (player-accounts 4.2/5.1): deducted from cash per execution. */
    public double feesPaid() {
        return feesPaid;
    }

    /** Margin loan owed (margin-accounts 1.1); zero when the book is unlevered. */
    public double debit() {
        return debit;
    }

    /**
     * Short-sale proceeds held as restricted collateral (margin-accounts 2.2):
     * excluded from free buying power until the short closes.
     */
    public double restrictedCollateral() {
        return restrictedCollateral;
    }

    /** Cumulative interest posted on the debit, for the portfolio header. */
    public double interestAccrued() {
        return interestAccrued;
    }

    /** Cumulative stock-borrow fees capitalized into the debit. */
    public double borrowFeesAccrued() {
        return borrowFeesAccrued;
    }

    /**
     * Capitalize a stock-borrow fee: unpaid borrow fees finance the short, so
     * the debit (not free cash) absorbs them and later interest compounds them.
     * Returns the amount accrued.
     */
    public double accrueBorrowFee(double amount) {
        if (!Double.isFinite(amount) || amount < 0.0) {
            throw new IllegalArgumentException("borrow fee must be finite and non-negative, was " + amount);
        }
        if (amount == 0.0) {
            return 0.0;
        }
        debit += amount;
        borrowFeesAccrued += amount;
        return amount;
    }

    /**
     * Borrow cash against collateral: spendable cash rises and the debit
     * rises by the same amount. Margin validation caps the amount up front.
     */
    public void borrow(double amount) {
        if (!Double.isFinite(amount) || amount <= 0.0) {
            throw new IllegalArgumentException("borrow amount must be positive, was " + amount);
        }
        cash += amount;
        debit += amount;
    }

    /**
     * Post one day of interest on the debit at {@code dailyRate}: the debit
     * grows by rate × debit and the cumulative tally rises with it.
     * Returns the interest posted (zero when unlevered).
     */
    public double accrueInterest(double dailyRate) {
        if (!Double.isFinite(dailyRate) || dailyRate < 0.0) {
            throw new IllegalArgumentException("dailyRate must be finite and non-negative, was " + dailyRate);
        }
        if (debit <= 0.0) {
            return 0.0;
        }
        double interest = debit * dailyRate;
        debit += interest;
        interestAccrued += interest;
        return interest;
    }

    /**
     * Apply a cash credit debit-first: proceeds reduce the margin loan before
     * they increase free cash, so closing winners visibly repays the loan.
     */
    public void creditProceeds(double amount) {
        if (!Double.isFinite(amount) || amount < 0.0) {
            throw new IllegalArgumentException("proceeds must be finite and non-negative, was " + amount);
        }
        double toDebit = Math.min(debit, amount);
        debit -= toDebit;
        cash += amount - toDebit;
    }

    /**
     * Repay the debit from free cash, up to the amount available and owed.
     * Returns the amount actually repaid.
     */
    public double repay(double amount) {
        if (!Double.isFinite(amount) || amount < 0.0) {
            throw new IllegalArgumentException("repay amount must be finite and non-negative, was " + amount);
        }
        double paid = Math.min(Math.min(cash, amount), debit);
        cash -= paid;
        debit -= paid;
        return paid;
    }

    /** Realized P&L attributed to one symbol (portfolio-tab 1.1); zero when never closed. */
    public double realizedFor(String ticker) {
        return realizedBySymbol.getOrDefault(ticker, 0.0);
    }

    /** Per-symbol realized map, for purse write-back (portfolio-tab 1.2). */
    public Map<String, Double> realizedBySymbol() {
        return Collections.unmodifiableMap(realizedBySymbol);
    }

    /** Deduct a broker fee from cash and accumulate it visibly. */
    public void debitFee(double fee) {
        if (fee < 0.0 || !Double.isFinite(fee)) {
            throw new IllegalArgumentException("fee must be a finite non-negative amount");
        }
        cash -= fee;
        feesPaid += fee;
    }

    public Position position(String ticker) {
        return positions.getOrDefault(ticker, Position.flat(ticker));
    }

    public Map<String, Position> positions() {
        return Collections.unmodifiableMap(positions);
    }

    /** Cash available to open new positions: cash minus margin locked in futures. */
    public double buyingPower() {
        return cash - lockedMargin();
    }

    /** Margin currently locked in open futures positions. */
    public double lockedMargin() {
        double total = 0.0;
        for (double locked : lockedBySymbol.values()) {
            total += locked;
        }
        return total;
    }

    /** Margin locked for one series symbol, or zero. */
    public double lockedFor(String ticker) {
        return lockedBySymbol.getOrDefault(ticker, 0.0);
    }

    /** Apply an execution: move cash, update the position and realize P&L where applicable. */
    public void applyFill(String ticker, OrderSide side, long quantity, double price) {
        if (quantity <= 0L) {
            throw new IllegalArgumentException("fill quantity must be positive");
        }
        long signed = side == OrderSide.BUY ? quantity : -quantity;
        Position before = position(ticker);
        updatePosition(ticker, signed, price);
        if (side == OrderSide.BUY) {
            if (before.netQty() < 0L) {
                // Covering a short: held proceeds return, gain or loss settles in cash.
                long closedShort = Math.min(-before.netQty(), quantity);
                double released = Math.min(restrictedCollateral, closedShort * before.avgPrice());
                restrictedCollateral -= released;
                cash += released - quantity * price;
            } else {
                if (cash < quantity * price) {
                    // Margined buy (pre-approved by the validator): the broker lends
                    // the shortfall, so cash never goes negative — the debit records it.
                    borrow(quantity * price - cash);
                }
                cash -= quantity * price;
            }
            return;
        }
        if (before.netQty() > 0L) {
            long closed = Math.min(before.netQty(), quantity);
            double closeCredit = closed * price;
            // Closing a long while levered: sale proceeds repay the loan first.
            if (debit > 0.0) {
                creditProceeds(closeCredit);
            } else {
                cash += closeCredit;
            }
            // Any remainder flips into a short: those proceeds are restricted.
            restrictedCollateral += (quantity - closed) * price;
            return;
        }
        // Opening or adding to a short: proceeds are held as collateral.
        restrictedCollateral += quantity * price;
    }

    /**
     * Apply an option fill: premium moves from buyer to seller exactly like an equity
     * fill, with the premium as the entry price.
     */
    public void applyOptionFill(String ticker, OrderSide side, long quantity, double premium) {
        applyFill(ticker, side, quantity, premium);
    }

    /**
     * Exercise a net-long option position for cash at the current mark: long calls
     * receive {@code max(mark - strike, 0)} per contract, long puts receive
     * {@code max(strike - mark, 0)}. The position closes and settlement P&L folds
     * into realized P&L — the same economics as expiry settlement, on demand.
     * Exercising an OTM position closes it for zero. Returns the credit paid.
     */
    public double exerciseOption(String ticker, double mark) {
        SeriesSymbols.SeriesTerms terms = SeriesSymbols.parse(ticker)
                .filter(SeriesSymbols.SeriesTerms::isOption)
                .orElseThrow(() -> new IllegalArgumentException("not an option series: " + ticker));
        if (!Double.isFinite(mark) || mark <= 0.0) {
            throw new IllegalArgumentException("mark must be a positive finite price, was " + mark);
        }
        Position current = position(ticker);
        if (current.netQty() <= 0L) {
            throw new IllegalArgumentException("no net-long position to exercise: " + ticker);
        }
        double intrinsic = terms.kind() == SeriesSymbols.SeriesKind.CALL
                ? Math.max(mark - terms.strike(), 0.0)
                : Math.max(terms.strike() - mark, 0.0);
        long quantity = current.netQty();
        applyOptionFill(ticker, OrderSide.SELL, quantity, intrinsic);
        return quantity * intrinsic;
    }

    /**
     * Apply a futures fill: no notional cash changes hands. Opening (or adding) locks
     * {@code marginPerContract} per contract; reducing releases locked margin
     * proportionally; flipping releases the old lock and locks the new side.
     */
    public void applyFuturesFill(String ticker, OrderSide side, long quantity, double price,
            double marginPerContract) {
        if (quantity <= 0L) {
            throw new IllegalArgumentException("fill quantity must be positive");
        }
        if (!Double.isFinite(marginPerContract) || marginPerContract < 0.0) {
            throw new IllegalArgumentException("marginPerContract must be finite and non-negative");
        }
        long signed = side == OrderSide.BUY ? quantity : -quantity;
        Position current = position(ticker);
        long before = Math.abs(current.netQty());
        boolean adding = before == 0L || (current.netQty() > 0L) == (signed > 0L);
        double lockedBefore = lockedBySymbol.getOrDefault(ticker, 0.0);
        double realizedBefore = realizedPnl;
        updatePosition(ticker, signed, price);
        // Variation settles in cash when it is realized (open/close/flip legs book
        // into realizedPnl with no notional exchange, so the delta moves here).
        cash += realizedPnl - realizedBefore;
        Position after = position(ticker);
        if (after.isFlat()) {
            lockedBySymbol.remove(ticker);
        } else if (adding) {
            lockedBySymbol.merge(ticker, marginPerContract * quantity, Double::sum);
        } else if (Math.abs(after.netQty()) <= before) {
            double released = before == 0L ? lockedBefore : lockedBefore * quantity / before;
            setLocked(ticker, lockedBefore - released);
        } else {
            lockedBySymbol.put(ticker, marginPerContract * Math.abs(after.netQty()));
        }
    }

    /** Update the position and realize P&L where the fill reduces or flips it. */
    private void updatePosition(String ticker, long signed, double price) {
        Position current = position(ticker);
        long netQty = current.netQty();
        double avgPrice = current.avgPrice();

        long newNetQty;
        double newAvgPrice;
        if (netQty == 0L || (netQty > 0L) == (signed > 0L)) {
            long existing = Math.abs(netQty);
            long added = Math.abs(signed);
            newNetQty = netQty + signed;
            newAvgPrice = (avgPrice * existing + price * added) / (existing + added);
        } else {
            long existing = Math.abs(netQty);
            long closing = Math.abs(signed);
            boolean longPosition = netQty > 0L;
            long closed = Math.min(existing, closing);
            double booked = (longPosition ? (price - avgPrice) : (avgPrice - price)) * closed;
            realizedPnl += booked;
            // Per-symbol attribution moves at exactly the same site as the lump sum,
            // so the two can never diverge (portfolio-tab 1.1).
            realizedBySymbol.merge(ticker, booked, Double::sum);
            newNetQty = netQty + signed;
            if (newNetQty == 0L) {
                newAvgPrice = 0.0;
            } else if (Math.abs(newNetQty) > existing - closed) {
                newAvgPrice = price; // flipped: the remainder entered at this price
            } else {
                newAvgPrice = avgPrice;
            }
        }

        if (newNetQty == 0L) {
            positions.remove(ticker);
        } else {
            positions.put(ticker,
                    new Position(ticker, newNetQty, newAvgPrice, realizedBySymbol.getOrDefault(ticker, 0.0)));
        }
    }

    private void setLocked(String ticker, double locked) {
        if (locked <= 1e-9) {
            lockedBySymbol.remove(ticker);
        } else {
            lockedBySymbol.put(ticker, locked);
        }
    }

    /** Unrealized P&L across open positions at the supplied mark prices. */
    public double unrealizedPnl(Map<String, Double> marks) {
        double total = 0.0;
        for (Position position : positions.values()) {
            Double mark = marks.get(position.ticker());
            if (mark != null) {
                total += position.unrealized(mark);
            }
        }
        return total;
    }

    /** Mark-to-market equity: cash plus the value of open positions. */
    public double equity(Map<String, Double> marks) {
        double total = cash + restrictedCollateral - debit;
        for (Position position : positions.values()) {
            Double mark = marks.get(position.ticker());
            if (mark == null) {
                continue;
            }
            if (isFuture(position.ticker())) {
                // A future exchanges no notional at entry, so only its unrealized
                // P&L counts toward equity — never the leveraged notional value.
                total += position.unrealized(mark);
            } else {
                total += position.marketValue(mark);
            }
        }
        return total;
    }

    private static boolean isFuture(String ticker) {
        return SeriesSymbols.parse(ticker)
                .map(terms -> terms.kind() == SeriesSymbols.SeriesKind.FUTURE)
                .orElse(false);
    }
}
