package mcbot.aniruf.motion.session;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.aniruf.motion.actuate.MotionActuation;
import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.aniruf.motion.actuate.domain.MotionWorldWalkParam;
import mcbot.aniruf.motion.look.GazeProfile;
import mcbot.aniruf.motion.look.MotionMovementBearings;
import mcbot.aniruf.motion.scheduler.ActionLane;
import mcbot.aniruf.motion.scheduler.AnirufActionScheduler;
import mcbot.aniruf.motion.scheduler.AnirufSchedulerTickDriver;
import mcbot.aniruf.motion.scheduler.domain.ActionOffer;
import mcbot.aniruf.motion.session.domain.IdleGazeFeedbackResult;
import mcbot.aniruf.motion.session.domain.IdleGazeSuggestionParam;
import mcbot.aniruf.motion.session.domain.IdleGazeTickParam;
import mcbot.aniruf.motion.session.enums.IdleGazeFeedbackStage;
import mcbot.aniruf.motion.session.enums.IdleGazeReturnStyle;
import mcbot.aniruf.motion.session.enums.IdleGazeSector;
import mcbot.aniruf.motion.session.enums.IdleGazeTarget;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.activity.AnirufActivityReader;
import mcbot.platform.api.aniruf.activity.constant.AnirufActivityPhase;
import mcbot.platform.api.aniruf.activity.domain.AnirufActivityStateResult;
import mcbot.platform.api.aniruf.activity.domain.AnirufDigActivityParam;
import mcbot.platform.api.aniruf.activity.domain.AnirufMeleePressActivityParam;
import mcbot.platform.api.aniruf.activity.domain.AnirufUseActivityParam;
import mcbot.platform.api.aniruf.control.AnirufControlOffers;
import mcbot.platform.api.aniruf.control.AnirufControlResolver;
import mcbot.platform.api.aniruf.control.AnirufControlState;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import mcbot.platform.api.aniruf.attack.AnirufAttackAccess;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityResult;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockResult;
import mcbot.platform.api.aniruf.frame.AnirufAccessPorts;
import mcbot.platform.api.aniruf.interact.AnirufInteractAccess;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseResult;
import mcbot.platform.api.aniruf.motion.AnirufMotionAccess;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufJumpParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufJumpResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookResult;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntityView;
import org.junit.Test;

public class MotionSessionPulseEnrichmentTest {

    private static final String DIM = "minecraft:overworld";
    private static final AnirufRef SELF =
            new AnirufRef(new EntityRef(UUID.randomUUID(), DIM));

    private static final float SOFT_YAW_CAP = GazeProfile.SOFT.yawLimit();
    private static final float SOFT_PITCH_CAP = GazeProfile.SOFT.pitchLimit();
    private static final float SOCIAL_YAW_CAP = GazeProfile.SOCIAL.yawLimit();

    @Test
    public void idleLevelsEitherExtremeAfterFortyQuietTicksThenStopsWriting() {
        for (float pitch : new float[] {-80f, 80f}) {
            var idle = new IdleSession(pitch);
            idle.quiet(40);
            for (int i = 0; i < 35 && idle.pitch != 0; i++) {
                float before = Math.abs(idle.pitch);
                assertNotNull(idle.tick());
                assertTrue(Math.abs(idle.pitch) < before);
                assertTrue(before - Math.abs(idle.pitch) <= SOFT_PITCH_CAP + 0.001f);
                assertEquals(179f, idle.yaw, 0f);
            }
            assertEquals(0f, idle.pitch, 0f);
            idle.quiet(59);
            assertEquals(0, idle.samples);
        }
    }

    @Test
    public void idleVariesDwellAndPauseWithoutDriftingAcrossTheYawSeam() {
        var idle = new IdleSession(0f);
        idle.quiet(41);
        var pauses = new HashSet<Long>();
        var dwells = new HashSet<Long>();
        long lastTurn = idle.time;
        for (int i = 0; i < 3600; i++) {
            float yaw = idle.yaw, pitch = idle.pitch;
            var look = idle.tick();
            if (look == null) continue;
            long gap = idle.time - lastTurn;
            if (gap > 1) {
                if (Math.abs(yaw - 179) < 5) {
                    assertTrue(gap >= 60 && gap <= 120);
                    pauses.add(gap);
                } else {
                    assertTrue(gap >= 68 && gap <= 138);
                    dwells.add(gap);
                }
            }
            assertTrue(Math.abs(idle.yaw - yaw) <= SOFT_YAW_CAP + 0.001f);
            assertTrue(Math.abs(idle.pitch - pitch) <= SOFT_PITCH_CAP + 0.001f);
            assertTrue(Math.abs(idle.pitch) <= 12f);
            lastTurn = idle.time;
        }
        assertTrue(pauses.size() + dwells.size() > 8 && dwells.size() > 3);
        assertTrue(idle.samples > 0 && idle.samples < 15);
    }

    @Test
    public void playerGlanceUsesOneSnapshotAndTheShortArcAcrossTheYawSeam() {
        var idle = new IdleSession(0f);
        idle.player = VecCoords.of(2, 64, -4);
        while (idle.samples == 0 && idle.time < 5000) idle.tick();
        assertTrue(idle.samples >= 1);
        idle.player = VecCoords.of(-2, 64, -4);
        for (int i = 0; i < 10 && idle.tick() != null; i++) {}
        float glanceYaw = idle.yaw;
        int quietTicks = 0;
        for (int i = 0; i < 50 && quietTicks < 20; i++) {
            if (idle.tick() == null) {
                quietTicks++;
            }
        }
        assertEquals(0f, Math.IEEEremainder(idle.yaw - glanceYaw, 360), 0.01f);
    }

