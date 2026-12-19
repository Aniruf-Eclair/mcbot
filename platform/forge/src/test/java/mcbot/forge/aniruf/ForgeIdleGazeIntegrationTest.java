package mcbot.forge.aniruf;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import mcbot.attention.wake.domain.WakeSignal;
import mcbot.attention.wake.source.GazeWakeController;
import mcbot.aniruf.motion.session.domain.IdleGazeSuggestionParam;
import mcbot.aniruf.motion.session.enums.IdleGazeSector;
import mcbot.aniruf.motion.session.enums.IdleGazeTarget;
import mcbot.aniruf.perception.events.PerceptionMemory;
import mcbot.aniruf.perception.survey.PassiveSenses;
import mcbot.aniruf.perception.survey.SightMemory;
import mcbot.aniruf.perception.survey.domain.PassiveFrame;
import mcbot.aniruf.perception.survey.domain.PassiveVisionResult;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.forge.aniruf.activity.ForgeAnirufActivityEngine;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.control.AnirufControlState;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import mcbot.platform.api.aniruf.frame.AnirufAccessPorts;
import mcbot.platform.api.aniruf.frame.AnirufActionKeys;
import mcbot.platform.api.aniruf.motion.AnirufMotionAccess;
import mcbot.platform.api.aniruf.motion.domain.*;
import mcbot.platform.api.entity.EntityIdentity;
import mcbot.platform.api.entity.EntityKinematics;
import mcbot.platform.api.entity.EntityPlacement;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.EntityView;
import mcbot.platform.api.entity.vision.domain.VisionContact;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.server.ServerIdleWindow;
import mcbot.platform.api.server.perception.PerceptionEvents;
import mcbot.platform.api.server.perception.domain.PerceptionFact.Pose;
import mcbot.platform.api.server.perception.domain.PerceptionFact.Sound;
import org.junit.Test;

public class ForgeIdleGazeIntegrationTest {
    private static final VecCoords EYE = VecCoords.of(0, 2, 0);
    private static final VecCoords STILL = VecCoords.of(0, 0, 0);
    private static final VecCoords PASSING = VecCoords.of(-0.15, 0, 0);
    private static final VecCoords NORTH_CONTACT = VecCoords.of(0, 2, -1.5);
    private static final VecCoords CENTER_HIT = VecCoords.of(-1.123, 2.75, 2.875);
    private static final EntityRef OTHER = new EntityRef(new UUID(0, 2), "minecraft:overworld");
    private static final long WORLD_TIME = 9_000L;

    @Test public void passiveIntuitionCausesAQuietCompanionToTurnBackDwellAndReturn() {
        var enabled = new Fixture(true);
        var baseline = new Fixture(false);
        for (int tick = 1; tick <= 40; tick++) {
            enabled.tick(tick);
            baseline.tick(tick);
        }
        enabled.sample(40, List.of(), List.of(approach()), true);
        baseline.sample(40, List.of(), List.of(approach()), true);
        assertEquals(Boolean.TRUE, enabled.publication.getIntuition().getObservations().get(0).getApproaching());
        assertNull(enabled.legacy);
        assertEquals(0, enabled.looks);
        var suggestion = enabled.suggestion(41);
        assertEquals(IdleGazeTarget.WORLD_SECTOR, suggestion.getTarget());
        assertEquals(IdleGazeSector.NORTH, suggestion.getSector());
        assertTrue(suggestion.isInterruptPause());
        assertNull(suggestion.getHitPos());
        enabled.tick(41);
        baseline.tick(41);
        assertTrue(Math.abs(enabled.yaw) > 0 && Math.abs(enabled.yaw) < 10);
        assertEquals(0, baseline.looks);
        assertNull(enabled.suggestion(41)); // Commit consumed the suggestion.

        int arrival = 42;
        while (Math.abs(enabled.yaw) != 180f && arrival < 180) enabled.tick(arrival++);
        assertEquals(180f, Math.abs(enabled.yaw), 0f);
        int firstSettledTick = arrival;
        enabled.sample(arrival - 1, List.of(new VisionEntityHit(OTHER, 1.5, NORTH_CONTACT, false)), List.of(), true);
        assertNotNull(enabled.legacy);
        assertNull(enabled.suggestion(firstSettledTick)); // Entering the center does not replay the contact.
        int atArrival = enabled.looks;
        for (int tick = firstSettledTick; tick < firstSettledTick + 17; tick++) enabled.tick(tick);
        assertEquals(atArrival, enabled.looks);
        int returned = firstSettledTick + 17;
        while (returned < firstSettledTick + 160 && Math.abs(enabled.yaw % 360) != 0f) enabled.tick(returned++);
        assertEquals(0f, enabled.yaw % 360, 0f);
        int atRest = enabled.looks;
        enabled.tick(returned);
        assertEquals(atRest, enabled.looks);
        assertEquals(0f, enabled.pitch, 0f);
        assertEquals(0, enabled.fallbackSamples);
        assertEquals(2, enabled.visionQueries);
    }

