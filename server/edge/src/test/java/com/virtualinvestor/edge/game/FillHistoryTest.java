package com.virtualinvestor.edge.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.virtualinvestor.core.domain.OrderEventKind;
import com.virtualinvestor.core.domain.OrderSide;
import com.virtualinvestor.core.domain.OrderStatus;
import com.virtualinvestor.core.domain.OrderType;
import com.virtualinvestor.core.event.GameEvent;
import com.virtualinvestor.persist.event.SequencedEvent;
import com.virtualinvestor.runtime.FeeSchedule;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Portfolio-tab 2.1: the journal fold is participant-scoped and aggregates per order. */
class FillHistoryTest {

    private static GameEvent.OrderReport report(String orderId, String participant, OrderEventKind event,
            long filled, double price, long tick) {
        return new GameEvent.OrderReport(orderId, participant, "NVDO", OrderSide.BUY, OrderType.MARKET, 10L,
                price, filled, 10L - filled,
                event == OrderEventKind.FILL ? OrderStatus.FILLED : OrderStatus.PARTIAL, event, null, tick);
    }

    @Test
    void fillsAggregatePerOrderForTheRequesterOnly() {
        List<SequencedEvent> events = List.of(
                new SequencedEvent(1L, report("o1", "human", OrderEventKind.PARTIAL_FILL, 4L, 100.0, 5L)),
                new SequencedEvent(2L, report("o2", "rival-1", OrderEventKind.FILL, 10L, 101.0, 5L)),
                new SequencedEvent(3L, report("o1", "human", OrderEventKind.FILL, 10L, 100.5, 6L)),
                new SequencedEvent(4L, new GameEvent.Tick(6L, 600L)));

        List<FillHistory.FillRow> rows = FillHistory.fold(events, "human", FeeSchedule.fixed(0.01, 2.0));

        assertEquals(1, rows.size());
        FillHistory.FillRow row = rows.get(0);
        assertEquals("o1", row.orderId());
        assertEquals(10L, row.filledQuantity());
        assertEquals(100.5, row.price(), 1e-9);
        assertEquals(6L, row.tick());
        assertEquals(2.0, row.fee(), 1e-9, "10 shares at 0.01 binds the 2.00 minimum");
    }

    @Test
    void noFillsMeansNoRows() {
        List<SequencedEvent> events = List.of(
                new SequencedEvent(1L, report("o1", "human", OrderEventKind.REJECTED, 0L, 0.0, 5L)));

        assertTrue(FillHistory.fold(events, "human", FeeSchedule.none()).isEmpty());
    }

    @Test
    void settlementClosesAppearAsRows() {
        List<SequencedEvent> events = List.of(
                new SequencedEvent(1L, new GameEvent.FuturesSettled("human", "NVDO-F", 5L, 650.0, 60L)),
                new SequencedEvent(2L, new GameEvent.OptionSettled("rival-1", "NVDO-C640", 5L, 10.0, 60L)),
                new SequencedEvent(3L, new GameEvent.OptionSettled("human", "NVDO-P640", 5L, 0.0, 60L)),
                new SequencedEvent(4L, new GameEvent.OptionExercised("human", "NVDO-C640-E1", 5L, 12.0, 61L)));

        List<FillHistory.FillRow> rows = FillHistory.fold(events, "human", FeeSchedule.none());

        assertEquals(3, rows.size());
        assertEquals("NVDO-F", rows.get(0).symbol());
        assertEquals(650.0, rows.get(0).price(), 1e-9);
        assertEquals(0.0, rows.get(0).fee(), 1e-9);
        assertEquals("NVDO-P640", rows.get(1).symbol());
        assertEquals("exercise", rows.get(2).orderId());
        assertEquals("NVDO-C640-E1", rows.get(2).symbol());
        assertEquals(12.0, rows.get(2).price(), 1e-9);
    }

    @Test
    void seriesFillsPriceSeriesFees() {
        GameEvent.OrderReport fill = new GameEvent.OrderReport("o9", "human", "NVDO-F", OrderSide.BUY,
                OrderType.LIMIT, 5L, 640.0, 5L, 0L, OrderStatus.FILLED, OrderEventKind.FILL, null, 7L);
        List<SequencedEvent> events = List.of(new SequencedEvent(1L, fill));

        List<FillHistory.FillRow> rows =
                FillHistory.fold(events, "human", FeeSchedule.fixed(0.01, 2.0, 0.001, 1.0));

        assertEquals(1, rows.size());
        assertEquals(Math.max(1.0, 0.001 * 5L * 640.0), rows.get(0).fee(), 1e-9);
    }
}