    @Test
    public void busyFramesInterruptAnIdleTurnAndRestartTheDelay() {
        List<Consumer<AnirufTickSinkCollector>> busy = List.of(
                MotionActuation::applyJump,
                s -> MotionActuation.applyBodyTurn(s, new AnirufBodyTurnParam()),
                s -> s.control().offer(AnirufControlOffers.of("walk", 1, new AnirufLocomotionParam())),
                s -> s.control().revoke("walk"),
                s -> s.activity().dig(new AnirufDigActivityParam()),
                s -> s.activity().use(new AnirufUseActivityParam()),
                s -> s.activity().meleePress(new AnirufMeleePressActivityParam()),
                s -> s.activity().cancel(1), s -> s.activity().release(2));
        for (var action : busy) {
            var idle = new IdleSession(80f);
            idle.quiet(40);
            assertNotNull(idle.tick());
            var sink = AnirufTickSinkCollector.create();
            action.accept(sink);
            assertNull(idle.tick(sink));
            idle.quiet(40);
            assertNotNull(idle.tick());
        }
    }

    @Test
    public void explicitLookWinsAndBecomesTheNewRestBearing() {
        var idle = new IdleSession(80f);
        idle.quiet(40);
        assertNotNull(idle.tick());
        var sink = AnirufTickSinkCollector.create();
        var look = new MotionLookIntent();
        look.setYaw(-62f);
        look.setPitch(-85f);
        MotionActuation.applyLook(sink, look);
        assertNotNull(idle.tick(sink));
        assertEquals(-62f, idle.yaw, 0f);
        assertEquals(-85f, idle.pitch, 0f);
        idle.quiet(40);
        assertNotNull(idle.tick());
        assertTrue(Math.abs(Math.IEEEremainder(idle.yaw + 62, 360)) <= 36f);
    }

    @Test
    public void interruptionsRearmIdleEvenWithTheSameUuidAndAnEmptyCollector() {
        var idle = new IdleSession(80f);
        List<Consumer<IdleSession>> breaks = List.of(
                s -> s.ref = new AnirufRef(SELF.entity()),
                s -> s.time += 5,
                s -> s.time -= 10,
                s -> s.eyes = VecCoords.of(3, 64, 1),
                s -> s.yaw = -90f,
                s -> s.pitch = -80f,
                s -> s.enrichment.reset());
        idle.quiet(40);
        for (var interrupt : breaks) {
            assertNotNull(idle.tick());
            interrupt.accept(idle);
            idle.quiet(40);
        }
        assertNotNull(idle.tick());
        for (int i = 0; i < 100; i++) {
            var sink = AnirufTickSinkCollector.create();
            idle.enrichment.enrich(idle.ref, ++idle.time, sink, AnirufControlState.NEUTRAL, idle.view(),
                    id -> Optional.empty());
            assertTrue(sink.isEmpty());
        }
        idle.quiet(40);
        assertNotNull(idle.tick());
    }

    @Test
    public void strongSuggestionCanEndThePauseOnlyAfterFortyQuietServerTicks() {
        var strong = new IdleSession(0f);
        var ordinary = new IdleSession(0f);
        strong.suggestion = sectorSuggestion(1L, IdleGazeSector.WEST, true);
        ordinary.suggestion = sectorSuggestion(2L, IdleGazeSector.WEST, false);

        for (int i = 0; i < 40; i++) {
            assertNull(strong.attentionTick());
            assertTrue(strong.feedback.isEmpty());
            assertNull(ordinary.attentionTick());
            assertTrue(ordinary.feedback.isEmpty());
        }
        assertNotNull(strong.attentionTick());
        assertEquals(List.of(IdleGazeFeedbackStage.ACCEPTED, IdleGazeFeedbackStage.TURN_COMMITTED),
                strong.feedback.stream().map(IdleGazeFeedbackResult::getStage).toList());
        var turn = strong.feedback.get(1);
        assertEquals(41L, turn.getServerTick().longValue());
        assertEquals(1L, turn.getGazeId().longValue());
        assertEquals(DIM, turn.getDimension());
        assertEquals(179f, turn.getFromYaw(), 0f);
        assertEquals(strong.yaw, turn.getExpectedYaw(), 0f);
        assertNull(turn.getObservedYaw());
        assertEquals(0, strong.samples);

        assertNull(ordinary.attentionTick());
        assertTrue(ordinary.feedback.isEmpty());
        var accepted = ordinary.until(IdleGazeFeedbackStage.ACCEPTED);
        assertTrue(accepted.getServerTick() >= 101 && accepted.getServerTick() <= 161);
        assertEquals(2L, accepted.getGazeId().longValue());
        assertEquals(0, ordinary.samples);
    }