    @Test public void freshCenterHitAimsAtTheSampledPointAndPreservesLegacyVision() {
        var fixture = new Fixture(true);
        IdleGazeSuggestionParam suggestion = null;
        for (int tick = 1; tick < 165 && fixture.looks == 0; tick++) {
            if (tick == 42) suggestion = fixture.suggestion(tick);
            fixture.tick(tick);
            if (tick >= 41 && (tick - 41) % 4 == 0) {
                var contact = new VisionContact(OTHER, CENTER_HIT, false, false, true);
                contact.setVelocity(PASSING);
                fixture.sample(tick, List.of(new VisionEntityHit(OTHER, 3.4, CENTER_HIT, false)),
                        List.of(contact), true);
            }
        }
        assertNotNull(suggestion);
        assertEquals(IdleGazeTarget.POINT, suggestion.getTarget());
        assertEquals(CENTER_HIT, suggestion.getHitPos());
        assertFalse(suggestion.isInterruptPause());
        assertEquals(WORLD_TIME, fixture.legacy.getWorldTick().longValue());
        assertEquals(STILL, fixture.legacy.getContacts().get(0).getPosition());
        assertTrue(fixture.yaw > 0);
        assertTrue(fixture.pitch < 0);
        assertEquals(0, fixture.fallbackSamples);
    }

    @Test public void onsetSuggestionEmitsGazeWakeSignalThroughSink() {
        var fixture = new Fixture(true, true);
        for (int tick = 1; tick <= 60; tick++) fixture.tick(tick);
        fixture.sample(60, List.of(new VisionEntityHit(OTHER, 3.4, CENTER_HIT, false)), List.of(), true);
        for (int tick = 61; tick <= 64; tick++) fixture.tick(tick);
        fixture.sample(64, List.of(new VisionEntityHit(OTHER, 3.4, VecCoords.of(CENTER_HIT.x() + 0.5,
                CENTER_HIT.y(), CENTER_HIT.z()), false)), List.of(), true);
        assertNotNull(fixture.suggestion(65));
        assertEquals(1, fixture.wakeSignals.size());
        var signal = fixture.wakeSignals.get(0);
        assertEquals(GazeWakeController.SOURCE_ID, signal.getSourceId());
        assertEquals(65L, signal.getServerTick());
        assertEquals(OTHER.dimensionKey(), signal.getDimensionKey());
        assertEquals("visual_onset", signal.getReason());
    }

    @Test public void closeStepsCanDriveLookTowardTheEventWorldBearingAfterObserverTurn() {
        var fixture = new Fixture(true);
        fixture.yaw = 30;
        for (int tick = 1; tick < 85; tick++) fixture.tick(tick);
        var point = VecCoords.of(1.25, 2, -1.25);
        fixture.step(85, -135, point);
        var sound = fixture.suggestion(85);
        assertEquals(IdleGazeTarget.WORLD_SECTOR, sound.getTarget());
        assertEquals(IdleGazeSector.NORTHEAST, sound.getSector());
        assertFalse(sound.isInterruptPause());
        assertEquals(105L, sound.getExpiresTick().longValue());
        fixture.tick(85);
        for (int tick = 86; tick <= 164 && fixture.looks == 0; tick++) {
            if ((tick - 85) % 6 == 0) fixture.step(tick, fixture.yaw, point);
            fixture.tick(tick);
        }
        assertTrue(fixture.yaw < 30);
        assertEquals(0, fixture.visionQueries);
        assertEquals(0, fixture.fallbackSamples);

        var expired = new Fixture(true);
        expired.tick(85);
        expired.step(86, -135, point);
        assertNotNull(expired.suggestion(86));
        for (int tick = 87; tick < 106; tick++) expired.tick(tick);
        assertNull(expired.suggestion(106));
    }

