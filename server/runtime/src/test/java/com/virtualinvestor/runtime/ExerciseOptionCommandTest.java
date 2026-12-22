package com.virtualinvestor.runtime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.virtualinvestor.core.command.Command;
import com.virtualinvestor.core.domain.OrderSide;
import com.virtualinvestor.core.domain.OrderType;
import com.virtualinvestor.core.event.GameEvent;
import com.virtualinvestor.core.game.LaunchConfig;
import com.virtualinvestor.core.rules.RealismPreset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Realistic-options-broker 3.3: an exercise command over the live round closes
 * a net-long option for cash and journals the exercise.
 */
class ExerciseOptionCommandTest {

    private static final long MINUTE_MILLIS = 60_000L;

    @Test
    void exerciseCommandClosesLiveLongForIntrinsic() {
        RunningRound round = new RunningRound("round-exercise", 7L,
                new LaunchConfig(100_000.0, 60L, RealismPreset.REALISTIC), MINUTE_MILLIS);
        round.start();
        String symbol = "NVDO-C640-E1";

        // Seed one resting ask so the market buy fills deterministically
        // (makers refresh on their own cadence; the test must not wait on it).
        String maker = round.institutions().get(0).id();
        round.engines().get(symbol).rest(new com.virtualinvestor.core.book.RestingOrder(
                "m-ask", maker, symbol, OrderSide.SELL, 0.80, 100L));
        // Opening auction rejects series orders: wait for continuous trading.
        for (int i = 0; i < 8; i++) {
            round.step();
        }
        round.enqueue(new Command.PlaceOrder("ex-buy", "human", symbol, OrderSide.BUY,
                OrderType.MARKET, 3L, 0.0, 0.0, 0L));
        for (int i = 0; i < 5; i++) {
            round.step();
        }
        assertFalse(round.participant("human").account().position(symbol).isFlat(),
                "the long must open before exercising");

        // Push the underlying deep ITM, then exercise for intrinsic value.
        round.engines().get("NVDO").setLastPrice(660.0);
        round.enqueue(new Command.ExerciseOption("ex-1", "human", symbol, 0L));
        List<GameEvent> seen = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            seen.addAll(round.step());
        }

        assertTrue(seen.stream().anyMatch(e -> e instanceof GameEvent.OptionExercised exercised
                && exercised.participantId().equals("human")
                && exercised.symbol().equals(symbol)
                && exercised.quantity() == 3L
                && exercised.settlementPrice() == 20.0),
                "the exercise must journal an OptionExercised event at intrinsic value");
        assertTrue(round.participant("human").account().position(symbol).isFlat(),
                "the position must close");
    }

    @Test
    void exerciseWithoutLongRejects() {
        RunningRound round = new RunningRound("round-exercise-reject", 7L,
                new LaunchConfig(100_000.0, 60L, RealismPreset.REALISTIC), MINUTE_MILLIS);
        round.start();
        for (int i = 0; i < 6; i++) {
            round.step();
        }

        round.enqueue(new Command.ExerciseOption("ex-noop", "human", "NVDO-C640-E1", 0L));
        List<GameEvent> seen = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            seen.addAll(round.step());
        }

        assertTrue(seen.stream().anyMatch(e -> e instanceof GameEvent.OrderReport report
                && report.orderId().equals("ex-noop")
                && report.status() == com.virtualinvestor.core.domain.OrderStatus.REJECTED),
                "exercising nothing must report a rejection");
    }
}