    @Test
    public void backSectorTurnsAtSoftSpeedHoldsMinimumAndReturnsToRest() {
        var idle = new IdleSession(2f);
        idle.yaw = 0f;
        idle.suggestion = sectorSuggestion(17L, IdleGazeSector.NORTH, true);
        idle.suggestion.setDwellTicks(0);
        var accepted = idle.until(IdleGazeFeedbackStage.ACCEPTED);
        idle.suggestion = sectorSuggestion(18L, IdleGazeSector.WEST, true);
        idle.suggestion.setExpiresTick(idle.time + 5);
        var arrived = idle.until(IdleGazeFeedbackStage.ARRIVED);
        assertTrue(arrived.getServerTick() - accepted.getServerTick() >= 180f / SOFT_YAW_CAP);
        assertEquals(180f, Math.abs(arrived.getObservedYaw()), 0.001f);
        assertEquals(0f, arrived.getObservedPitch(), 0f);
        assertEquals(17L, arrived.getGazeId().longValue());

        var completed = idle.until(IdleGazeFeedbackStage.COMPLETED);
        assertEquals(17L, completed.getGazeId().longValue());
        assertEquals(180f, Math.abs(completed.getObservedYaw()), 0.001f);
        assertEquals(0f, completed.getObservedPitch(), 0f);
        assertEquals(0, idle.samples);
        idle.suggestion = sectorSuggestion(17L, IdleGazeSector.NORTH, true);
        for (int i = 0; i < 10; i++) {
            assertNull(idle.attentionTick());
            assertTrue(idle.feedback.isEmpty());
        }
    }

    @Test
    public void gazeAlreadyFacingItsTargetReportsArrivalWithoutACommittedTurn() {
        var idle = new IdleSession(0f);
        idle.yaw = 90f;
        idle.suggestion = sectorSuggestion(17L, IdleGazeSector.WEST, true);
        idle.suggestion.setDwellTicks(4);
        var arrived = idle.until(IdleGazeFeedbackStage.ARRIVED);
        assertEquals(List.of(IdleGazeFeedbackStage.ACCEPTED, IdleGazeFeedbackStage.ARRIVED),
                idle.feedback.stream().map(IdleGazeFeedbackResult::getStage).toList());
        assertEquals(90f, arrived.getObservedYaw(), 0f);
        var completed = idle.until(IdleGazeFeedbackStage.COMPLETED);
        assertEquals(List.of(IdleGazeFeedbackStage.COMPLETED),
                idle.feedback.stream().map(IdleGazeFeedbackResult::getStage).toList());
        assertEquals(4L, completed.getServerTick() - arrived.getServerTick());
        assertEquals(90f, completed.getObservedYaw(), 0f);
    }

    @Test
    public void pointIsLockedAtAcceptanceAndDwellIsCappedAfterExpiry() {
        var idle = new IdleSession(0f);
        idle.yaw = 0f;
        idle.eyes = VecCoords.of(3, 64, 2);
        idle.suggestion = sectorSuggestion(17L, IdleGazeSector.WEST, true);
        idle.suggestion.setTarget(IdleGazeTarget.POINT);
        idle.suggestion.setHitPos(new VecCoords(7, 66, 2));
        idle.suggestion.setDwellTicks(1000);
        idle.suggestion.setExpiresTick(42L);
        idle.suggestion.setReturnStyle(IdleGazeReturnStyle.NEAR_REST_HEADING);
        idle.until(IdleGazeFeedbackStage.ACCEPTED);
        idle.suggestion.setHitPos(VecCoords.of(0, 64, 2));

        var arrived = idle.until(IdleGazeFeedbackStage.ARRIVED);
        assertTrue(arrived.getServerTick() >= 42);
        assertEquals(-90f, arrived.getObservedYaw(), 0.001f);
        assertEquals((float) -Math.toDegrees(Math.atan2(2, 4)), arrived.getObservedPitch(), 0.001f);
        var completed = idle.until(IdleGazeFeedbackStage.COMPLETED);
        assertEquals(30L, completed.getServerTick() - (arrived.getServerTick() - 1));
        assertEquals(-90f, completed.getObservedYaw(), 0.001f);
        assertEquals((float) -Math.toDegrees(Math.atan2(2, 4)), completed.getObservedPitch(), 0.001f);
        assertEquals(0, idle.samples);
    }

    @Test
    public void suggestedTurnDwellAndReturnYieldWithoutWritingAnotherIdlePulse() {
        for (var stage : List.of(IdleGazeFeedbackStage.ACCEPTED, IdleGazeFeedbackStage.ARRIVED)) {
            var idle = new IdleSession(0f);
            idle.suggestion = sectorSuggestion(17L, IdleGazeSector.SOUTH, true);
            idle.until(stage);
            var sink = AnirufTickSinkCollector.create();
            MotionActuation.applyLook(sink, look(-62f, 0f));
            idle.attentionTick(sink, true);
            assertEquals(-62f, idle.yaw, 0f);
            assertEquals(List.of(IdleGazeFeedbackStage.YIELDED),
                    idle.feedback.stream().map(IdleGazeFeedbackResult::getStage).toList());
            assertEquals(17L, idle.feedback.get(0).getGazeId().longValue());

            idle.suggestion = sectorSuggestion(18L, IdleGazeSector.SOUTH, true);
            for (int i = 0; i < 40; i++) assertNull(idle.attentionTick());
            assertNotNull(idle.attentionTick());
            assertEquals(18L, idle.feedback.get(0).getGazeId().longValue());
        }
    }