    @Test public void activeLookWinsImmediatelyAndLateFramesCannotResurrectClearedGaze() {
        var fixture = new Fixture(true);
        for (int tick = 1; tick <= 40; tick++) fixture.tick(tick);
        fixture.sample(40, List.of(), List.of(approach()), true);
        var old = fixture.publication;
        fixture.tick(41);
        assertEquals(1, fixture.looks);

        var driverFrame = AnirufTickSinkCollector.create();
        var commanded = new AnirufLookParam();
        commanded.setYaw(31);
        driverFrame.pulses().put(AnirufActionKeys.LOOK, commanded);
        fixture.tick(42, driverFrame, false);
        assertEquals(2, fixture.looks);
        assertEquals(31f, fixture.yaw, 0f);
        for (int tick = 43; tick < 83; tick++) fixture.tick(tick);
        assertEquals(2, fixture.looks);

        fixture.commit.clearIdleBinding();
        var prior = fixture.binding;
        fixture.bind(prior.entity());
        assertNotSame(prior, fixture.binding);
        fixture.tick(40);
        fixture.bridge.observe(old);
        assertNull(fixture.suggestion(41));
        fixture.clear();
        fixture.commit.clearPulseEnrichment();
        fixture.bridge.observe(old);
        fixture.bind(prior.entity());
        fixture.tick(1);
        fixture.sample(2, List.of(), List.of(approach()), true); // Future relative to the last completed tick.
        assertNull(fixture.suggestion(2));
        fixture.commit.stopIdleGaze();
        fixture.commit.stopIdleGaze();
        fixture.sample(6, List.of(), List.of(approach()), true);
        assertNull(fixture.bridge.beginTick(fixture.binding, 7, fixture.view(), true));
        assertEquals(2, fixture.looks);
    }

    @Test public void missingBudgetPreservesTheOrdinaryFallbackAndFailedCommitDoesNotConsumeAnOffer() {
        var baseline = new Fixture(true);
        for (int tick = 1; tick <= 40; tick++) baseline.tick(tick);
        baseline.sample(40, List.of(), List.of(approach()), false);
        assertEquals(0, baseline.visionQueries);
        assertNull(baseline.suggestion(41));
        for (int tick = 41; tick < 101; tick++) baseline.tick(tick);
        assertEquals(0, baseline.looks);
        for (int tick = 101; tick <= 161 && baseline.looks == 0; tick++) baseline.tick(tick);
        assertEquals(1, baseline.looks);
        assertTrue(Math.abs(baseline.yaw) < 10f);

        var failed = new Fixture(true);
        for (int tick = 1; tick <= 40; tick++) failed.tick(tick);
        failed.sample(40, List.of(), List.of(approach()), true);
        var offer = failed.suggestion(41);
        failed.failLook = true;
        assertThrows(IllegalStateException.class, () -> failed.tick(41));
        assertEquals(offer.getSuggestionId(), failed.suggestion(41).getSuggestionId());
    }

    @Test public void stationaryCrowdRemainsBoundedAcrossRepeatedPassiveTicks() {
        var fixture = new Fixture(true);
        fixture.entityType = "minecraft:sheep";
        var hits = IntStream.range(1, 10).mapToObj(i -> {
            var sheep = new EntityRef(new UUID(1, i), OTHER.dimensionKey());
            return new VisionEntityHit(sheep, 3.5, VecCoords.of(i / 10.0, 2, 3.5), false);
        }).toList();
        for (int tick = 1; tick <= 520; tick++) {
            fixture.tick(tick);
            if (tick % 4 != 0) continue;
            fixture.sample(tick, hits, List.of(), true);
            assertTrue(fixture.publication.getCenter().isTruncated());
            assertEquals(8, fixture.publication.getCenter().getObservations().size());
            assertNull(fixture.suggestion(tick));
        }
        assertEquals(130, fixture.visionQueries);
    }

    private static VisionContact approach() {
        var contact = new VisionContact(OTHER, NORTH_CONTACT, false, false, false);
        contact.setVelocity(VecCoords.of(0, 0, 0.2));
        return contact;
    }

