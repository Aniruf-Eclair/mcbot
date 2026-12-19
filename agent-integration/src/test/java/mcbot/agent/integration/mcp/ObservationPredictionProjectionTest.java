package mcbot.agent.integration.mcp;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import mcbot.agent.context.domain.StructuredObservationPack.SubjectForecast;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import mcbot.attention.algorithm.spatial.domain.ForecastAvailability;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.observation.domain.ObservedContact;
import mcbot.attention.observation.domain.ObservedFrame;
import mcbot.common.spatial.Vec3d;
import org.junit.Test;

public class ObservationPredictionProjectionTest {
    private final Object binding = new Object();
    private final SubjectKey sheep = new SubjectKey("overworld", UUID.randomUUID(), null);
    private final SubjectKey zombie = new SubjectKey("overworld", UUID.randomUUID(), null);
    private final SubjectKey player = new SubjectKey("overworld", UUID.randomUUID(), null);
    private final IdleVision idle = new IdleVision();

    @Test public void structuredPackIncludesPredictionWithoutNewSampling() {
        var association = new ObservationRequestVision();
        int capturesBefore = association.preUpgradeCaptures() + association.postUpgradeCaptures();
        int waitsBefore = association.postUpgradeWaits();
        publishContinuousHistory();
        var facts = new ObservationFactProjection.Snapshot(8L, List.of(
                new ObservationFactProjection.Row(ThreatObservationMode.CURRENT_CONFIRMED, 108L, "sheep", null,
                        null, null, false, null, null, null, null, null)));
        var prediction = ObservationPredictionProjection.fromSightHistory(idle, binding, 108L, facts);
        var pack = StructuredObservationPackBridge.fromSnapshot(facts, null, true,
                StructuredObservationPackBridge.notAttached(null), null, prediction);
        assertNotNull(pack);
        assertEquals(1, pack.getPrediction().getSubjects().size());
        SubjectForecast row = pack.getPrediction().getSubjects().get(0);
        assertEquals("available", row.getStatus());
        assertEquals(Integer.valueOf(4), row.getHorizonTicks());
        assertEquals(List.of(0L, 4L, 8L), row.getSourceClientTicks());
        assertEquals(Long.valueOf(112), row.getExpiryWorldTick());
        assertEquals("sheep", row.getTypeKey());
        assertFalse(pack.getThreats().isEmpty());
        assertEquals(capturesBefore, association.preUpgradeCaptures() + association.postUpgradeCaptures());
        assertEquals(waitsBefore, association.postUpgradeWaits());
    }

    @Test public void eachSubjectKeepsItsOwnForecastInOneWindow() {
        idle.history.publish(new ObservedFrame(binding, 0L, 100L, Vec3d.ZERO, Map.of(
                sheep, new ObservedContact("minecraft:sheep", Vec3d.of(6, 0, 0), false),
                player, new ObservedContact("minecraft:player", Vec3d.of(2, 0, 0), false))));
        idle.history.publish(new ObservedFrame(binding, 4L, 104L, Vec3d.ZERO, Map.of(
                sheep, new ObservedContact("minecraft:sheep", Vec3d.of(5.6, 0, 0), false),
                player, new ObservedContact("minecraft:player", Vec3d.of(2, 0, 0), false),
                zombie, new ObservedContact("minecraft:zombie", Vec3d.of(10, 0, 0), true))));
        idle.history.publish(new ObservedFrame(binding, 8L, 108L, Vec3d.ZERO, Map.of(
                sheep, new ObservedContact("minecraft:sheep", Vec3d.of(5.2, 0, 0), false),
                zombie, new ObservedContact("minecraft:zombie", Vec3d.of(9.6, 0, 0), true),
                player, new ObservedContact("minecraft:player", Vec3d.of(2, 0, 0), false))));
        var facts = new ObservationFactProjection.Snapshot(8L, List.of(
                row("minecraft:zombie", 1, List.of(10., 0., 0.)),
                row("minecraft:sheep", 2, List.of(5.2, 0., 0.)),
                row("minecraft:player", 3, List.of(2., 0., 0.))));
        var section = ObservationPredictionProjection.fromSightHistory(idle, binding, 108L, facts).structured();
        assertEquals(3, section.getSubjects().size());
        var zombieRow = find(section.getSubjects(), "minecraft:zombie", null);
        var sheepRow = find(section.getSubjects(), "minecraft:sheep", null);
        var playerRow = find(section.getSubjects(), "minecraft:player", null);
        assertEquals(ForecastAvailability.STATUS_UNAVAILABLE, zombieRow.getStatus());
        assertEquals("partial_visibility_gap", zombieRow.getReason());
        assertEquals(ForecastAvailability.STATUS_AVAILABLE, sheepRow.getStatus());
        assertNotNull(sheepRow.getDisplacementWorld());
        assertNull(zombieRow.getDisplacementWorld());
        assertEquals(ForecastAvailability.STATUS_UNAVAILABLE, playerRow.getStatus());
        assertEquals("frozen", playerRow.getReason());
    }