    @Test
    public void standingEligibilityAndUnconfirmedLookYield() {
        var idle = new IdleSession(0f);
        idle.suggestion = sectorSuggestion(17L, IdleGazeSector.SOUTH, true);
        idle.until(IdleGazeFeedbackStage.ACCEPTED);
        assertNull(idle.attentionTick(AnirufTickSinkCollector.create(), false));
        assertEquals(IdleGazeFeedbackStage.YIELDED, idle.feedback.get(0).getStage());

        var changedPose = new IdleSession(0f);
        changedPose.suggestion = sectorSuggestion(18L, IdleGazeSector.SOUTH, true);
        changedPose.until(IdleGazeFeedbackStage.ACCEPTED);
        changedPose.yaw = 100f; // Native pose disagrees with the previously submitted turn.
        assertNull(changedPose.attentionTick());
        assertEquals(IdleGazeFeedbackStage.YIELDED, changedPose.feedback.get(0).getStage());
        assertNull(changedPose.feedback.get(0).getObservedYaw());
    }

    @Test
    public void invalidOrOutOfGenerationSuggestionsCannotInterruptAndClockRollbackClearsTheTurn() {
        var idle = new IdleSession(0f);
        for (int i = 0; i < 40; i++) assertNull(idle.attentionTick());
        var wrongGeneration = sectorSuggestion(17L, IdleGazeSector.SOUTH, true);
        wrongGeneration.setGeneration(0L);
        var expired = sectorSuggestion(18L, IdleGazeSector.SOUTH, true);
        expired.setExpiresTick(42L);
        var future = sectorSuggestion(19L, IdleGazeSector.SOUTH, true);
        future.setAvailableTick(44L);
        var here = sectorSuggestion(20L, IdleGazeSector.HERE, true);
        for (var candidate : List.of(wrongGeneration, expired, future, here)) {
            idle.suggestion = candidate;
            assertNull(idle.attentionTick());
            assertTrue(idle.feedback.isEmpty());
        }

        idle.suggestion = sectorSuggestion(21L, IdleGazeSector.UP, true);
        idle.until(IdleGazeFeedbackStage.ACCEPTED);
        idle.time = 5;
        assertNull(idle.attentionTick());
        assertTrue(idle.feedback.isEmpty());
        idle.suggestion = sectorSuggestion(23L, IdleGazeSector.UP, true);
        idle.until(IdleGazeFeedbackStage.ACCEPTED);
        idle.ref = new AnirufRef(SELF.entity());
        idle.generation = 2L;
        idle.pitch = 0f;
        assertNull(idle.attentionTick());
        assertTrue(idle.feedback.isEmpty());
        for (int i = 0; i < 41; i++) assertNull(idle.attentionTick());
        idle.suggestion = sectorSuggestion(22L, IdleGazeSector.DOWN, true);
        idle.suggestion.setGeneration(2L);
        var arrived = idle.until(IdleGazeFeedbackStage.ARRIVED);
        assertEquals(179f, arrived.getObservedYaw(), 0f);
        assertTrue(arrived.getObservedPitch() > 0);
        assertEquals(2L, arrived.getGeneration().longValue());
    }

    @Test
    public void serverClockWithoutSuggestionsPreservesSeededFallbackAndReportsItsOwnGaze() {
        var legacy = new IdleSession(0f);
        var withFeedback = new IdleSession(0f);
        legacy.player = withFeedback.player = VecCoords.of(2, 64, -4);
        var fallbackIds = new HashSet<Long>();
        for (int i = 0; i < 1500; i++) {
            legacy.tick();
            withFeedback.attentionTick();
            assertEquals(legacy.yaw, withFeedback.yaw, 0f);
            assertEquals(legacy.pitch, withFeedback.pitch, 0f);
            assertEquals(legacy.samples, withFeedback.samples);
            for (var result : withFeedback.feedback) {
                assertTrue(!result.isSuggested());
                if (result.getStage() == IdleGazeFeedbackStage.ACCEPTED) {
                    assertTrue(fallbackIds.add(result.getGazeId()));
                }
            }
        }
        assertTrue(fallbackIds.size() > 5);
        assertTrue(legacy.samples > 0);
    }

    private static IdleGazeSuggestionParam sectorSuggestion(long id, IdleGazeSector sector, boolean strong) {
        var suggestion = new IdleGazeSuggestionParam();
        suggestion.setGeneration(1L);
        suggestion.setSuggestionId(id);
        suggestion.setAvailableTick(1L);
        suggestion.setExpiresTick(1000L);
        suggestion.setTarget(IdleGazeTarget.WORLD_SECTOR);
        suggestion.setSector(sector);
        suggestion.setInterruptPause(strong);
        suggestion.setDwellTicks(10);
        suggestion.setReturnStyle(IdleGazeReturnStyle.REST_HEADING);
        return suggestion;
    }

    private static final class IdleSession {
        final MotionSessionPulseEnrichment enrichment = new MotionSessionPulseEnrichment(new Random(42));
        AnirufRef ref = SELF;
        VecCoords eyes = VecCoords.of(0, 64, 0);
        VecCoords player;
        long time;
        long generation = 1;
        float yaw = 179, pitch;
        int samples;
        IdleGazeSuggestionParam suggestion;
        List<IdleGazeFeedbackResult> feedback = List.of();

        IdleSession(float pitch) { this.pitch = pitch; }

        EntityView view() {
            return new EntityView(yaw, pitch, eyes, Optional.empty(), Optional.empty());
        }

