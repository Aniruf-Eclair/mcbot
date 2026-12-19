package mcbot.agent.integration.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.agent.runtime.domain.ToolImage;
import mcbot.aniruf.perception.survey.domain.PassiveFrame;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import mcbot.attention.information.domain.VisualSample;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionCaptureResult;
import org.junit.Test;

public class ObservationVisionDeliveryTest {

    @Test
    public void structuredFirstTakeImageDoesNotWaitOnOrdinaryCapture() {
        var association = new ObservationRequestVision();
        var pending = new CompletableFuture<>();
        association.noteOrdinaryCaptureStarted(pending, false);
        association.onStructuredFirstUpgrade();
        assertTrue(pending.isCancelled());
        assertEquals(1, association.preUpgradeCaptures());
        assertEquals(0, association.postUpgradeCaptures());
        assertEquals(0, association.postUpgradeWaits());
    }

    @Test
    public void sameFrameReferenceRequiresMatchingTick() throws Exception {
        var association = new ObservationRequestVision();
        var sample = new VisualSample(null, 42L, null, null, null, false, null, null, null, null);
        association.bindReference(sample, new ModelImage(png512x288(), "cap"));
        assertFalse(association.sameRequestSameFrame(41L));
        assertTrue(association.sameRequestSameFrame(42L));
        assertTrue(association.pollReference(42L, 10_000) != null);
        assertTrue(association.pollReference(41L, 10_000) == null);
    }

    @Test
    public void deliveryDecisionUsesTicketOneModesOnly() {
        var ordinary = ObservationFactProjection.fromPassive(null, null, null);
        assertFalse(ObservationDeliveryDecisions.structuredFirst(ordinary));
        var row = new ObservationFactProjection.Row(ThreatObservationMode.CURRENT_CONFIRMED, 1L, "minecraft:husk",
                null, 10, null, true, false, false, 3d, null, null);
        var snapshot = new ObservationFactProjection.Snapshot(1L, List.of(row));
        assertTrue(ObservationDeliveryDecisions.structuredFirst(snapshot));
    }

    private static byte[] png512x288() throws Exception {
        var png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(512, 288, BufferedImage.TYPE_INT_RGB), "png", png);
        return png.toByteArray();
    }

    @Test
    public void lateServerIntentDuringWaitCancelsWithoutAnotherCapture() throws Exception {
        var captures = new AtomicInteger();
        var gate = new CompletableFuture<VisionCaptureResult>();
        var idle = new IdleVision();
        var association = new ObservationRequestVision();
        var self = new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));
        var vision = new AgentVision(Runnable::run, null, null, () -> 4L, param -> {
            captures.incrementAndGet();
            return gate;
        }, idle);
        var sample = new VisualSample(self, 4L, VecCoords.of(0, 0, 0), 0f, 0f, false, null, null, null, null);
        var waiter = new Thread(() -> vision.render(sample, "{}", null, association, false, null, null), "late-intent");
        waiter.setDaemon(true);
        waiter.start();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (association.preUpgradeCaptures() == 0 && System.nanoTime() < deadline) {
            if (!waiter.isAlive()) break;
            Thread.sleep(5);
        }
        assertEquals(1, association.preUpgradeCaptures());
        var mob = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
        idle.accept(new PassiveFrame(self, 8L, 108L, VecCoords.of(0, 0, 0), List.of(new PassiveFrame.Contact(
                mob, "minecraft:husk", VecCoords.of(0, 0, 0), true, null, null,
                ThreatObservationMode.LATE_SERVER_INTENT_RECHECK))));
        waiter.join(TimeUnit.SECONDS.toMillis(1));
        assertFalse(waiter.isAlive());
        assertTrue(gate.isCancelled());
        assertEquals(1, captures.get());
        assertEquals(0, association.postUpgradeCaptures());
    }

    @Test
    public void upgradeAfterOrdinaryQueuedZeroPostUpgradeCapture() {
        var association = new ObservationRequestVision();
        CompletableFuture<ToolImage> queued = new CompletableFuture<>();
        association.noteOrdinaryCaptureStarted(queued, false);
        association.onStructuredFirstUpgrade();
        assertTrue(queued.isCancelled());
        assertEquals(0, association.postUpgradeCaptures());
    }
}