package mcbot.aniruf.perception.threat;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import mcbot.aniruf.perception.threat.domain.ThreatParam;
import mcbot.aniruf.perception.threat.domain.ThreatResult;
import mcbot.aniruf.perception.threat.domain.ThreatResult.Assessment;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionCombat;
import mcbot.platform.api.entity.vision.domain.VisionContact;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import org.junit.Test;

public class ThreatAssessmentTest {
    private final ThreatAssessment evaluator = new ThreatAssessment();
    private AnirufRef binding = new AnirufRef(new EntityRef(new UUID(0, 0), "world"));
    private EntityRef ref = new EntityRef(new UUID(0, 1), "world");
    private final VisionCombat facts = new VisionCombat();
    private double health = 20, armor, velocity;
    private boolean locked = true;

    public ThreatAssessmentTest() {
        facts.setAttackDamage(5d);
        facts.setMeleeReach(2d);
    }

    private Assessment sample(long tick, double distance) {
        return frame(tick, distance).getAssessments().get(ref);
    }

    private ThreatResult frame(long tick, double distance) {
        var position = VecCoords.of(distance, 0, 0);
        var hit = new VisionEntityHit(ref, distance, position, locked || Boolean.TRUE.equals(facts.getAngryAtObserver()));
        var view = new VisionQueryResult(VecCoords.of(0, 0, 0), 0, 0, Optional.empty(), List.of(hit));
        var row = new VisionContact(ref, position, false, false, true);
        row.setVelocity(VecCoords.of(velocity, 0, 0));
        row.setTargetingObserver(locked);
        facts.setMeleeDistance(distance);
        row.setCombat(facts);
        view.supplement().setContacts(List.of(row));
        view.supplement().setObserverVelocity(VecCoords.of(0, 0, 0));
        view.supplement().setObserverDefense(new VisionCombat.Defense(health, 20d, 0d, armor, 0, false, false, false));
        return evaluator.assess(new ThreatParam(binding, tick, view));
    }

    private int benign(long now) {
        locked = false;
        var read = frame(now, 1);
        assertTrue(read.getAssessments().isEmpty());
        return read.getVigilance().getOrDefault(ref, 0);
    }

    @Test public void benignSamplesDoNotRefreshTheSlowCurveAndMissingHitsNeverSpawnRows() {
        assertEquals(53, (int) sample(0, 1).getScore());
        for (int t = 1; t < 40; t++) benign(t);
        assertEquals(27, benign(40));
        assertEquals(27, benign(40));
        assertEquals(13, benign(80));
        assertEquals(0, benign(320));

        locked = true;
        sample(400, 1);
        var empty = new VisionQueryResult(VecCoords.of(0, 0, 0), 0, 0, Optional.empty(), List.of());
        var missed = evaluator.assess(new ThreatParam(binding, 405L, empty));
        assertTrue(missed.getAssessments().isEmpty());
        assertTrue(missed.getVigilance().isEmpty());
        assertEquals(27, benign(440));
        binding = new AnirufRef(binding.entity());
        assertEquals(0, benign(441));
    }

    private int chase(int stride, int duration, int delay) {
        binding = new AnirufRef(binding.entity());
        locked = true;
        for (int t = 0; t <= duration; t += stride) {
            var observation = sample(t, 1);
            assertSame(observation, sample(t, 1));
        }
        return benign(duration + delay);
    }

    @Test public void sustainedAndRepeatedThreatsLastLongerWithoutCountingObservationsAsEpisodes() {
        health = 2;
        facts.setSwinging(true);
        int brief = chase(1, 0, 40);
        int prolonged = chase(1, 120, 40);
        assertTrue(prolonged > brief);
        assertEquals(prolonged, chase(4, 120, 40));
        assertEquals(prolonged, chase(20, 120, 40));
        assertEquals(brief, chase(4, 120, 200));
        binding = new AnirufRef(binding.entity());
        for (int t = 0; t <= 30; t += 10) {
            locked = true;
            sample(t, 1);
            benign(t + 1);
        }
        assertEquals(prolonged, benign(70));
        assertEquals(0, benign(1630));
    }