        void quiet(int ticks) {
            for (int i = 0; i < ticks; i++) assertNull(tick());
        }

        AnirufLookParam tick() {
            return tick(AnirufTickSinkCollector.create());
        }

        AnirufLookParam tick(AnirufTickSinkCollector sink) {
            enrichment.enrich(ref, ++time, sink, AnirufControlState.NEUTRAL, view(),
                    id -> Optional.empty(), this::samplePlayer);
            return commit(sink);
        }

        AnirufLookParam attentionTick() {
            float previousYaw = yaw, previousPitch = pitch;
            var pulse = attentionTick(AnirufTickSinkCollector.create(), true);
            assertTrue(Math.abs(Math.IEEEremainder(yaw - previousYaw, 360)) <= SOFT_YAW_CAP + 0.001f);
            assertTrue(Math.abs(pitch - previousPitch) <= SOFT_PITCH_CAP + 0.001f);
            return pulse;
        }

        AnirufLookParam attentionTick(AnirufTickSinkCollector sink, boolean canRest) {
            var clock = new IdleGazeTickParam();
            clock.setGeneration(generation);
            clock.setServerTick(++time);
            clock.setSuggestion(suggestion);
            enrichment.enrich(ref, 8000 - time * 3, sink, AnirufControlState.NEUTRAL, view(),
                    id -> Optional.empty(), canRest ? this::samplePlayer : null, clock);
            assertTrue(enrichment.takeIdleGazeFeedback(AnirufTickSinkCollector.create()).isEmpty());
            var pulse = commit(sink);
            feedback = enrichment.takeIdleGazeFeedback(sink);
            assertTrue(enrichment.takeIdleGazeFeedback(sink).isEmpty());
            return pulse;
        }

        IdleGazeFeedbackResult until(IdleGazeFeedbackStage stage) {
            for (int i = 0; i < 200; i++) {
                attentionTick();
                for (var event : feedback) {
                    if (event.getStage() == stage) return event;
                }
            }
            throw new AssertionError("No idle gaze stage " + stage);
        }

        private VecCoords samplePlayer() {
            samples++;
            return player;
        }

        private AnirufLookParam commit(AnirufTickSinkCollector sink) {
            var motion = new RecordingMotion();
            sink.pulses().commitPulses(ports(motion));
            if (motion.lastLook != null) {
                yaw = motion.lastLook.getYaw();
                pitch = motion.lastLook.getPitch();
            }
            return motion.lastLook;
        }
    }

    @Test
    public void enrich_pureBackward_keepsHeadYawFacingNotTravelHeading() {
        MotionSessionPulseEnrichment enrichment = new MotionSessionPulseEnrichment();
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        float headYaw = -90f;
        EntityView view = new EntityView(
                headYaw, 0f, VecCoords.of(0, 64, 0), Optional.empty(), Optional.empty());
        AnirufControlState backward = AnirufControlState.active(-1.0, 0.0, false, false, "test");

        enrichment.enrich(SELF, 1L, sink, backward, view, requestId -> Optional.empty());

        RecordingMotion motion = new RecordingMotion();
        sink.pulses().commitPulses(ports(motion));
        float travelHeading = MotionMovementBearings.movementHeadingDeg(headYaw, -1.0, 0.0);
        assertEquals(90f, travelHeading, 0.05f);
        assertNotNull(motion.lastLook);
        assertTrue(Math.abs(motion.lastLook.getYaw() - headYaw) < 0.5f);
        assertTrue(Math.abs(motion.lastLook.getYaw() - travelHeading) > 45f);
        assertNotNull(motion.lastBodyTurn);
        assertEquals(headYaw, motion.lastBodyTurn.getBodyYaw(), 0.05f);
    }

    @Test
    public void enrich_writesBodyTurnWhenMoving() {
        MotionSessionPulseEnrichment enrichment = new MotionSessionPulseEnrichment();
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        EntityView view = new EntityView(
                0f, 0f, VecCoords.of(0, 64, 0), Optional.empty(), Optional.empty());
        AnirufControlState control = AnirufControlState.active(1.0, 0.0, false, false, "test");

        enrichment.enrich(SELF, 1L, sink, control, view, requestId -> Optional.empty());

        RecordingMotion motion = new RecordingMotion();
        sink.pulses().commitPulses(ports(motion));
        assertEquals("look", motion.calls.get(0));
        assertEquals("turnBody", motion.calls.get(1));
        assertEquals(0f, motion.lastBodyTurn.getBodyYaw(), 0.05f);
    }

