package com.virtualinvestor.runtime;

/**
 * A bank's broker tariff applied per execution (player-accounts 5.1): the greater
 * of a ticket minimum and a per-share commission on the filled quantity. Derivative
 * fills pay a percentage of notional under the bank's series terms instead. A pure
 * function of the fill, so replays deduct identically.
 */
public interface FeeSchedule {

    double feeFor(long filledQuantity);

    /**
     * Percentage-of-notional fee for a derivatives fill. The default is the legacy
     * fallback (equity terms applied to contracts) for schedules that predate series
     * terms; bank schedules built with series terms override it.
     */
    default double feeForSeries(long filledContracts, double notional) {
        return feeFor(filledContracts);
    }

    /**
     * Multiplier on the preset's daily margin-loan rate (margin-accounts 2.4):
     * discount banks price leverage cheaper, premium banks dearer. Defaults to 1.
     */
    default double marginRateMultiplier() {
        return 1.0;
    }

    /**
     * Daily borrow fee on short stock value, as a fraction of the short mark.
     * Defaults to zero (unborrowable-by-default schedules stay free of fees).
     */
    default double borrowFeeDailyRate() {
        return 0.0;
    }

    /** No fees (tests and any participant without a bank). */
    static FeeSchedule none() {
        return new FeeSchedule() {
            @Override
            public double feeFor(long filledQuantity) {
                return 0.0;
            }

            @Override
            public double feeForSeries(long filledContracts, double notional) {
                return 0.0;
            }
        };
    }

    static FeeSchedule fixed(double feePerShare, double ticketMinimum) {
        if (feePerShare < 0.0 || ticketMinimum < 0.0) {
            throw new IllegalArgumentException("fee terms must not be negative");
        }
        return new FeeSchedule() {
            @Override
            public double feeFor(long filledQuantity) {
                return Math.max(ticketMinimum, feePerShare * filledQuantity);
            }
        };
    }

    static FeeSchedule fixed(double feePerShare, double ticketMinimum, double seriesRate,
            double seriesMinimum) {
        if (seriesRate < 0.0 || seriesMinimum < 0.0) {
            throw new IllegalArgumentException("series fee terms must not be negative");
        }
        FeeSchedule equity = fixed(feePerShare, ticketMinimum);
        return new FeeSchedule() {
            @Override
            public double feeFor(long filledQuantity) {
                return equity.feeFor(filledQuantity);
            }

            @Override
            public double feeForSeries(long filledContracts, double notional) {
                if (!Double.isFinite(notional) || notional < 0.0) {
                    throw new IllegalArgumentException("notional must be finite and non-negative");
                }
                return Math.max(seriesMinimum, seriesRate * notional);
            }
        };
    }

    static FeeSchedule fixed(double feePerShare, double ticketMinimum, double seriesRate,
            double seriesMinimum, double marginRateMultiplier, double borrowFeeDailyRate) {
        if (marginRateMultiplier < 0.0 || borrowFeeDailyRate < 0.0) {
            throw new IllegalArgumentException("margin terms must not be negative");
        }
        FeeSchedule base = fixed(feePerShare, ticketMinimum, seriesRate, seriesMinimum);
        return new FeeSchedule() {
            @Override
            public double feeFor(long filledQuantity) {
                return base.feeFor(filledQuantity);
            }

            @Override
            public double feeForSeries(long filledContracts, double notional) {
                return base.feeForSeries(filledContracts, notional);
            }

            @Override
            public double marginRateMultiplier() {
                return marginRateMultiplier;
            }

            @Override
            public double borrowFeeDailyRate() {
                return borrowFeeDailyRate;
            }
        };
    }
}
