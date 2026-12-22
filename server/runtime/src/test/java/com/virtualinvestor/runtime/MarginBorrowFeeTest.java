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
 * Margin-accounts 3.2: day-stride borrow fees post per short name — doubled
 * for hard-to-borrow names — and identical seeds journal identical streams.
 */
class MarginBorrowFeeTest {

    private static final long MINUTE_MILLIS = 60_000L;

    @Test
    void hardToBorrowPaysDoublePerUnitValue() {
        RunResult run = runWithShorts(21L);

        GameEvent.BorrowFeePosted gnom = run.postings.stream()
                .filter(e -> e.symbol().equals("GNOM")).findFirst().orElseThrow();
        GameEvent.BorrowFeePosted nvdo = run.postings.stream()
                .filter(e -> e.symbol().equals("NVDO")).findFirst().orElseThrow();

        // Same 10-share shape on the same stride: fee scales with short value,
        // and GNOM doubles the per-value rate as hard-to-borrow.
        double gnomRate = gnom.fee() / (10.0 * run.marks.get(gnom.tick()).get("GNOM"));
        double nvdoRate = nvdo.fee() / (10.0 * run.marks.get(nvdo.tick()).get("NVDO"));
        assertEquals(2.0 * nvdoRate, gnomRate, 1e-9);
    }

    @Test
    void borrowFeeStreamsAreDeterministic() {
        assertEquals(runWithShorts(21L).postings, runWithShorts(21L).postings);
    }

    private record RunResult(List<GameEvent.BorrowFeePosted> postings,
            java.util.Map<Long, java.util.Map<String, Double>> marks) {
    }

    private static RunResult runWithShorts(long seed) {
        RunningRound round = new RunningRound("round-borrow", seed,
                new LaunchConfig(100_000.0, 60L, RealismPreset.REALISTIC), MINUTE_MILLIS);
        round.setFeeSchedule("human", FeeSchedule.fixed(0.01, 2.0, 0.001, 1.0, 1.0, 0.001));
        round.start();
        String maker = round.institutions().get(0).id();
        for (int i = 0; i < 8; i++) {
            round.step();
        }
        // Seed resting bids so the market shorts fill without waiting on makers.
        round.engines().get("GNOM").rest(new RestingOrder("b-g", maker, "GNOM", OrderSide.BUY, 80.0, 100L));
        round.engines().get("NVDO").rest(new RestingOrder("b-n", maker, "NVDO", OrderSide.BUY, 600.0, 100L));
        round.enqueue(new Command.PlaceOrder("short-gnom", "human", "GNOM", OrderSide.SELL,
                OrderType.MARKET, 10L, 0.0, 0.0, 0L));
        round.enqueue(new Command.PlaceOrder("short-nvdo", "human", "NVDO", OrderSide.SELL,
                OrderType.MARKET, 10L, 0.0, 0.0, 0L));
        List<GameEvent.BorrowFeePosted> postings = new ArrayList<>();
        java.util.Map<Long, java.util.Map<String, Double>> marks = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 200 && !round.settled(); i++) {
            for (GameEvent event : round.step()) {
                if (event instanceof GameEvent.BorrowFeePosted posted
                        && posted.participantId().equals("human")) {
                    postings.add(posted);
                }
            }
            marks.put(round.tick(), new java.util.LinkedHashMap<>(round.marks()));
        }
        assertTrue(postings.stream().anyMatch(e -> e.symbol().equals("GNOM")), "GNOM must post fees");
        assertTrue(postings.stream().anyMatch(e -> e.symbol().equals("NVDO")), "NVDO must post fees");
        return new RunResult(postings, marks);
    }
}