    @Test
    public void worldWalkUsesTheWinningLookInTheSameFrameWithoutKeepingControl() {
        var scheduler = new AnirufActionScheduler();
        var driver = new AnirufSchedulerTickDriver(scheduler);
        var enrichment = new MotionSessionPulseEnrichment();
        var view = new EntityView(0f, -35f, VecCoords.of(0, 64, 0), Optional.empty(), Optional.empty());
        var walk = new MotionWorldWalkParam();
        walk.setHeadingDeg(37.0);
        walk.setMagnitude(1.0);
        var movement = new ActionOffer(1L, ActionLane.MOVEMENT, 5,
                sink -> MotionActuation.applyWorldWalk(sink, "walk", 5, walk));

        scheduler.submit(movement);
        var stillView = AnirufTickSinkCollector.create();
        driver.tick(SELF, 1L, stillView);
        var stillControl = AnirufControlResolver.resolve(1L, stillView.controlOffers());
        enrichment.enrich(SELF, 1L, stillView, stillControl, view, id -> Optional.empty());
        var stillMotion = new RecordingMotion();
        stillView.pulses().commitPulses(ports(stillMotion));
        assertTrue(stillMotion.calls.isEmpty());
        var diagonal = stillControl.forViewYaw(view.yaw());
        assertEquals(37f, MotionMovementBearings.movementHeadingDeg(view.yaw(), diagonal.forward(), diagonal.strafe()), 1.0e-4f);

        scheduler.submit(movement);
        scheduler.submit(new ActionOffer(2L, ActionLane.MOVEMENT, 4,
                sink -> { throw new AssertionError("Losing movement must not write control"); }));
        scheduler.submit(new ActionOffer(3L, ActionLane.LOOK, 4,
                sink -> { throw new AssertionError("Losing look must not write pulses"); }));
        scheduler.submit(new ActionOffer(4L, ActionLane.LOOK, 5,
                sink -> MotionActuation.applyLook(sink, look(127f, 24f))));
        var turns = AnirufTickSinkCollector.create();
        driver.tick(SELF, 2L, turns);
        var turnControl = AnirufControlResolver.resolve(2L, turns.controlOffers());
        enrichment.enrich(SELF, 2L, turns, turnControl, view, id -> Optional.empty());
        var turnsMotion = new RecordingMotion();
        turns.pulses().commitPulses(ports(turnsMotion));
        assertEquals(List.of("look"), turnsMotion.calls);
        float committedYaw = turnsMotion.lastLook.getYaw();
        assertEquals(127f, committedYaw, 0f);
        assertEquals(24f, turnsMotion.lastLook.getPitch(), 0f);
        var strafe = turnControl.forViewYaw(committedYaw);
        assertEquals(0.0, strafe.forward(), 1.0e-9);
        assertEquals(1.0, strafe.strafe(), 1.0e-9);
        assertEquals(37f, MotionMovementBearings.movementHeadingDeg(committedYaw, strafe.forward(), strafe.strafe()), 1.0e-4f);

        var next = AnirufTickSinkCollector.create();
        driver.tick(SELF, 3L, next);
        assertTrue(AnirufControlResolver.resolve(3L, next.controlOffers()).neutral());
    }

    @Test
    public void explicitLookWinsOverDigAndRelativeLocomotionPosture() {
        var enrichment = new MotionSessionPulseEnrichment();
        var sink = AnirufTickSinkCollector.create();
        MotionActuation.applyLook(sink, look(127f, 24f));
        var dig = new AnirufDigActivityParam();
        dig.setRequestId(42L);
        dig.setBlock(new BlockRef(DIM, new Coords(5, 64, 5)));
        sink.activity().dig(dig);

        var moving = AnirufControlState.active(1.0, 0.0, false, false, "test");
        var view = new EntityView(0f, -35f, VecCoords.of(0.5, 64, 0.5), Optional.empty(), Optional.empty());
        var reader = activityReader(Map.of(42L, AnirufActivityPhase.ACTIVE));
        enrichment.enrich(SELF, 1L, sink, moving, view, reader);
        var motion = new RecordingMotion();
        sink.pulses().commitPulses(ports(motion));
        assertEquals(List.of("look", "turnBody"), motion.calls);
        assertEquals(127f, motion.lastLook.getYaw(), 0f);
        assertEquals(24f, motion.lastLook.getPitch(), 0f);

        var next = AnirufTickSinkCollector.create();
        enrichment.enrich(SELF, 2L, next, moving, view, reader);
        var nextMotion = new RecordingMotion();
        next.pulses().commitPulses(ports(nextMotion));
        assertEquals(List.of("look", "turnBody"), nextMotion.calls);
        assertTrue(nextMotion.lastLook.getYaw() < 0f);
    }

    private static MotionLookIntent look(float yaw, float pitch) {
        var intent = new MotionLookIntent();
        intent.setYaw(yaw);
        intent.setPitch(pitch);
        return intent;
    }

    @Test
    public void enrich_easesLocomotionYawAcrossTicks() {
        MotionSessionPulseEnrichment enrichment = new MotionSessionPulseEnrichment();
        AnirufControlState strafeRight = AnirufControlState.active(0.0, 1.0, false, false, "test");
        float targetHeading = -90f;
        float simulatedHeadYaw = 0f;

        AnirufTickSinkCollector first = AnirufTickSinkCollector.create();
        EntityView firstView = new EntityView(
                simulatedHeadYaw, 0f, VecCoords.of(0, 64, 0), Optional.empty(), Optional.empty());
        enrichment.enrich(SELF, 1L, first, strafeRight, firstView, requestId -> Optional.empty());
        RecordingMotion firstMotion = new RecordingMotion();
        first.pulses().commitPulses(ports(firstMotion));

        assertEquals(targetHeading, firstMotion.lastBodyTurn.getBodyYaw(), 0.05f);
        float firstHeadYaw = firstMotion.lastLook.getYaw();
        assertTrue(Math.abs(firstHeadYaw - targetHeading) > 20f);
        assertTrue(Math.abs(firstHeadYaw) <= SOFT_YAW_CAP + 0.5f);
        simulatedHeadYaw = firstHeadYaw;

        AnirufTickSinkCollector later = AnirufTickSinkCollector.create();
        EntityView laterView = new EntityView(
                simulatedHeadYaw, 0f, VecCoords.of(0, 64, 0), Optional.empty(), Optional.empty());
        enrichment.enrich(SELF, 2L, later, strafeRight, laterView, requestId -> Optional.empty());
        RecordingMotion laterMotion = new RecordingMotion();
        later.pulses().commitPulses(ports(laterMotion));
        assertTrue(Math.abs(laterMotion.lastLook.getYaw()) > Math.abs(firstHeadYaw));
    }