    @Test public void sameUuidAfterRebindDoesNotContinueOldTrack() {
        publishContinuousHistory();
        var before = ObservationPredictionProjection.fromSightHistory(idle, binding, 108L, null).structured()
                .getSubjects().get(0);
        assertEquals(ForecastAvailability.STATUS_AVAILABLE, before.getStatus());
        var rebound = new Object();
        idle.history.publish(new ObservedFrame(rebound, 12L, 112L, Vec3d.ZERO,
                Map.of(sheep, new ObservedContact("minecraft:sheep", Vec3d.of(4.8, 0, 0), false))));
        idle.history.publish(new ObservedFrame(rebound, 16L, 116L, Vec3d.ZERO,
                Map.of(sheep, new ObservedContact("minecraft:sheep", Vec3d.of(4.4, 0, 0), false))));
        var after = ObservationPredictionProjection.fromSightHistory(idle, rebound, 116L, null).structured()
                .getSubjects().get(0);
        assertEquals(ForecastAvailability.STATUS_UNAVAILABLE, after.getStatus());
        assertEquals("insufficient_velocity_history", after.getReason());
        assertNotEquals(before.getDisplacementWorld(), after.getDisplacementWorld());
    }

    @Test public void noHistoryStructuredFirstStillHasPredictionStatus() {
        var facts = ObservationFactProjection.fromPassive(idle, binding, 1L);
        assertTrue(facts.isEmpty());
        var pack = StructuredObservationPackBridge.fromSnapshot(
                new ObservationFactProjection.Snapshot(1L, List.of(
                        new ObservationFactProjection.Row(ThreatObservationMode.UNKNOWN, 1L, "sheep", null,
                                null, null, null, null, null, null, null, null))),
                null, true, StructuredObservationPackBridge.notAttached(null));
        assertEquals("unavailable", pack.getPrediction().getStatus());
        assertEquals("no_history", pack.getPrediction().getReason());
    }

    @Test public void nullVisionPathStillProjectsPredictionWithoutCapture() {
        var association = new ObservationRequestVision();
        publishContinuousHistory();
        var executor = AgentToolExecutor.withoutVision(idle);
        executor.judgeAt(108L);
        executor.applyStructuredObservation(new ObservationFactProjection.Snapshot(8L, List.of(
                new ObservationFactProjection.Row(ThreatObservationMode.CURRENT_CONFIRMED, 108L, "sheep", null,
                        null, null, false, null, null, null, null, null))));
        var pack = executor.structuredObservationPack();
        assertNotNull(pack);
        assertEquals(1, pack.getPrediction().getSubjects().size());
        assertEquals("available", pack.getPrediction().getSubjects().get(0).getStatus());
        assertEquals(0, association.preUpgradeCaptures() + association.postUpgradeCaptures());
        assertEquals(0, association.postUpgradeWaits());
    }