    @Test public void releaseAndTimeRollbackNeverCarryCurrentThreatOrResidualAcrossBindings() {
        sample(100, 1);
        assertTrue(benign(101) > 0);
        locked = true;
        assertEquals(21, (int) sample(102, 12).getScore());
        assertEquals(0, benign(99));
        locked = true;
        sample(105, 1);
        var original = ref;
        ref = new EntityRef(new UUID(0, 2), "world");
        assertEquals(0, benign(106));
        ref = new EntityRef(original.uuid(), "other");
        assertEquals(0, benign(107));
    }

    @Test public void crossingReachAndClosingMoveTheCurveButDoNotCreateHostility() {
        var still = sample(1, 6);
        velocity = -.5;
        var fast = sample(51, 6);
        assertTrue(still.getUrgency() < fast.getUrgency());
        velocity = 0;
        facts.setMeleeReach(6d);
        assertEquals(fast.getUrgency(), sample(101, 6).getUrgency());
        facts.setSwinging(true);
        assertTrue(sample(151, 6).getUrgency() > fast.getUrgency());
        velocity = -1;
        locked = false;
        assertNull(sample(201, 1));
        facts.setAngryAtObserver(true);
        assertNotNull(sample(251, 1));
    }

    @Test public void explicitObservationModesSeparateConfirmedUnknownAndResidualVigilance() {
        locked = true;
        var confirmed = sample(1, 2);
        assertEquals(ThreatObservationMode.CURRENT_CONFIRMED,
                ThreatObservation.classify(confirmed, null, true));

        facts.setRangedCapable(true);
        var unknownReach = sample(51, 10);
        assertEquals(ThreatObservationMode.CURRENT_CONFIRMED,
                ThreatObservation.classify(unknownReach, null, true));
        assertTrue(unknownReach.getRangedReachUnknown());

        locked = false;
        int residual = benign(120);
        assertTrue(residual > 0);
        assertEquals(ThreatObservationMode.RESIDUAL_VIGILANCE,
                ThreatObservation.classify(null, residual, false));

        assertNull(ThreatObservation.classify(null, null, false));
        assertNull(ThreatObservation.classify(null, null, null));
        assertEquals(ThreatObservationMode.CURRENT_CONFIRMED, ThreatObservation.classify(null, null, true));
        assertFalse(ThreatObservation.currentAttack(ThreatObservationMode.RESIDUAL_VIGILANCE));
    }

    @Test public void unknownRangeOrRangedIsNotCertifiedSafe() {
        var melee = sample(1, 10);
        facts.setRangedCapable(true);
        var ranged = sample(51, 10);
        assertTrue(ranged.getRangedReachUnknown());
        assertTrue(ranged.getScore() > melee.getScore());
        facts.setRangedCapable(false);
        facts.setMeleeReach(Double.NaN);
        facts.setAttackDamage(null);
        var unknown = sample(101, 10);
        assertNull(unknown.getMeleeReach());
        assertTrue(unknown.getConfidence() < melee.getConfidence());
        assertTrue(unknown.getScore() > 0);
    }

    @Test public void finalAttributeAndSeparateEnchantmentAreAppliedOnlyOnce() {
        var base = sample(1, 2);
        facts.setEnchantmentBonus(3d);
        var boosted = sample(51, 2);
        assertTrue(boosted.getPotential() > base.getPotential());
        facts.setAttackDamage(8d);
        facts.setEnchantmentBonus(null);
        assertEquals(boosted, sample(101, 2));
        armor = 20;
        assertTrue(sample(151, 2).getPotential() < boosted.getPotential());
        health = 2;
        assertTrue(sample(201, 2).getPotential() > boosted.getPotential());
    }

    @Test public void fastRiseSlowFallWithElapsedTicksAndNoCrossEntityHistory() {
        int low = sample(1, 12).getScore();
        int high = sample(51, 1).getScore();
        var first = sample(52, 12);
        assertSame(first, sample(52, 12));
        assertTrue(first.getScore() > (low + high) / 2);
        int later = sample(62, 12).getScore();
        assertTrue(later < first.getScore() && later > low);
        assertTrue(sample(63, 1).getScore() > (low + high) / 2);
        binding = new AnirufRef(binding.entity());
        assertEquals(low, (int) sample(64, 12).getScore());
        sample(65, 1);
        ref = new EntityRef(new UUID(0, 2), "world");
        assertEquals(low, (int) sample(66, 12).getScore());
        ref = new EntityRef(ref.uuid(), "another");
        assertNull(sample(67, 1));
    }
}