    @Test
    public void enrich_easesLocomotionPitchTowardHorizontal() {
        MotionSessionPulseEnrichment enrichment = new MotionSessionPulseEnrichment();
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        float downwardPitch = -40f;
        EntityView view = new EntityView(
                0f, downwardPitch, VecCoords.of(0, 64, 0), Optional.empty(), Optional.empty());
        AnirufControlState forward = AnirufControlState.active(1.0, 0.0, false, false, "test");

        enrichment.enrich(SELF, 5L, sink, forward, view, requestId -> Optional.empty());

        RecordingMotion motion = new RecordingMotion();
        sink.pulses().commitPulses(ports(motion));
        assertNotNull(motion.lastLook);
        assertTrue(motion.lastLook.getPitch() > downwardPitch);
        assertTrue(motion.lastLook.getPitch() >= downwardPitch + SOFT_PITCH_CAP - 0.5f);
        assertTrue(motion.lastLook.getPitch() <= 0.5f);
    }

    @Test
    public void enrich_bodyTurnSnapsWhenTorsoFarFromTravelHeading() {
        MotionSessionPulseEnrichment enrichment = new MotionSessionPulseEnrichment();
        AnirufControlState strafeRight = AnirufControlState.active(0.0, 1.0, false, false, "test");
        float headYaw = 0f;
        float bodyYaw = 120f;
        float travelHeading = -90f;
        EntityView view = new EntityView(
                headYaw, 0f, VecCoords.of(0, 64, 0), Optional.of(bodyYaw), Optional.empty());

        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        enrichment.enrich(SELF, 1L, sink, strafeRight, view, requestId -> Optional.empty());

        RecordingMotion motion = new RecordingMotion();
        sink.pulses().commitPulses(ports(motion));
        assertEquals(travelHeading, motion.lastBodyTurn.getBodyYaw(), 0.05f);
    }

    @Test
    public void enrich_bodyTurnEasesFromBodyYawWhenCloseToTravelHeading() {
        MotionSessionPulseEnrichment enrichment = new MotionSessionPulseEnrichment();
        AnirufControlState strafeRight = AnirufControlState.active(0.0, 1.0, false, false, "test");
        float travelHeading = -90f;
        float bodyYaw = -75f;
        EntityView view = new EntityView(
                0f, 0f, VecCoords.of(0, 64, 0), Optional.of(bodyYaw), Optional.empty());

        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        enrichment.enrich(SELF, 1L, sink, strafeRight, view, requestId -> Optional.empty());

        RecordingMotion motion = new RecordingMotion();
        sink.pulses().commitPulses(ports(motion));
        float easedBody = motion.lastBodyTurn.getBodyYaw();
        assertTrue(easedBody < bodyYaw);
        assertTrue(Math.abs(easedBody - travelHeading) < Math.abs(bodyYaw - travelHeading));
        assertTrue(Math.abs(easedBody - bodyYaw) <= SOFT_YAW_CAP + 0.5f);
    }

    @Test
    public void enrich_skipsBodyTurnWhenNeutral() {
        MotionSessionPulseEnrichment enrichment = new MotionSessionPulseEnrichment();
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        EntityView view = new EntityView(
                45f, 0f, VecCoords.of(0, 64, 0), Optional.empty(), Optional.empty());

        enrichment.enrich(SELF, 1L, sink, AnirufControlState.NEUTRAL, view, requestId -> Optional.empty());

        RecordingMotion motion = new RecordingMotion();
        sink.pulses().commitPulses(ports(motion));
        assertTrue(motion.calls.isEmpty());
    }

    @Test
    public void enrich_appliesDigLookWhileActivityActive() {
        long requestId = 42L;
        BlockRef block = new BlockRef(DIM, new Coords(5, 64, 5));
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        AnirufDigActivityParam dig = new AnirufDigActivityParam();
        dig.setRequestId(requestId);
        dig.setBlock(block);
        sink.activity().dig(dig);

        AnirufActivityReader reader = activityReader(Map.of(requestId, AnirufActivityPhase.ACTIVE));

        EntityView view = new EntityView(
                0f, 0f, VecCoords.of(0.5, 64.0, 0.5), Optional.empty(), Optional.empty());
        MotionSessionPulseEnrichment enrichment = new MotionSessionPulseEnrichment();
        enrichment.enrich(SELF, 2L, sink, AnirufControlState.NEUTRAL, view, reader);

        RecordingMotion motion = new RecordingMotion();
        sink.pulses().commitPulses(ports(motion));
        assertEquals("look", motion.calls.get(0));
        float yaw = motion.lastLook.getYaw();
        assertTrue(Math.abs(yaw) > 2f);
        assertTrue(Math.abs(yaw + 45f) > 10f);
        assertTrue(Math.abs(yaw) <= SOCIAL_YAW_CAP + 0.5f);
        assertTrue(motion.lastLook.getPitch() < 0f);
    }

