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
 * Margin-accounts 5.2: the full leverage loop headlessly — a 2x margined buy
 * books debt, the day-stride posts interest, a partial sale repays the debit
 * first, and a crash triggers a margin call that flattens the book.
 */
class MarginPlaytestTest {

    private static final long MINUTE_MILLIS = 60_000L;

    @Test
    void marginedBuyInterestRepayThenLiquidate() {
        // A long round leaves room for buy, stride interest, trim and crash.
        RunningRound round = new RunningRound("round-margin-play", 99L,
                new LaunchConfig(100_000.0, 240L, RealismPreset.REALISTIC), MINUTE_MILLIS);
        round.start();
        String maker = round.institutions().get(0).id();
        // A 240-minute round opens with a long auction; wait for continuous trading.
        for (int i = 0; i < 25; i++) {
            round.step();
        }

        // 2x margined buy: 300 NVDO at a fixed 640 (192k on 100k cash).
        round.engines().get("NVDO").rest(new RestingOrder("m-ask", maker, "NVDO",
                OrderSide.SELL, 640.0, 1_000L));
        round.enqueue(new Command.PlaceOrder("m-buy", "human", "NVDO", OrderSide.BUY,
                OrderType.LIMIT, 300L, 640.0, 0.0, 0L));
        for (int i = 0; i < 5; i++) {
            round.step();
        }
        assertEquals(300L, round.participant("human").account().position("NVDO").netQty());
        double debtAfterBuy = round.participant("human").account().debit();
        assertTrue(debtAfterBuy > 0.0, "the shortfall must book as debit, was " + debtAfterBuy);

        // Overnight: the stride posts interest on the debit.
        List<GameEvent> seen = new ArrayList<>();
        for (int i = 0; i < 200 && seen.stream().noneMatch(GameEvent.InterestPosted.class::isInstance)
                && !round.settled(); i++) {
            seen.addAll(round.step());
        }
        assertTrue(seen.stream().anyMatch(e -> e instanceof GameEvent.InterestPosted posted
                && posted.participantId().equals("human")), "interest must post on the debit");

        // Partial sale repays the debit first: cash stays put until debt clears.
        double cashBefore = round.participant("human").account().cash();
        double mark = round.marks().get("NVDO");
        round.engines().get("NVDO").rest(new RestingOrder("m-bid", maker, "NVDO",
                OrderSide.BUY, mark, 1_000L));
        round.enqueue(new Command.PlaceOrder("m-trim", "human", "NVDO", OrderSide.SELL,
                OrderType.MARKET, 100L, 0.0, 0.0, 0L));
        for (int i = 0; i < 5; i++) {
            round.step();
        }
        assertEquals(200L, round.participant("human").account().position("NVDO").netQty());
        assertTrue(round.participant("human").account().debit() < debtAfterBuy,
                "sale proceeds must repay debit first");
        assertEquals(cashBefore, round.participant("human").account().cash(), 1e-6,
                "cash stays put while debt remains");

        // Crash it during the closing auction: bots only print in continuous
        // trading, so with the tape frozen the breached mark reaches the
        // margin check intact — call, then flatten to compliance.
        for (; round.tick() < 225 && !round.settled();) {
            round.step();
        }
        List<GameEvent> crash = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            round.engines().get("NVDO").setLastPrice(100.0);
            crash.addAll(round.step());
        }
        assertTrue(crash.stream().anyMatch(e -> e instanceof GameEvent.MarginCallIssued call
                && call.participantId().equals("human")),
                "the crash must trigger the human's margin call");
        assertTrue(round.participant("human").account().positions().isEmpty()
                || round.participant("human").account().position("NVDO").isFlat(),
                "the book must flatten to compliance");
    }
}
