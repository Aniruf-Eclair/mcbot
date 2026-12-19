package mcbot.agent.integration.mcp;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.Getter;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.attention.information.domain.VisualSample;
import mcbot.platform.api.entity.vision.domain.VisionCaptureResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/**
 * Same-request observation association: reference PNG slot, ordinary capture counters,
 * and upgrade cancellation without post-upgrade waits.
 */
final class ObservationRequestVision {
    @Getter private Long observationTick;
    private String observationKey;
    private ModelImage referenceImage;
    private VisualSample referenceSample;
    private volatile CompletableFuture<?> ordinaryCapture;
    private VisionCaptureResult completedCapture;
    private final AtomicInteger preUpgradeCaptures = new AtomicInteger();
    private final AtomicInteger postUpgradeCaptures = new AtomicInteger();
    private final AtomicInteger postUpgradeWaits = new AtomicInteger();

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void clear() {
        observationTick = null;
        observationKey = null;
        referenceImage = null;
        referenceSample = null;
        cancelOrdinary();
        completedCapture = null;
        preUpgradeCaptures.set(0);
        postUpgradeCaptures.set(0);
        postUpgradeWaits.set(0);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void bindReference(@InfoParam(ParamTag.EVIDENCE) VisualSample sample,
            @InfoParam(ParamTag.RESULT) ModelImage image) {
        if (sample == null || image == null) return;
        observationTick = sample.getTick();
        observationKey = observationTick + "-512x288";
        referenceSample = sample;
        referenceImage = image;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    boolean sameRequestSameFrame(@InfoParam(ParamTag.SAMPLE_TICK) Long tick) {
        return observationTick != null && observationTick.equals(tick);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    ModelImage pollReference(@InfoParam(ParamTag.SAMPLE_TICK) Long tick, int tokenBudget) {
        if (referenceImage == null || !sameRequestSameFrame(tick)) return null;
        if (tokenBudget < mcbot.agent.provider.ModelImages.minimumTokens()) return null;
        if (mcbot.agent.provider.ModelImages.estimateTokens(referenceImage) > tokenBudget) return null;
        return referenceImage;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void noteOrdinaryCaptureStarted(@InfoParam(ParamTag.EVIDENCE) CompletableFuture<?> pending,
            @InfoParam(ParamTag.STATUS) boolean structuredFirst) {
        ordinaryCapture = pending;
        if (structuredFirst) postUpgradeCaptures.incrementAndGet();
        else preUpgradeCaptures.incrementAndGet();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void onStructuredFirstUpgrade() {
        cancelOrdinary();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    void noteCaptureCompleted(@InfoParam(ParamTag.EVIDENCE) VisionCaptureResult frame) {
        if (frame != null && frame.getThreatGameTime() != null) completedCapture = frame;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    List<ObservationFactProjection.Row> consumeLateServerIntentRows() {
        if (completedCapture == null || completedCapture.getMarks() == null
                || completedCapture.getThreatGameTime() == null) {
            return List.of();
        }
        long intentTick = completedCapture.getThreatGameTime();
        var rows = new ArrayList<ObservationFactProjection.Row>();
        for (var mark : completedCapture.getMarks()) {
            if (mark == null || !Boolean.TRUE.equals(mark.getThreat())) continue;
            rows.add(ObservationFactProjection.lateIntentRecheck(intentTick, mark));
        }
        completedCapture = null;
        return List.copyOf(rows);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    VisionCaptureResult awaitOrdinaryCapture(@InfoParam(ParamTag.EVIDENCE) CompletableFuture<VisionCaptureResult> pending,
            @InfoParam(ParamTag.STATUS) boolean structuredFirst) {
        if (structuredFirst) {
            onStructuredFirstUpgrade();
            return null;
        }
        noteOrdinaryWait(false);
        if (pending == null || pending.isCancelled()) return null;
        try {
            return pending.get(550, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (CancellationException cancelled) {
            return null;
        } catch (TimeoutException | ExecutionException unavailable) {
            return null;
        }
        return null;
    }

    private void cancelOrdinary() {
        if (ordinaryCapture != null) {
            ordinaryCapture.cancel(true);
            ordinaryCapture = null;
        }
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void noteOrdinaryWait(@InfoParam(ParamTag.STATUS) boolean structuredFirst) {
        if (structuredFirst) postUpgradeWaits.incrementAndGet();
    }

    int preUpgradeCaptures() { return preUpgradeCaptures.get(); }

    int postUpgradeCaptures() { return postUpgradeCaptures.get(); }

    int postUpgradeWaits() { return postUpgradeWaits.get(); }

    VisualSample referenceSample() { return referenceSample; }

    String observationKey() { return observationKey; }
}