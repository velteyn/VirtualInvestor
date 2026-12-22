package com.virtualinvestor.core.rules;

import com.virtualinvestor.core.instrument.BorrowStatus;

/**
 * A realism setting chosen on the launch pad. It toggles the market rules the world applies:
 * price bands/circuit breakers, short-sale availability, and margin requirements. The
 * implemented rules and their per-preset toggles are documented in {@code docs/market-rules.md}.
 */
public enum RealismPreset {

    /** Forgiving: no circuit breakers, unrestricted shorting, low margin. */
    ARCADE(false, 0.20, 0L, true, 0.25, 0.125, 0.0005),

    /** Default: 10% bands with a 50-tick halt, shortable-only shorting, 2x margin. */
    REALISTIC(true, 0.10, 50L, false, 0.50, 0.25, 0.001),

    /** Tight: 5% bands with a 100-tick halt, shortable-only shorting, tighter maintenance. */
    HARDCORE(true, 0.05, 100L, false, 0.50, 0.30, 0.002);

    private final boolean priceBandsEnabled;
    private final double priceBandFraction;
    private final long haltDurationTicks;
    private final boolean shortingUnrestricted;
    private final double initialMarginFraction;
    private final double maintenanceMarginFraction;
    private final double marginDailyRate;

    RealismPreset(
            boolean priceBandsEnabled,
            double priceBandFraction,
            long haltDurationTicks,
            boolean shortingUnrestricted,
            double initialMarginFraction,
            double maintenanceMarginFraction,
            double marginDailyRate) {
        this.priceBandsEnabled = priceBandsEnabled;
        this.priceBandFraction = priceBandFraction;
        this.haltDurationTicks = haltDurationTicks;
        this.shortingUnrestricted = shortingUnrestricted;
        this.initialMarginFraction = initialMarginFraction;
        this.maintenanceMarginFraction = maintenanceMarginFraction;
        this.marginDailyRate = marginDailyRate;
    }

    public boolean priceBandsEnabled() {
        return priceBandsEnabled;
    }

    public double priceBandFraction() {
        return priceBandFraction;
    }

    public long haltDurationTicks() {
        return haltDurationTicks;
    }

    public boolean shortingUnrestricted() {
        return shortingUnrestricted;
    }

    public double initialMarginFraction() {
        return initialMarginFraction;
    }

    public double maintenanceMarginFraction() {
        return maintenanceMarginFraction;
    }

    /** Interest posted per day-stride on margin debit (0 disables interest). */
    public double marginDailyRate() {
        return marginDailyRate;
    }

    /** A breaker for this preset, or null when the preset disables price bands. */
    public CircuitBreaker newCircuitBreaker(double referencePrice) {
        return priceBandsEnabled ? new CircuitBreaker(referencePrice, priceBandFraction, haltDurationTicks) : null;
    }

    /** A short-sale policy that honours this preset's shorting stance for the instrument. */
    public ShortSalePolicy newShortSalePolicy(boolean instrumentShortable) {
        return newShortSalePolicy(instrumentShortable, BorrowStatus.BORROWABLE);
    }

    /** A short-sale policy with the universe's borrow flag for the instrument. */
    public ShortSalePolicy newShortSalePolicy(boolean instrumentShortable, BorrowStatus borrow) {
        return new ShortSalePolicy(shortingUnrestricted || instrumentShortable, borrow);
    }
}
