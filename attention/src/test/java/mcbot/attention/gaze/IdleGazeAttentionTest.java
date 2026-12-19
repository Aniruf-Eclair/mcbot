package mcbot.attention.gaze;

import static mcbot.attention.gaze.enums.IdleGazeCoverage.*;
import static mcbot.attention.gaze.enums.IdleGazeRange.*;
import static mcbot.attention.gaze.enums.IdleGazeReturnStyle.*;
import static mcbot.attention.gaze.enums.IdleGazeSector.*;
import static mcbot.attention.gaze.enums.IdleGazeSource.*;
import static mcbot.attention.gaze.enums.IdleGazeStage.*;
import static mcbot.attention.gaze.enums.IdleGazeStrength.*;
import static mcbot.attention.gaze.enums.IdleGazeTarget.*;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import mcbot.attention.gaze.domain.IdleGazeEvidenceView;
import mcbot.attention.gaze.domain.IdleGazeFeedbackParam;
import mcbot.attention.gaze.domain.IdleGazeQueryParam;
import mcbot.attention.gaze.domain.IdleGazeSnapshotParam;
import mcbot.attention.gaze.domain.IdleGazeSourceView;
import mcbot.attention.gaze.domain.IdleGazeSuggestionResult;
import mcbot.attention.gaze.enums.IdleGazeSector;
import mcbot.attention.gaze.enums.IdleGazeSource;
import mcbot.attention.gaze.enums.IdleGazeStage;
import mcbot.attention.wake.domain.WakeSignal;
import mcbot.attention.wake.enums.WakePriority;
import mcbot.attention.wake.source.GazeWakeController;
import mcbot.common.spatial.Vec3d;
import org.junit.Test;

