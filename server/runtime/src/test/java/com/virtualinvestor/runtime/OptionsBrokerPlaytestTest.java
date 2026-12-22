package com.virtualinvestor.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.virtualinvestor.core.book.RestingOrder;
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
 * Realistic-options-broker 5.2: the full player loop headlessly — buy a
 * soon-expiry call, exercise it ITM early, hold a bell-expiry call to
 * auto-settle, and confirm the journal tells each outcome apart.
 */
class OptionsBrokerPlaytestTest {

    private static final long MINUTE_MILLIS = 60_000L;

    @Test
    void soonExpiryExercisedBellExpiryAutoSettles() {
        RunningRound round = new RunningRound("round-playtest", 11L,
                new LaunchConfig(100_000.0, 60L, RealismPreset.REALISTIC), MINUTE_MILLIS);
        round.start();
        String maker = round.institutions().get(0).id();
        String soon = "NVDO-C640-E1";
        String bell = "NVDO-C640";

        for (int i = 0; i < 8; i++) {
            round.step();
        }
        round.engines().get(soon).rest(new RestingOrder("m-s1", maker, soon, OrderSide.SELL, 0.80, 100L));
        round.engines().get(bell).rest(new RestingOrder("m-b1", maker, bell, OrderSide.SELL, 1.20, 100L));
        round.enqueue(new Command.PlaceOrder("buy-soon", "human", soon, OrderSide.BUY, OrderType.MARKET,
                3L, 0.0, 0.0, 0L));
        round.enqueue(new Command.PlaceOrder("buy-bell", "human", bell, OrderSide.BUY, OrderType.MARKET,
                2L, 0.0, 0.0, 0L));
        for (int i = 0; i < 5; i++) {
            round.step();
        }
        assertEquals(3L, round.participant("human").account().position(soon).netQty());
        assertEquals(2L, round.participant("human").account().position(bell).netQty());

        // Push the underlying deep ITM and exercise the soon leg early.
        round.engines().get("NVDO").setLastPrice(660.0);
        round.enqueue(new Command.ExerciseOption("ex-soon", "human", soon, 0L));
        List<GameEvent> seen = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            seen.addAll(round.step());
        }
        assertTrue(seen.stream().anyMatch(e -> e instanceof GameEvent.OptionExercised exercised
                && exercised.symbol().equals(soon) && exercised.settlementPrice() == 20.0),
                "the soon leg must exercise at intrinsic value");
        assertTrue(round.participant("human").account().position(soon).isFlat());
        assertEquals(2L, round.participant("human").account().position(bell).netQty(),
                "the bell leg must survive the early exercise");

        // Let the E1/E2 sweeps pass, then run to the bell.
        for (int i = 0; i < 500 && !round.settled(); i++) {
            seen.addAll(round.step());
        }
        assertTrue(round.settled(), "the round must settle by the close");
        assertTrue(round.participant("human").account().positions().isEmpty(),
                "nothing survives the bell");
        assertTrue(seen.stream().anyMatch(e -> e instanceof GameEvent.OptionSettled settled
                && settled.symbol().equals(bell)),
                "the bell leg must auto-settle with its own event");
        long exercises = seen.stream().filter(GameEvent.OptionExercised.class::isInstance).count();
        assertEquals(1L, exercises, "exactly one manual exercise in the journal");
    }
}
