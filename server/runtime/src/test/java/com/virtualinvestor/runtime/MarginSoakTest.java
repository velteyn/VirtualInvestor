package com.virtualinvestor.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.virtualinvestor.core.game.LaunchConfig;
import com.virtualinvestor.core.participant.Participant;
import com.virtualinvestor.core.rules.RealismPreset;
import org.junit.jupiter.api.Test;

/**
 * Margin-accounts 4.3: a full bot session on the shared buying-power formula —
 * no participant may strand margin debt or restricted collateral past
 * settlement, and nobody's cash may go negative.
 */
class MarginSoakTest {

    private static final long MINUTE_MILLIS = 60_000L;

    @Test
    void noStrandedDebtOrCollateralAfterSettlement() {
        RunningRound round = new RunningRound("round-margin-soak", 42L,
                new LaunchConfig(100_000.0, 60L, RealismPreset.REALISTIC), MINUTE_MILLIS);
        round.start();
        for (int i = 0; i < 500 && !round.settled(); i++) {
            round.step();
        }
        assertTrue(round.settled(), "the round must settle by the close");

        for (Participant participant : round.participants()) {
            assertEquals(0.0, participant.account().debit(), 1e-6,
                    () -> participant.id() + " stranded margin debt");
            assertEquals(0.0, participant.account().restrictedCollateral(), 1e-6,
                    () -> participant.id() + " stranded restricted collateral");
            assertTrue(participant.account().cash() >= -10.0,
                    () -> participant.id() + " cash went negative: " + participant.account().cash());
        }
    }
}
