package com.virtualinvestor.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.virtualinvestor.core.event.GameEvent;
import com.virtualinvestor.core.game.LaunchConfig;
import com.virtualinvestor.core.rules.RealismPreset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Margin-accounts 1.2: day-stride interest posts deterministically — two
 * identical runs journal identical InterestPosted streams, and replaying the
 * postings onto a fresh account reproduces the debit exactly.
 */
class MarginInterestReplayTest {

    private static final long MINUTE_MILLIS = 60_000L;

    @Test
    void identicalRunsPostIdenticalInterest() {
        List<GameEvent.InterestPosted> first = runWithDebit(42L);
        List<GameEvent.InterestPosted> second = runWithDebit(42L);

        assertTrue(!first.isEmpty(), "a debiting run must post interest");
        assertEquals(first, second, "same seed must journal the same postings");
    }

    @Test
    void replayReproducesDebitExactly() {
        List<GameEvent.InterestPosted> postings = runWithDebit(42L);
        double rate = RealismPreset.REALISTIC.marginDailyRate();

        com.virtualinvestor.core.participant.Account replay =
                new com.virtualinvestor.core.participant.Account("human", 100_000.0);
        replay.borrow(20_000.0);
        double expected = 20_000.0;
        for (int i = 0; i < postings.size(); i++) {
            double interest = expected * rate;
            expected += interest;
            assertEquals(interest, postings.get(i).interest(), 1e-9);
            replay.accrueInterest(rate);
        }
        assertEquals(expected, replay.debit(), 1e-6);
        assertEquals(postings.get(postings.size() - 1).debit(), replay.debit(), 1e-6);
    }

    private static List<GameEvent.InterestPosted> runWithDebit(long seed) {
        RunningRound round = new RunningRound("round-interest", seed,
                new LaunchConfig(100_000.0, 60L, RealismPreset.REALISTIC), MINUTE_MILLIS);
        round.start();
        round.participant("human").account().borrow(20_000.0);
        List<GameEvent.InterestPosted> postings = new ArrayList<>();
        for (int i = 0; i < 200 && !round.settled(); i++) {
            for (GameEvent event : round.step()) {
                if (event instanceof GameEvent.InterestPosted posted
                        && posted.participantId().equals("human")) {
                    postings.add(posted);
                }
            }
        }
        return postings;
    }
}