public class IdleGazeAttentionTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final Vec3d RUNNING = Vec3d.of(0.15, 0, 0);
    private final IdleGazeAttention attention = new IdleGazeAttention();

    @Test
    public void aPassingPlayerWinsOverSheepAndFreshSamplesExtendTheSameOrdinaryOffer() {
        publish(40, batch(CENTER, 1, center(40, 10, "sheep", "minecraft:sheep", 0, Vec3d.ZERO)),
                batch(PERIPHERAL, 1, sheep(40)));
        assertNull(suggest(40));

        Long id = null;
        for (int tick = 44; tick <= 144; tick += 4) {
            suggest(tick);
            var player = center(tick, tick, "player", "minecraft:player", 0, RUNNING);
            publish(tick, batch(CENTER, tick, player), batch(PERIPHERAL, tick, sheep(tick)));
            var result = suggest(tick + 1);
            assertEquals(POINT, result.getTarget());
            assertEquals(player.getHitPos(), result.getHitPos());
            assertEquals(REST_HEADING, result.getReturnStyle());
            assertFalse(result.isInterruptPause());
            assertEquals(tick + 12L, result.getExpiresTick().longValue());
            if (id == null) id = result.getSuggestionId();
            assertEquals(id, result.getSuggestionId());
        }
        assertNull(suggest(156));
    }

    @Test
    public void nearSilentApproachInterruptsAndCenterConfirmationAfterTurnDoesNotReplay() {
        var approach = impression(100, 1L, null, NORTH, true);
        publish(100, batch(INTUITION, 1, approach));
        var first = suggest(101);
        assertEquals(WORLD_SECTOR, first.getTarget());
        assertEquals(NORTH, first.getSector());
        assertTrue(first.isInterruptPause());

        long id = first.getSuggestionId();
        feedback(101, id, true, ACCEPTED, null, null);
        feedback(102, id, true, TURN_COMMITTED, -180f, null);
        feedback(105, id, true, ARRIVED, -180f, 180f);
        var nowVisible = center(105, 2, "target", "minecraft:zombie", 180, RUNNING);
        publish(105, batch(CENTER, 2, nowVisible));
        assertNull(suggest(106));

        suggest(116);
        feedback(116, id, true, COMPLETED, null, null);
        var remains = impression(116, 3, "target", NORTH, false);
        publish(116, batch(INTUITION, 3, remains));
        assertNull(suggest(117));

        suggest(120);
        publish(120, batch(INTUITION, 4, impression(120, 4, "target", NORTH, true)));
        var again = suggest(121);
        assertTrue(again.isInterruptPause());
        assertNotEquals(first.getSuggestionId(), again.getSuggestionId());
    }

    @Test
    public void aNearbyHerdHabituatesAcrossAPauseButIndependentCloseApproachStillWins() {
        publish(50, batch(CENTER, 1, center(50, 1, "first", "minecraft:sheep", 0, RUNNING)));
        var first = suggest(50);
        feedback(50, first.getSuggestionId(), true, ACCEPTED, null, null);
        suggest(120);
        publish(120, batch(CENTER, 2, center(120, 2, "different", "minecraft:sheep", 0, RUNNING)));
        assertNull(suggest(120));

        var close = impression(121, 3, "different", SOUTH, true);
        close.setType("minecraft:sheep");
        publish(121, batch(INTUITION, 1, close));
        assertTrue(suggest(121).isInterruptPause());
    }

    @Test
    public void fallbackTurnAndShiftOfSampledPoseDoNotTurnStaticGeometryIntoMotion() {
        var first = center(70, 1, "target", "minecraft:player", 0, null);
        publish(70, batch(CENTER, 1, first));
        assertNull(suggest(70));
        feedback(70, 55, false, ACCEPTED, null, null);
        feedback(71, 55, false, TURN_COMMITTED, 90f, null);
        suggest(74);
        feedback(74, 55, false, ARRIVED, 90f, 30f); // Conflicting pose stays unconfirmed.
        var shifted = center(74, 2, "target", "minecraft:player", 30f, null);
        shifted.setHitPos(Vec3d.of(-1, 0, 2));
        publish(74, batch(CENTER, 2, shifted), new IdleGazeSourceView(PERIPHERAL, 2L, PARTIAL, true, List.of()));
        assertNull(suggest(75));

        feedback(76, 55, false, TURN_COMMITTED, 0f, null);
        suggest(78);
        var lookedBack = center(78, 3, "target", "minecraft:player", shifted.getYaw(), null);
        lookedBack.setHitPos(Vec3d.of(0, 0, 3));
        publish(78, batch(CENTER, 3, lookedBack));
        assertNull(suggest(79));
    }

    @Test
    public void independentlyMeasuredWorldDisplacementCanRenewAnAcceptedOffer() {
        var initial = center(90, 1, "runner", "minecraft:player", 0, RUNNING);
        publish(90, batch(CENTER, 1, initial));
        var first = suggest(90);
        feedback(90, first.getSuggestionId(), true, ACCEPTED, null, null);

        for (int tick = 94; tick <= 102; tick += 4) {
            suggest(tick);
            var next = center(tick, tick, "runner", "minecraft:player", 0, RUNNING);
            next.setHitPos(Vec3d.of(0, 0, 3 + (tick - 90) / 8.0));
            publish(tick, batch(CENTER, tick, next));
        }
        assertNotEquals(first.getSuggestionId(), suggest(102).getSuggestionId());
    }

    @Test
    public void soundKeepsItsSampleBearingAndMergedStepsKeepTheirIdThroughOtherGlances() {
        var step = impression(100, 1, "walker", NORTHWEST, null);
        step.setSoundClass("footstep");
        publish(100, batch(SOUND, 1, step));
        var first = suggest(101);
        assertEquals(NORTHWEST, first.getSector());
        assertFalse(first.isInterruptPause());
        feedback(101, first.getSuggestionId(), true, ACCEPTED, null, null);
        feedback(102, first.getSuggestionId(), true, YIELDED, null, null);

        var bang = impression(103, 2, "door", EAST, null);
        bang.setSoundClass("minecraft:block.wooden_door.open");
        bang.setSoundKind("TRANSIENT");
        bang.setStrength(STRONG);
        suggest(103);
        publish(103, batch(SOUND, 2, bang, step));
        var second = suggest(104);
        assertEquals(EAST, second.getSector());
        assertTrue(second.isInterruptPause());
        feedback(104, second.getSuggestionId(), true, ACCEPTED, null, null);

        step.setSampleTick(105L);
        step.setYaw(170f);
        step.setRepeats(5);
        publish(105, batch(SOUND, 3, step, bang));
        assertNull(suggest(105));
        assertNull(suggest(125));

        var next = impression(126, 3, "walker", WEST, null);
        next.setSoundClass("footstep");
        publish(126, batch(SOUND, 4, next));
        assertEquals(WEST, suggest(126).getSector());
    }

    @Test
    public void boundedPartialAndTruncatedFramesPreserveLiveEvidenceAndRejectFutureAndStaleData() {
        var overBudget = new ArrayList<IdleGazeEvidenceView>();
        for (int i = 0; i < 8; i++) overBudget.add(impression(10, i, "sheep-" + i, SOUTH, false));
        overBudget.add(impression(10, 9, "extra", SOUTH, true));
        publish(10, batch(PERIPHERAL, 1, overBudget.toArray(IdleGazeEvidenceView[]::new)));
        assertNull(suggest(10));
        publish(30, batch(INTUITION, 5, impression(30, 50, "future", WEST, true)));
        publish(11, batch(INTUITION, 1, impression(12, 51, "future-row", WEST, true)));
        assertNull(suggest(11));

        publish(12, batch(INTUITION, 2, impression(12, 52, "nearby", WEST, true)));
        var expected = suggest(12).getSuggestionId();
        var partial = new IdleGazeSourceView(INTUITION, 3L, PARTIAL, true, List.of());
        var skipped = new IdleGazeSourceView(CENTER, 3L, SKIPPED, false,
                List.of(center(13, 3, "skipped", "minecraft:player", 0, RUNNING)));
        publish(13, partial, skipped);
        assertEquals(expected, suggest(13).getSuggestionId());
        publish(14, batch(INTUITION, 2, impression(14, 54, "old-version", NORTH, true)));
        assertEquals(expected, suggest(14).getSuggestionId());
        assertNull(suggest(24));
    }

    @Test
    public void sessionChangesAndClockRewindDiscardEvidenceAndLateFeedback() {
        publish(80, batch(INTUITION, 1, impression(80, 1, "before", NORTH, true)));
        long old = suggest(80).getSuggestionId();
        assertNull(attention.suggest(new IdleGazeQueryParam(2L, "minecraft:the_nether", 81L)));
        publish(81, batch(INTUITION, 2, impression(81, 2, "stale-generation", NORTH, true)));
        feedback(81, old, true, ACCEPTED, null, null);
        assertNull(attention.suggest(new IdleGazeQueryParam(2L, "minecraft:the_nether", 81L)));

        publish(2, batch(INTUITION, 5, impression(2, 3, "old-binding", NORTH, true)));
        assertNull(attention.suggest(new IdleGazeQueryParam(2L, "minecraft:the_nether", 2L)));
        attention.observe(new IdleGazeSnapshotParam(2L, "minecraft:the_nether", 2L,
                List.of(batch(INTUITION, 1, impression(2, 4, "active", WEST, true)))));
        var newId = attention.suggest(new IdleGazeQueryParam(2L, "minecraft:the_nether", 2L)).getSuggestionId();
        assertNotEquals(Long.valueOf(old), newId);
        attention.reset();
        assertNull(attention.suggest(new IdleGazeQueryParam(3L, OVERWORLD, 3L)));
    }

    @Test
    public void stillThenTwitchProducesAnOnsetGlance() {
        publish(60, batch(CENTER, 1, center(60, 1, "twitch", "minecraft:sheep", 0, Vec3d.ZERO)));
        suggest(60);
        publish(61, batch(CENTER, 2, center(61, 2, "twitch", "minecraft:sheep", 0, Vec3d.of(0.05, 0, 0))));
        var glance = suggest(62);
        assertNotNull(glance);
        assertTrue(glance.isInterruptPause());
    }

    @Test
    public void loopAndStepSoundsDoNotProduceSoundOnsetGlances() {
        var rain = impression(200, 1, "rain", EAST, null);
        rain.setSoundClass("minecraft:weather.rain");
        rain.setSoundKind("LOOP");
        publish(200, batch(SOUND, 1, rain));
        assertNull(suggest(200));

        var step = impression(201, 2, "walker", WEST, null);
        step.setSoundClass("footstep");
        step.setSoundKind("STEP");
        publish(201, batch(SOUND, 2, step));
        var footsteps = suggest(202);
        assertNotNull(footsteps);
        assertFalse(footsteps.isInterruptPause());
    }

    @Test
    public void deterministicReplayAndCorroborationRequireIndependentEvidenceForAnExactPoint() {
        var sound = impression(100, 1, "object", SOUTH, null);
        sound.setSoundClass("minecraft:block.note_block.pling");
        var other = center(100, 2, "different", "minecraft:sheep", 0, Vec3d.ZERO);
        var snapshot = new IdleGazeSnapshotParam(1L, OVERWORLD, 100L,
                List.of(batch(SOUND, 1, sound), batch(CENTER, 1, other)));
        var query = new IdleGazeQueryParam(1L, OVERWORLD, 100L);
        attention.observe(snapshot);
        var again = new IdleGazeAttention();
        again.observe(snapshot);
        var coarse = attention.suggest(query);
        assertEquals(coarse, again.suggest(query));
        assertEquals(WORLD_SECTOR, coarse.getTarget());
        assertEquals(NEAR_REST_HEADING, coarse.getReturnStyle());
        assertNull(coarse.getHitPos());

        var same = center(101, 3, "object", "minecraft:sheep", 0, Vec3d.ZERO);
        publish(101, batch(CENTER, 2, same));
        var precise = suggest(101);
        assertEquals(coarse.getSuggestionId(), precise.getSuggestionId());
        assertEquals(POINT, precise.getTarget());
        assertEquals(same.getHitPos(), precise.getHitPos());
    }

    @Test
    public void onsetGazeEmitsOneWakeSignalPerSuggestionIdAndNewOnsetsEmitAgain() {
        var signals = new ArrayList<WakeSignal>();
        var gaze = new IdleGazeAttention(signals::add);
        gaze.observe(new IdleGazeSnapshotParam(1L, OVERWORLD, 60L,
                List.of(batch(CENTER, 1, center(60, 1, "twitch", "minecraft:sheep", 0, Vec3d.ZERO)))));
        assertNull(gaze.suggest(new IdleGazeQueryParam(1L, OVERWORLD, 60L)));
        assertTrue(signals.isEmpty());

        gaze.observe(new IdleGazeSnapshotParam(1L, OVERWORLD, 61L, List.of(batch(CENTER, 2,
                center(61, 2, "twitch", "minecraft:sheep", 0, Vec3d.of(0.05, 0, 0))))));
        var glance = gaze.suggest(new IdleGazeQueryParam(1L, OVERWORLD, 62L));
        assertNotNull(glance);
        assertEquals(1, signals.size());
        var first = signals.get(0);
        assertEquals(GazeWakeController.SOURCE_ID, first.getSourceId());
        assertEquals(62L, first.getServerTick());
        assertEquals(0L, first.getBindingGeneration());
        assertEquals(OVERWORLD, first.getDimensionKey());
        assertEquals("twitch", first.getSubject());
        assertNull(first.getTaskId());
        assertNotNull(first.getEventId());
        assertFalse(first.getEventId().isBlank());
        assertEquals("visual_onset", first.getReason());
        assertEquals(glance.getExpiresTick().longValue(), first.getExpiresTick());
        assertTrue(first.getExpiresTick() > 62L);
        assertEquals(WakePriority.NORMAL, first.getPriority());
        assertNotNull(first.getEvidence());
        assertFalse(first.getEvidence().isBlank());
        assertTrue(first.getEvidence().contains("CENTER"));

        assertEquals(glance.getSuggestionId(),
                gaze.suggest(new IdleGazeQueryParam(1L, OVERWORLD, 62L)).getSuggestionId());
        assertEquals(glance.getSuggestionId(),
                gaze.suggest(new IdleGazeQueryParam(1L, OVERWORLD, 63L)).getSuggestionId());
        assertEquals(1, signals.size());

        assertNull(gaze.suggest(new IdleGazeQueryParam(1L, OVERWORLD, 103L)));
        var bang = impression(103, 2, "door", EAST, null);
        bang.setSoundClass("minecraft:block.wooden_door.open");
        bang.setSoundKind("TRANSIENT");
        bang.setStrength(STRONG);
        gaze.observe(new IdleGazeSnapshotParam(1L, OVERWORLD, 103L, List.of(batch(SOUND, 2, bang))));
        var second = gaze.suggest(new IdleGazeQueryParam(1L, OVERWORLD, 104L));
        assertNotNull(second);
        assertNotEquals(glance.getSuggestionId(), second.getSuggestionId());
        assertEquals(2, signals.size());
        var wake = signals.get(1);
        assertEquals(GazeWakeController.SOURCE_ID, wake.getSourceId());
        assertEquals(104L, wake.getServerTick());
        assertEquals("door", wake.getSubject());
        assertEquals("sound_onset", wake.getReason());
        assertEquals(0L, wake.getBindingGeneration());
        assertTrue(wake.getExpiresTick() > 104L);
        assertNotEquals(first.getEventId(), wake.getEventId());
    }

    @Test
    public void repeatedTransientSoundsFromSameEntityAreHabituatedBeyondTheOldWindow() {
        var signals = new ArrayList<WakeSignal>();
        var gaze = new IdleGazeAttention(signals::add);
        publishAt(gaze, 100, batch(SOUND, 1, transientSound(100, 1, "llama", NORTH)));
        assertNotNull(suggest(gaze, 101));
        assertEquals(1, signals.size());
        assertEquals("sound_onset", signals.get(0).getReason());
        assertEquals("llama", signals.get(0).getSubject());

        publishAt(gaze, 1000, batch(SOUND, 2, transientSound(1000, 2, "llama", NORTH)));
        assertNull(suggest(gaze, 1001));
        publishAt(gaze, 1900, batch(SOUND, 3, transientSound(1900, 3, "llama", NORTH)));
        assertNull(suggest(gaze, 1901));
        assertEquals(1, signals.size());

        publishAt(gaze, 2200, batch(SOUND, 4, transientSound(2200, 4, "other", NORTH)));
        assertNotNull(suggest(gaze, 2201));
        assertEquals(2, signals.size());

        publishAt(gaze, 4400, batch(SOUND, 5, transientSound(4400, 5, "llama", NORTH)));
        assertNotNull(suggest(gaze, 4401));
        assertEquals(3, signals.size());
    }

    @Test
    public void smallVisualRepeatsOfAHabituatedEntityDoNotRewakeButANewEntityDoes() {
        var signals = new ArrayList<WakeSignal>();
        var gaze = new IdleGazeAttention(signals::add);
        publishAt(gaze, 60, batch(CENTER, 1, center(60, 1, "llama", "minecraft:sheep", 0, Vec3d.ZERO)));
        assertNull(suggest(gaze, 60));
        publishAt(gaze, 61, batch(CENTER, 2, center(61, 2, "llama", "minecraft:sheep", 0, Vec3d.of(0.05, 0, 0))));
        var first = suggest(gaze, 62);
        assertNotNull(first);
        assertTrue(first.isInterruptPause());
        assertEquals(1, signals.size());
        assertEquals("visual_onset", signals.get(0).getReason());
        feedback(gaze, 62, first.getSuggestionId(), true, ACCEPTED, null, null);

        publishAt(gaze, 70, batch(CENTER, 3, center(70, 3, "llama", "minecraft:sheep", 0, Vec3d.ZERO)));
        publishAt(gaze, 90, batch(CENTER, 4, center(90, 4, "llama", "minecraft:sheep", 0, Vec3d.of(0.05, 0, 0))));
        assertNull(suggest(gaze, 91));
        assertEquals(1, signals.size());

        publishAt(gaze, 100, batch(CENTER, 5, center(100, 5, "llama-2", "minecraft:sheep", 0, Vec3d.ZERO)));
        assertNull(suggest(gaze, 100));
        publishAt(gaze, 101, batch(CENTER, 6, center(101, 6, "llama-2", "minecraft:sheep", 0, Vec3d.of(0.05, 0, 0))));
        assertNotNull(suggest(gaze, 102));
        assertEquals(2, signals.size());
    }

    @Test
    public void meaningfulVisualChangeRestoresWeightForTheSameHabituatedIdentity() {
        var signals = new ArrayList<WakeSignal>();
        var gaze = new IdleGazeAttention(signals::add);
        publishAt(gaze, 60, batch(CENTER, 1, center(60, 1, "llama", "minecraft:sheep", 0, Vec3d.ZERO)));
        assertNull(suggest(gaze, 60));
        publishAt(gaze, 61, batch(CENTER, 2, center(61, 2, "llama", "minecraft:sheep", 0, Vec3d.of(0.05, 0, 0))));
        var first = suggest(gaze, 62);
        assertNotNull(first);
        feedback(gaze, 62, first.getSuggestionId(), true, ACCEPTED, null, null);

        publishAt(gaze, 75, batch(CENTER, 3, center(75, 3, "llama", "minecraft:sheep", 0, Vec3d.ZERO)));
        var far = center(76, 4, "llama", "minecraft:sheep", 0, Vec3d.of(0.05, 0, 0));
        far.setHitPos(Vec3d.of(10, 0, 3));
        publishAt(gaze, 76, batch(CENTER, 4, far));
        assertNotNull(suggest(gaze, 77));
        assertEquals(2, signals.size());
        assertEquals("llama", signals.get(1).getSubject());
    }

    @Test
    public void approachAndPlayerOnsetsStayExemptFromHabituation() {
        var signals = new ArrayList<WakeSignal>();
        var gaze = new IdleGazeAttention(signals::add);
        publishAt(gaze, 60, batch(CENTER, 1, center(60, 1, "llama", "minecraft:sheep", 0, Vec3d.ZERO)));
        publishAt(gaze, 61, batch(CENTER, 2, center(61, 2, "llama", "minecraft:sheep", 0, Vec3d.of(0.05, 0, 0))));
        var first = suggest(gaze, 62);
        assertNotNull(first);
        feedback(gaze, 62, first.getSuggestionId(), true, ACCEPTED, null, null);
        publishAt(gaze, 70, batch(CENTER, 3, center(70, 3, "llama", "minecraft:sheep", 0, Vec3d.ZERO)));
        publishAt(gaze, 90, batch(CENTER, 4, center(90, 4, "llama", "minecraft:sheep", 0, Vec3d.of(0.05, 0, 0))));
        assertNull(suggest(gaze, 91));
        assertEquals(1, signals.size());

        publishAt(gaze, 300, batch(CENTER, 5, center(300, 5, "llama", "minecraft:sheep", 0, Vec3d.ZERO)));
        var approach = center(301, 6, "llama", "minecraft:sheep", 0, Vec3d.of(0.05, 0, 0));
        approach.setApproaching(true);
        approach.setRange(CLOSE);
        publishAt(gaze, 301, batch(CENTER, 6, approach));
        assertNotNull(suggest(gaze, 302));
        assertEquals(2, signals.size());

        publishAt(gaze, 400, batch(CENTER, 7, center(400, 7, "player", "minecraft:player", 0, Vec3d.ZERO)));
        publishAt(gaze, 401, batch(CENTER, 8, center(401, 8, "player", "minecraft:player", 0, Vec3d.of(0.05, 0, 0))));
        assertNotNull(suggest(gaze, 402));
        assertEquals(3, signals.size());
        publishAt(gaze, 410, batch(CENTER, 9, center(410, 9, "player", "minecraft:player", 0, Vec3d.ZERO)));
        publishAt(gaze, 420, batch(CENTER, 10, center(420, 10, "player", "minecraft:player", 0, Vec3d.of(0.05, 0, 0))));
        assertNotNull(suggest(gaze, 421));
        assertEquals(4, signals.size());

        var hostileStill = center(500, 11, "zombie", "minecraft:zombie", 0, Vec3d.ZERO);
        hostileStill.setHostile(true);
        publishAt(gaze, 500, batch(CENTER, 11, hostileStill));
        var hostileMove = center(501, 12, "zombie", "minecraft:zombie", 0, Vec3d.of(0.05, 0, 0));
        hostileMove.setHostile(true);
        publishAt(gaze, 501, batch(CENTER, 12, hostileMove));
        assertNotNull(suggest(gaze, 502));
        assertEquals(5, signals.size());
        var hostileAgain = center(510, 13, "zombie", "minecraft:zombie", 0, Vec3d.ZERO);
        hostileAgain.setHostile(true);
        publishAt(gaze, 510, batch(CENTER, 13, hostileAgain));
        var hostileMoveAgain = center(520, 14, "zombie", "minecraft:zombie", 0, Vec3d.of(0.05, 0, 0));
        hostileMoveAgain.setHostile(true);
        publishAt(gaze, 520, batch(CENTER, 14, hostileMoveAgain));
        assertNotNull(suggest(gaze, 521));
        assertEquals(6, signals.size());
    }

    @Test
    public void resetClearsOnsetHabituationAndAllowsWakingAgain() {
        var signals = new ArrayList<WakeSignal>();
        var gaze = new IdleGazeAttention(signals::add);
        publishAt(gaze, 100, batch(SOUND, 1, transientSound(100, 1, "llama", NORTH)));
        assertNotNull(suggest(gaze, 101));
        assertEquals(1, signals.size());
        publishAt(gaze, 1000, batch(SOUND, 2, transientSound(1000, 2, "llama", NORTH)));
        assertNull(suggest(gaze, 1001));
        assertEquals(1, signals.size());

        gaze.reset();
        gaze.suggest(new IdleGazeQueryParam(1L, OVERWORLD, 2000L));
        gaze.observe(new IdleGazeSnapshotParam(1L, OVERWORLD, 2000L,
                List.of(batch(SOUND, 4, transientSound(2000, 4, "llama", NORTH)))));
        assertNotNull(gaze.suggest(new IdleGazeQueryParam(1L, OVERWORLD, 2001L)));
        assertEquals(2, signals.size());
        assertEquals("sound_onset", signals.get(1).getReason());
    }

    private static IdleGazeEvidenceView transientSound(long tick, long id, String key, IdleGazeSector sector) {
        var row = impression(tick, id, key, sector, null);
        row.setSoundClass("minecraft:entity.llama.ambient");
        row.setSoundKind("TRANSIENT");
        return row;
    }

    private static IdleGazeEvidenceView[] sheep(long tick) {
        var herd = new IdleGazeEvidenceView[8];
        for (int i = 0; i < herd.length; i++) {
            herd[i] = impression(tick, tick * 10 + i, "sheep-" + i, SOUTHEAST, false);
            herd[i].setType("minecraft:sheep");
        }
        return herd;
    }

    private static IdleGazeEvidenceView center(long tick, long id, String key, String type, float yaw, Vec3d speed) {
        var row = impression(tick, id, key, SOUTH, null);
        row.setYaw(yaw);
        row.setRange(NEAR);
        row.setType(type);
        row.setHitPos(Vec3d.of(0, 0, yaw >= 90 ? -3 : 3));
        row.setVelocity(speed);
        return row;
    }

    private static IdleGazeEvidenceView impression(long tick, long id, String key, IdleGazeSector sector,
            Boolean approaching) {
        return new IdleGazeEvidenceView(id, tick, Vec3d.ZERO, 0f, 0f, key, sector, CLOSE, MODERATE, approaching,
                null, null, null, null, null, null, 1);
    }

    private static IdleGazeSourceView batch(IdleGazeSource source, long version, IdleGazeEvidenceView... rows) {
        return new IdleGazeSourceView(source, version, COMPLETE, false, List.of(rows));
    }

    private void publish(long tick, IdleGazeSourceView... batches) {
        attention.observe(new IdleGazeSnapshotParam(1L, OVERWORLD, tick, List.of(batches)));
    }

    private static void publishAt(IdleGazeAttention target, long tick, IdleGazeSourceView... batches) {
        target.suggest(new IdleGazeQueryParam(1L, OVERWORLD, tick));
        target.observe(new IdleGazeSnapshotParam(1L, OVERWORLD, tick, List.of(batches)));
    }

    private IdleGazeSuggestionResult suggest(long tick) {
        return suggest(attention, tick);
    }

    private static IdleGazeSuggestionResult suggest(IdleGazeAttention target, long tick) {
        return target.suggest(new IdleGazeQueryParam(1L, OVERWORLD, tick));
    }

    private void feedback(long tick, long id, boolean suggested, IdleGazeStage stage, Float expectedYaw, Float actualYaw) {
        feedback(attention, tick, id, suggested, stage, expectedYaw, actualYaw);
    }

    private static void feedback(IdleGazeAttention target, long tick, long id, boolean suggested, IdleGazeStage stage,
            Float expectedYaw, Float actualYaw) {
        target.feedback(new IdleGazeFeedbackParam(1L, OVERWORLD, tick, id, suggested, stage, 0f, 0f,
                expectedYaw, expectedYaw == null ? null : 0f, actualYaw, actualYaw == null ? null : 0f));
    }
}