    private static final class Fixture implements AnirufSession, AnirufMotionAccess {
        private AnirufRef binding = new AnirufRef(new EntityRef(new UUID(0, 1), OTHER.dimensionKey()));
        private PerceptionEvents.Listener events;
        private final PerceptionMemory memory = new PerceptionMemory(listener -> {
            events = listener;
            return () -> events = null;
        });
        private final List<WakeSignal> wakeSignals = new ArrayList<>();
        private final ForgeIdleGazeAttention bridge;
        private final ForgeAnirufSessionTickCommit commit;
        private final PassiveSenses passive;
        private float yaw, pitch;
        private int looks, fallbackSamples, visionQueries;
        private boolean failLook;
        private String entityType = "minecraft:player";
        private PassiveFrame legacy;
        private PassiveVisionResult publication;
        private VisionQueryResult visible;

        private Fixture(boolean enabled) {
            this(enabled, false);
        }

        private Fixture(boolean enabled, boolean withWakeSink) {
            bridge = withWakeSink
                    ? new ForgeIdleGazeAttention(() -> binding, memory, wakeSignals::add)
                    : new ForgeIdleGazeAttention(() -> binding, memory);
            commit = new ForgeAnirufSessionTickCommit(
                    self -> new AnirufAccessPorts(self, this, null, null), this::read, null,
                    new ForgeAnirufActivityEngine(() -> null, this, null, null), bridge);
            passive = new PassiveSenses(this, this::read, query -> {
                visionQueries++;
                return visible;
            }, new SightMemory(), result -> legacy = result, result -> {
                publication = result;
                if (enabled) bridge.observe(result);
            });
        }

        private EntitySnapshot read(EntityRef ref) {
            return new EntitySnapshot(ref, true, new EntityPlacement(STILL, new Coords(0, 0, 0), WORLD_TIME, 5),
                    new EntityIdentity(ref.uuid(), "Fixture entity", entityType),
                    new EntityKinematics(STILL, false, false, false), Optional.empty(), Optional.empty());
        }

        private EntityView view() {
            return new EntityView(yaw, pitch, EYE, Optional.empty(), Optional.empty());
        }

        private void tick(long tick) {
            tick(tick, AnirufTickSinkCollector.create(), true);
        }

        private void tick(long tick, AnirufTickSinkCollector frame, boolean idle) {
            commit.commitPulses(binding, WORLD_TIME, tick, frame, AnirufControlState.NEUTRAL, view(), idle ? () -> {
                fallbackSamples++;
                return null;
            } : null);
        }

        private IdleGazeSuggestionParam suggestion(long tick) {
            return bridge.beginTick(binding, tick, view(), true).getSuggestion();
        }

        private void sample(long tick, List<VisionEntityHit> hits, List<VisionContact> contacts, boolean budget) {
            visible = new VisionQueryResult(EYE, yaw, pitch, Optional.empty(), hits);
            visible.supplement().setObserverVelocity(STILL);
            visible.supplement().setContacts(contacts);
            passive.onIdle(new ServerIdleWindow() {
                @Override public long tick() { return tick; }
                @Override public boolean hasTime() { return budget; }
            });
        }

        private void step(long tick, float sampledYaw, VecCoords point) {
            events.sound(new Sound(new Pose(binding, tick, EYE, sampledYaw, pitch), "step", OTHER, point, 16., true, "player"));
        }

        @Override public Optional<AnirufRef> bound() { return Optional.ofNullable(binding); }
        @Override public void bind(EntityRef controlledBody) { binding = new AnirufRef(controlledBody); }
        @Override public void clear() { binding = null; }
        @Override public void tick() { throw new AssertionError("Unexpected session tick"); }
        @Override public void setTickDriver(AnirufTickDriver driver) { throw new AssertionError("Unexpected driver"); }
        @Override public AnirufTickDriver tickDriver() { return AnirufTickDrivers.noOp(); }

        @Override public AnirufLookResult look(AnirufRef self, AnirufLookParam param) {
            if (failLook) throw new IllegalStateException("LOOK failed");
            assertSame(binding, self);
            yaw = param.getYaw();
            pitch = param.getPitch();
            looks++;
            return new AnirufLookResult();
        }

        @Override public AnirufLocomotionResult applyLocomotion(AnirufRef self, AnirufLocomotionParam param) {
            throw new AssertionError("Unexpected locomotion");
        }
        @Override public AnirufJumpResult jump(AnirufRef self, AnirufJumpParam param) {
            throw new AssertionError("Unexpected jump");
        }
        @Override public AnirufBodyTurnResult turnBody(AnirufRef self, AnirufBodyTurnParam param) {
            throw new AssertionError("Unexpected body turn");
        }
    }
}
