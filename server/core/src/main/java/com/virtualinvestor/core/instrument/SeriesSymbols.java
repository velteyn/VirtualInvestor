package com.virtualinvestor.core.instrument;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The symbol convention for derivative series (design D1). A series symbol names its
 * underlying outright so halt propagation, margining, and settlement can resolve the
 * underlying without a side catalog:
 *
 * <ul>
 *   <li>Futures: {@code NVDO-F}</li>
 *   <li>Calls: {@code NVDO-C640}, puts: {@code NVDO-P640}</li>
 * </ul>
 *
 * <p>Strikes are canonical decimal text on the series tick grid, so formatting then
 * parsing round-trips exactly.
 */
public final class SeriesSymbols {

    private static final Pattern SERIES =
            Pattern.compile("^([A-Z0-9]+)-(F|C(\\d+(?:\\.\\d+)?)|P(\\d+(?:\\.\\d+)?))(?:-E([123]))?$");

    /** Expiry legs per round: E1 ≈ one third, E2 ≈ two thirds, E3 = the bell. */
    public static final int EXPIRY_E1 = 1;
    public static final int EXPIRY_E2 = 2;
    public static final int EXPIRY_BELL = 3;

    /**
     * Tick at which an expiry leg settles, as a fraction of the round duration.
     * E1 ≈ one third, E2 ≈ two thirds, E3 = the bell (duration tick).
     */
    public static long expiryTick(int expiry, long durationTicks) {
        if (expiry < EXPIRY_E1 || expiry > EXPIRY_BELL) {
            throw new IllegalArgumentException("expiry must be E1-E3, was " + expiry);
        }
        if (durationTicks <= 0L) {
            throw new IllegalArgumentException("durationTicks must be positive, was " + durationTicks);
        }
        return switch (expiry) {
            case EXPIRY_E1 -> durationTicks / 3L;
            case EXPIRY_E2 -> (2L * durationTicks) / 3L;
            default -> durationTicks;
        };
    }

    /** What a series symbol denotes. Multiplier is fixed at 1.0 in v1. */
    public enum SeriesKind {
        FUTURE,
        CALL,
        PUT
    }

    /** Resolved terms of a series symbol. {@code strike} is NaN for futures. */
    public record SeriesTerms(SeriesKind kind, String underlying, double strike, double multiplier, int expiry) {
        public SeriesTerms {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(underlying, "underlying");
            if (multiplier <= 0.0) {
                throw new IllegalArgumentException("multiplier must be positive, was " + multiplier);
            }
            if (expiry < EXPIRY_E1 || expiry > EXPIRY_BELL) {
                throw new IllegalArgumentException("expiry must be E1-E3, was " + expiry);
            }
        }

        public boolean isOption() {
            return kind == SeriesKind.CALL || kind == SeriesKind.PUT;
        }

        /** True when this series settles at the closing bell (bare or -E3 symbol). */
        public boolean isBellExpiry() {
            return expiry == EXPIRY_BELL;
        }
    }

    private SeriesSymbols() {
    }

    public static String futureSymbol(String underlying) {
        requireUnderlying(underlying);
        return underlying + "-F";
    }

    public static String callSymbol(String underlying, double strike) {
        return optionSymbol(underlying, strike, "C", EXPIRY_BELL);
    }

    public static String putSymbol(String underlying, double strike) {
        return optionSymbol(underlying, strike, "P", EXPIRY_BELL);
    }

    /** Option symbol for an explicit expiry leg (1-3, bare symbols mean E3). */
    public static String callSymbol(String underlying, double strike, int expiry) {
        return optionSymbol(underlying, strike, "C", expiry);
    }

    /** Option symbol for an explicit expiry leg (1-3, bare symbols mean E3). */
    public static String putSymbol(String underlying, double strike, int expiry) {
        return optionSymbol(underlying, strike, "P", expiry);
    }

    private static String optionSymbol(String underlying, double strike, String leg) {
        return optionSymbol(underlying, strike, leg, EXPIRY_BELL);
    }

    private static String optionSymbol(String underlying, double strike, String leg, int expiry) {
        requireUnderlying(underlying);
        if (!Double.isFinite(strike) || strike <= 0.0) {
            throw new IllegalArgumentException("strike must be a positive finite price, was " + strike);
        }
        if (expiry < EXPIRY_E1 || expiry > EXPIRY_BELL) {
            throw new IllegalArgumentException("expiry must be E1-E3, was " + expiry);
        }
        String base = underlying + "-" + leg + strikeText(strike);
        return expiry == EXPIRY_BELL ? base : base + "-E" + expiry;
    }

    /** Canonical strike text: plain decimal with trailing zeros stripped. */
    public static String strikeText(double strike) {
        return new BigDecimal(Double.toString(strike)).stripTrailingZeros().toPlainString();
    }

    /** Resolve a series symbol, or empty when the symbol is not a series. */
    public static Optional<SeriesTerms> parse(String symbol) {
        if (symbol == null) {
            return Optional.empty();
        }
        Matcher matcher = SERIES.matcher(symbol);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        String underlying = matcher.group(1);
        String leg = matcher.group(2);
        if (leg.equals("F")) {
            return Optional.of(new SeriesTerms(SeriesKind.FUTURE, underlying, Double.NaN, 1.0, EXPIRY_BELL));
        }
        String strikeText = leg.startsWith("C") ? matcher.group(3) : matcher.group(4);
        double strike = Double.parseDouble(strikeText);
        if (!(strike > 0.0)) {
            return Optional.empty();
        }
        String expiryText = matcher.group(5);
        int expiry = expiryText == null ? EXPIRY_BELL : Integer.parseInt(expiryText);
        SeriesKind kind = leg.startsWith("C") ? SeriesKind.CALL : SeriesKind.PUT;
        return Optional.of(new SeriesTerms(kind, underlying, strike, 1.0, expiry));
    }

    public static boolean isSeriesSymbol(String symbol) {
        return parse(symbol).isPresent();
    }

    private static void requireUnderlying(String underlying) {
        if (underlying == null || underlying.isBlank()) {
            throw new IllegalArgumentException("underlying must not be blank");
        }
        if (!underlying.matches("[A-Z0-9]+")) {
            throw new IllegalArgumentException("underlying must be an uppercase alphanumeric ticker, was " + underlying);
        }
    }
}
