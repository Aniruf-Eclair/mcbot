package mcbot.agent.integration.mcp;

import static org.junit.Assert.*;

import java.util.List;
import mcbot.aniruf.perception.threat.ThreatObservation;
import mcbot.aniruf.perception.threat.domain.ThreatResult.Assessment;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import org.junit.Test;

public class StructuredObservationProjectionTest {

    @Test
    public void headerClocksStayDistinctWhenFixtureProvidesBoth() {
        var row = new ObservationFactProjection.Row(ThreatObservationMode.CURRENT_CONFIRMED, 900L, "minecraft:husk",
                "r1", 40, null, true, false, false, 3d, null, null, 8d,
                List.of(1d, 0d, 2d), List.of(0.1, 0d, 0d), 900L, "sampled", null, null);
        var snapshot = new ObservationFactProjection.Snapshot(900L, "minecraft:overworld", 800L, 900L, null,
                List.of(0d, 64d, 0d), 90d, 0d, List.of(-1d, 0d, 0d), List.of(row), null);
        var pack = StructuredObservationPackBridge.fromSnapshot(snapshot, null, true,
                StructuredObservationPackBridge.notAttached(null));
        assertEquals(Long.valueOf(800L), pack.getObservation().getServerSequenceTick());
        assertEquals(Long.valueOf(900L), pack.getObservation().getRenderClientWorldTick());
        assertNull(pack.getObservation().getIntentServerWorldTick());
    }

    @Test
    public void absentClocksRemainNullInPack() {
        var row = new ObservationFactProjection.Row(ThreatObservationMode.RESIDUAL_VIGILANCE, 5L, "minecraft:sheep",
                null, null, 12, false, null, null, null, null, null, null, null, null, null, null, null, null);
        var snapshot = new ObservationFactProjection.Snapshot(null, null, null, null, null, null, null, null, null,
                List.of(row), null);
        var pack = StructuredObservationPackBridge.fromSnapshot(snapshot, null, false,
                StructuredObservationPackBridge.notAttached(null));
        assertNull(pack.getObservation().getServerSequenceTick());
        assertNull(pack.getObservation().getRenderClientWorldTick());
    }

    @Test
    public void measuredGeometryCopiesOntoThreatRow() {
        var row = new ObservationFactProjection.Row(ThreatObservationMode.CURRENT_CONFIRMED, 42L, "minecraft:zombie",
                "z1", 55, null, true, true, false, 2d, null, null, 3.5d,
                List.of(-1d, -0.5d, 2d), List.of(0.05, 0d, -0.02), 42L, "sampled", 7, null);
        var snapshot = new ObservationFactProjection.Snapshot(42L, List.of(row));
        var pack = StructuredObservationPackBridge.fromSnapshot(snapshot, null, true,
                StructuredObservationPackBridge.notAttached(null));
        var threat = pack.getThreats().get(0);
        assertEquals(Integer.valueOf(7), threat.getImageId());
        assertEquals(3.5d, threat.getDistanceBlocks(), 0);
        assertEquals(List.of(-1d, -0.5d, 2d), threat.getDeltaFromEyeWorld());
        assertEquals(List.of(0.05, 0d, -0.02), threat.getRenderVelocityWorldBlocksPerClientTick());
        assertEquals(Long.valueOf(42L), threat.getVelocitySampleClientTick());
        assertEquals("sampled", threat.getVelocityQuality());
        assertEquals("CURRENT_CONFIRMED", threat.getMode());
    }

    @Test
    public void ordinaryAnimalsDoNotRequestStructuredFirst() {
        var snapshot = new ObservationFactProjection.Snapshot(10L, List.of());
        assertFalse(ObservationDeliveryDecisions.structuredFirst(snapshot));

        var sheep = new ObservationFactProjection.Row(ThreatObservationMode.RESIDUAL_VIGILANCE, 10L, "minecraft:cow", "c1",
                null, 8, false, null, null, null, null, null, null, null, null, null, null, null, null);
        snapshot = new ObservationFactProjection.Snapshot(10L, List.of(sheep));
        assertFalse(ObservationDeliveryDecisions.structuredFirst(snapshot));
    }

    @Test
    public void explicitUnknownWithCredibleClueStillStructuredFirst() {
        var row = new ObservationFactProjection.Row(ThreatObservationMode.UNKNOWN, 3L, "minecraft:zombie", "z1",
                null, null, null, true, null, null, null, null, 2d, null, null, null, null, null, null);
        var snapshot = new ObservationFactProjection.Snapshot(3L, List.of(row));
        assertTrue(ObservationDeliveryDecisions.structuredFirst(snapshot));
    }

    @Test
    public void assessmentWithUnknownReachStaysCurrentConfirmed() {
        var assessment = new Assessment(33, 40, 50, 60, null, true);
        var mode = ThreatObservation.classify(assessment, null, true);
        assertEquals(ThreatObservationMode.CURRENT_CONFIRMED, mode);
        assertFalse(ThreatObservation.currentAttack(ThreatObservationMode.RESIDUAL_VIGILANCE));
    }
}