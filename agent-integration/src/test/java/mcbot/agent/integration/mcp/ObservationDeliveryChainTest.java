package mcbot.agent.integration.mcp;

import static org.junit.Assert.*;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.StructuredObservationPack;
import mcbot.agent.runtime.ObservationDeliveryRollback;
import mcbot.agent.runtime.StructuredObservationDelivery;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import mcbot.platform.api.entity.vision.VisionCapture;
import mcbot.platform.api.entity.vision.domain.VisionCaptureMark;
import org.junit.Test;

public class ObservationDeliveryChainTest {

    @Test
    public void highThreatStartupNeverStartsScreenshot() {
        var captures = new AtomicInteger();
        var vision = visionWithCounter(captures);
        var facts = snapshot(ThreatObservationMode.CURRENT_CONFIRMED);
        var executor = AgentToolExecutor.forVisionTests(vision, ObservationDeliveryRollback.NONE);
        executor.upgradeStructuredFacts(facts);
        assertNull(executor.takeImage("{\"r\":1}"));
        assertEquals(0, captures.get());
        assertNotNull(executor.structuredObservationPack());
        assertTrue(executor.structuredFirstDelivery());
    }

    @Test
    public void ordinaryImageRollbackStillStructuredWithoutCapture() {
        var captures = new AtomicInteger();
        var vision = visionWithCounter(captures);
        var executor = AgentToolExecutor.forVisionTests(vision, ObservationDeliveryRollback.ORDINARY_IMAGES);
        executor.upgradeStructuredFacts(snapshot(ThreatObservationMode.CURRENT_CONFIRMED));
        assertTrue(executor.structuredFirstDelivery());
        assertNull(executor.takeImage("{\"r\":1}"));
        assertEquals(0, captures.get());
        assertNotNull(executor.structuredObservationPack());
    }

    @Test
    public void residualVigilanceDoesNotTriggerStructuredFirst() {
        var snapshot = new ObservationFactProjection.Snapshot(3L, List.of(
                new ObservationFactProjection.Row(ThreatObservationMode.RESIDUAL_VIGILANCE, 3L, "minecraft:zombie",
                        null, null, 40, null, null, null, null, null, null)));
        assertFalse(ObservationDeliveryDecisions.structuredFirst(snapshot));
        var pack = StructuredObservationPackBridge.fromSnapshot(snapshot, null, false,
                StructuredObservationPackBridge.notAttached(null));
        assertEquals("RESIDUAL_VIGILANCE", pack.getThreats().get(0).getMode());
    }

    @Test
    public void lateIntentRecheckCarriesIntentServerTick() {
        var row = ObservationFactProjection.lateIntentRecheck(77L, mark("minecraft:husk", true));
        assertEquals(ThreatObservationMode.LATE_SERVER_INTENT_RECHECK, row.getMode());
        assertEquals(Long.valueOf(77L), row.getIntentServerTick());
        var snapshot = new ObservationFactProjection.Snapshot(10L, List.of(row));
        assertTrue(ObservationDeliveryDecisions.structuredFirst(snapshot));
    }

    @Test
    public void structuredWireCarriesDistinctObservationKeys() {
        var first = toolReceipt(packWithKey("frame-a"));
        var second = toolReceipt(packWithKey("frame-b"));
        var wire = StructuredObservationDelivery.wireCopy(List.of(first, second));
        assertTrue(wire.get(0).getContent().contains("frame-a"));
        assertTrue(wire.get(1).getContent().contains("frame-b"));
    }

    @Test
    public void ordinaryRollbackEnumDisablesImagesOnly() {
        assertTrue(ObservationDeliveryRollback.NONE.observationImagesEnabled());
        assertFalse(ObservationDeliveryRollback.ORDINARY_IMAGES.observationImagesEnabled());
        assertTrue(ObservationDeliveryRollback.ORDINARY_IMAGES.structuredWireEnabled());
        assertFalse(ObservationDeliveryRollback.FULL.structuredWireEnabled());
    }

    private static AgentVision visionWithCounter(AtomicInteger captures) {
        VisionCapture capture = param -> {
            captures.incrementAndGet();
            return new CompletableFuture<>();
        };
        return new AgentVision(Runnable::run, null, null, () -> 0L, capture, new IdleVision());
    }

    private static ObservationFactProjection.Snapshot snapshot(ThreatObservationMode mode) {
        return new ObservationFactProjection.Snapshot(5L, List.of(
                new ObservationFactProjection.Row(mode, 5L, "minecraft:husk", null,
                        90, null, true, false, false, null, null, null)));
    }

    private static ChatMessage toolReceipt(StructuredObservationPack pack) {
        var receipt = new ChatMessage();
        receipt.setRole("tool");
        receipt.setContent("{\"ok\":true}");
        StructuredObservationDelivery.pin(receipt, pack);
        return receipt;
    }

    private static StructuredObservationPack packWithKey(String key) {
        var image = StructuredObservationPackBridge.attachedReference(key);
        return StructuredObservationPackBridge.fromSnapshot(snapshot(ThreatObservationMode.CURRENT_CONFIRMED), null,
                true, image, null, null);
    }

    private static VisionCaptureMark mark(String type, boolean threat) {
        var capture = new VisionCaptureMark(1, null, type, 0, 0, null);
        capture.setThreat(threat);
        return capture;
    }

}