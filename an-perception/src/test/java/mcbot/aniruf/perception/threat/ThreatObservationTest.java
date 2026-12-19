package mcbot.aniruf.perception.threat;

import static org.junit.Assert.*;

import mcbot.aniruf.perception.threat.domain.ThreatResult.Assessment;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import org.junit.Test;

public class ThreatObservationTest {

    @Test public void benignOrAbsentHostilityIsNonThreatNotUnknown() {
        assertNull(ThreatObservation.modeAtSample(null, null, false));
        assertNull(ThreatObservation.modeAtSample(null, null, null));
    }

    @Test public void declaredHostileWithoutAssessmentIsCurrentConfirmed() {
        assertEquals(ThreatObservationMode.CURRENT_CONFIRMED, ThreatObservation.modeAtSample(null, null, true));
    }

    @Test public void assessmentStaysConfirmedWhenReachUnknown() {
        var assessment = new Assessment(20, 30, 40, 50, null, true);
        assertEquals(ThreatObservationMode.CURRENT_CONFIRMED, ThreatObservation.modeAtSample(assessment, null, true));
    }

    @Test public void residualVigilanceIsNotCurrentAttack() {
        assertEquals(ThreatObservationMode.RESIDUAL_VIGILANCE, ThreatObservation.modeAtSample(null, 15, false));
        assertFalse(ThreatObservation.currentAttack(ThreatObservationMode.RESIDUAL_VIGILANCE));
    }
}