    @Test public void referenceFollowsSubjectNotSpeciesOrPosition() {
        var first = new SubjectKey("overworld", UUID.randomUUID(), null);
        var beside = new SubjectKey("overworld", UUID.randomUUID(), null);
        var late = new SubjectKey("overworld", UUID.randomUUID(), null);
        publish(0, 100, Map.of(
                first, husk(6, false),
                beside, husk(4.44, false)));
        publish(4, 104, Map.of(
                first, husk(5.6, false),
                beside, husk(4.84, false)));
        publish(8, 108, Map.of(
                first, husk(5.2, false),
                beside, husk(5.24, false),
                late, husk(20, false)));
        var facts = new ObservationFactProjection.Snapshot(8L, List.of(
                issued(null, "obs-decoy", "minecraft:husk", List.of(5.2, 0., 0.), 9),
                issued(first, "obs-husk-a", "minecraft:husk", List.of(5.2, 0., 0.), 1)));
        var prediction = ObservationPredictionProjection.fromSightHistory(idle, binding, 108L, facts);
        var section = prediction.structured();
        assertEquals(3, section.getSubjects().size());
        SubjectForecast firstRow = null;
        SubjectForecast besideRow = null;
        SubjectForecast lateRow = null;
        for (var row : section.getSubjects()) {
            var position = row.getMeasuredPositionWorld();
            var velocity = row.getMeasuredVelocityWorldBlocksPerClientTick();
            if (position != null && position.get(0) > 10) lateRow = row;
            else if (velocity != null && velocity.get(0) < 0) firstRow = row;
            else besideRow = row;
        }
        assertNotNull(firstRow);
        assertNotNull(besideRow);
        assertNotNull(lateRow);
        assertEquals("obs-husk-a", firstRow.getReferenceId());
        assertEquals(ForecastAvailability.STATUS_AVAILABLE, firstRow.getStatus());
        assertNull(besideRow.getReferenceId());
        assertEquals(ForecastAvailability.STATUS_AVAILABLE, besideRow.getStatus());
        assertEquals("identity_unlinked", besideRow.getReason());
        assertNull(lateRow.getReferenceId());
        assertEquals("partial_visibility_gap", lateRow.getReason());
        var pack = StructuredObservationPackBridge.fromSnapshot(facts, null, true,
                StructuredObservationPackBridge.notAttached(null), null, prediction);
        String json = pack.toJson();
        assertFalse(json.contains(first.getIdentity().toString()));
        assertFalse(json.contains(beside.getIdentity().toString()));
        assertFalse(json.contains(late.getIdentity().toString()));
    }

    @Test public void requestAt130ExpiresForecastSampledAt100() {
        publish(92, 92, Map.of(sheep, new ObservedContact("sheep", Vec3d.of(6, 0, 0), false)));
        publish(96, 96, Map.of(sheep, new ObservedContact("sheep", Vec3d.of(5.6, 0, 0), false)));
        publish(100, 100, Map.of(sheep, new ObservedContact("sheep", Vec3d.of(5.2, 0, 0), false)));
        var fresh = ObservationPredictionProjection.fromSightHistory(idle, binding, 100L, null).structured()
                .getSubjects().get(0);
        assertEquals(ForecastAvailability.STATUS_AVAILABLE, fresh.getStatus());
        var stale = ObservationPredictionProjection.fromSightHistory(idle, binding, 130L, null).structured()
                .getSubjects().get(0);
        assertEquals(ForecastAvailability.STATUS_UNAVAILABLE, stale.getStatus());
        assertEquals("expired", stale.getReason());
        var missing = ObservationPredictionProjection.fromSightHistory(idle, binding, null, null).structured();
        assertEquals(ForecastAvailability.STATUS_UNAVAILABLE, missing.getStatus());
        assertNotEquals(ForecastAvailability.STATUS_AVAILABLE, missing.getStatus());
        var executor = AgentToolExecutor.withoutVision(idle);
        var facts = new ObservationFactProjection.Snapshot(100L, List.of(
                new ObservationFactProjection.Row(ThreatObservationMode.CURRENT_CONFIRMED, 100L, "sheep", null,
                        null, null, false, null, null, null, null, null)));
        executor.judgeAt(100L);
        executor.applyStructuredObservation(facts);
        assertEquals(ForecastAvailability.STATUS_AVAILABLE,
                executor.structuredObservationPack().getPrediction().getSubjects().get(0).getStatus());
        executor.judgeAt(130L);
        executor.applyStructuredObservation(facts);
        var judged = executor.structuredObservationPack().getPrediction().getSubjects().get(0);
        assertEquals(ForecastAvailability.STATUS_UNAVAILABLE, judged.getStatus());
        assertEquals("expired", judged.getReason());
    }