    @Test
    public void enrich_persistsDigTargetAcrossTicksWithoutResubmit() {
        long requestId = 7L;
        BlockRef block = new BlockRef(DIM, new Coords(1, 64, 1));
        AnirufTickSinkCollector first = AnirufTickSinkCollector.create();
        AnirufDigActivityParam dig = new AnirufDigActivityParam();
        dig.setRequestId(requestId);
        dig.setBlock(block);
        first.activity().dig(dig);

        AnirufActivityReader reader = activityReader(Map.of(requestId, AnirufActivityPhase.WAITING));
        EntityView view = new EntityView(
                0f, 0f, VecCoords.of(0.5, 64.0, 0.5), Optional.empty(), Optional.empty());
        MotionSessionPulseEnrichment enrichment = new MotionSessionPulseEnrichment();

        enrichment.enrich(SELF, 1L, first, AnirufControlState.NEUTRAL, view, reader);
        RecordingMotion firstCommit = new RecordingMotion();
        first.pulses().commitPulses(ports(firstCommit));
        assertNotNull(firstCommit.lastLook);
        float firstYaw = firstCommit.lastLook.getYaw();

        EntityView afterFirstTick = new EntityView(
                firstYaw,
                firstCommit.lastLook.getPitch(),
                VecCoords.of(0.5, 64.0, 0.5),
                Optional.empty(),
                Optional.empty());
        AnirufTickSinkCollector second = AnirufTickSinkCollector.create();
        enrichment.enrich(SELF, 2L, second, AnirufControlState.NEUTRAL, afterFirstTick, reader);
        RecordingMotion secondCommit = new RecordingMotion();
        second.pulses().commitPulses(ports(secondCommit));
        assertNotNull(secondCommit.lastLook);
        assertTrue(Math.abs(secondCommit.lastLook.getYaw()) > Math.abs(firstYaw));
    }

    @Test
    public void enrich_digWinsLookLaneWhileMovingStillTurnsBody() {
        long requestId = 9L;
        BlockRef block = new BlockRef(DIM, new Coords(5, 64, 5));
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        AnirufDigActivityParam dig = new AnirufDigActivityParam();
        dig.setRequestId(requestId);
        dig.setBlock(block);
        sink.activity().dig(dig);

        AnirufActivityReader reader = activityReader(Map.of(requestId, AnirufActivityPhase.ACTIVE));
        EntityView view = new EntityView(
                0f, 0f, VecCoords.of(0.5, 64.0, 0.5), Optional.empty(), Optional.empty());
        AnirufControlState moving = AnirufControlState.active(1.0, 0.0, false, false, "test");

        MotionSessionPulseEnrichment enrichment = new MotionSessionPulseEnrichment();
        enrichment.enrich(SELF, 3L, sink, moving, view, reader);

        RecordingMotion motion = new RecordingMotion();
        sink.pulses().commitPulses(ports(motion));
        assertEquals(2, motion.calls.size());
        assertEquals("look", motion.calls.get(0));
        assertEquals("turnBody", motion.calls.get(1));
        float lookYaw = motion.lastLook.getYaw();
        assertTrue(Math.abs(lookYaw + 45f) > 10f);
        assertEquals(0f, motion.lastBodyTurn.getBodyYaw(), 0.05f);
    }

    private static AnirufActivityReader activityReader(Map<Long, AnirufActivityPhase> phases) {
        return id -> {
            AnirufActivityPhase phase = phases.get(id);
            if (phase == null) {
                return Optional.empty();
            }
            AnirufActivityStateResult result = new AnirufActivityStateResult();
            result.setRequestId(id);
            result.setPhase(phase);
            return Optional.of(result);
        };
    }

    private static AnirufAccessPorts ports(RecordingMotion motion) {
        return new AnirufAccessPorts(SELF, motion, stubAttack(), stubInteract());
    }

    private static AnirufAttackAccess stubAttack() {
        return new AnirufAttackAccess() {
            @Override
            public AnirufAttackEntityResult attackEntity(AnirufRef self, AnirufAttackEntityParam param) {
                return new AnirufAttackEntityResult();
            }

            @Override
            public AnirufBreakBlockResult breakBlock(AnirufRef self, AnirufBreakBlockParam param) {
                return new AnirufBreakBlockResult();
            }
        };
    }

    private static AnirufInteractAccess stubInteract() {
        return (self, param) -> new AnirufUseResult();
    }

    private static final class RecordingMotion implements AnirufMotionAccess {
        final List<String> calls = new ArrayList<>();
        AnirufLookParam lastLook;
        AnirufBodyTurnParam lastBodyTurn;

        @Override
        public AnirufLocomotionResult applyLocomotion(AnirufRef self, AnirufLocomotionParam param) {
            return new AnirufLocomotionResult();
        }

        @Override
        public AnirufJumpResult jump(AnirufRef self, AnirufJumpParam param) {
            return new AnirufJumpResult();
        }

        @Override
        public AnirufLookResult look(AnirufRef self, AnirufLookParam param) {
            calls.add("look");
            lastLook = param;
            return new AnirufLookResult();
        }

        @Override
        public AnirufBodyTurnResult turnBody(AnirufRef self, AnirufBodyTurnParam param) {
            calls.add("turnBody");
            lastBodyTurn = param;
            return new AnirufBodyTurnResult();
        }
    }
}