    @Test public void oneSheepStaysOneSubjectAndFourSheepStayFour() {
        var flock = new IdleVision();
        for (long tick = 100; tick <= 112; tick += 4) {
            double x = 6 - (tick - 100) * 0.1;
            flock.history.publish(new ObservedFrame(binding, tick, tick, Vec3d.ZERO,
                    Map.of(sheep, new ObservedContact("minecraft:sheep", Vec3d.of(x, 0, 0), false))));
        }
        var one = ObservationPredictionProjection.fromSightHistory(flock, binding, 112L, null).structured();
        assertEquals(1, one.getSubjects().size());
        assertEquals(ForecastAvailability.STATUS_AVAILABLE, one.getSubjects().get(0).getStatus());
        var many = new IdleVision();
        var sheepRows = new java.util.LinkedHashMap<SubjectKey, ObservedContact>();
        var keys = new SubjectKey[4];
        for (int i = 0; i < 4; i++) {
            keys[i] = new SubjectKey("overworld", UUID.randomUUID(), null);
            sheepRows.put(keys[i], new ObservedContact("minecraft:sheep", Vec3d.of(2 + i, 0, 0), false));
        }
        many.history.publish(new ObservedFrame(binding, 100L, 100L, Vec3d.ZERO, sheepRows));
        var facts = new ObservationFactProjection.Snapshot(100L, List.of(
                issued(keys[0], "obs-sheep-0", "minecraft:sheep", List.of(2., 0., 0.), 1)));
        var four = ObservationPredictionProjection.fromSightHistory(many, binding, 100L, facts).structured();
        assertEquals(4, four.getSubjects().size());
        int linked = 0;
        for (var row : four.getSubjects()) {
            if ("obs-sheep-0".equals(row.getReferenceId())) linked++;
            else assertNull(row.getReferenceId());
        }
        assertEquals(1, linked);
    }

    private static ObservationFactProjection.Row row(String type, int imageId, List<Double> delta) {
        return new ObservationFactProjection.Row(ThreatObservationMode.CURRENT_CONFIRMED, 108L, type, null,
                null, null, false, null, null, null, null, null, null, delta, null, null, null, imageId, null);
    }

    private void publish(long tick, long worldTick, Map<SubjectKey, ObservedContact> contacts) {
        idle.history.publish(new ObservedFrame(binding, tick, worldTick, Vec3d.ZERO, contacts));
    }

    private static ObservedContact husk(double x, boolean threat) {
        return new ObservedContact("minecraft:husk", Vec3d.of(x, 0, 0), threat);
    }

    private static ObservationFactProjection.Row issued(SubjectKey subject, String reference, String type,
            List<Double> delta, int imageId) {
        return new ObservationFactProjection.Row(ThreatObservationMode.CURRENT_CONFIRMED, 108L, type, reference,
                null, null, false, null, null, null, null, null, null, delta, null, null, null, imageId, subject);
    }

    private static SubjectForecast find(List<SubjectForecast> rows, String typeKey, Integer imageId) {
        for (var row : rows) {
            if (typeKey.equals(row.getTypeKey()) && (imageId == null || imageId.equals(row.getImageId()))) return row;
        }
        fail("missing forecast for " + typeKey + " image=" + imageId);
        return null;
    }

    private void publishContinuousHistory() {
        idle.history.publish(new ObservedFrame(binding, 0L, 100L, Vec3d.ZERO,
                Map.of(sheep, new ObservedContact("sheep", Vec3d.of(6, 0, 0), false))));
        idle.history.publish(new ObservedFrame(binding, 4L, 104L, Vec3d.ZERO,
                Map.of(sheep, new ObservedContact("sheep", Vec3d.of(5.6, 0, 0), false))));
        idle.history.publish(new ObservedFrame(binding, 8L, 108L, Vec3d.ZERO,
                Map.of(sheep, new ObservedContact("sheep", Vec3d.of(5.2, 0, 0), false))));
    }
}