package mcbot.aniruf.perception.survey;

import static mcbot.aniruf.perception.survey.constant.SurveyLimits.SCAN_NANOS;

import java.util.function.BooleanSupplier;
import lombok.extern.slf4j.Slf4j;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.visible.domain.VisibleResult;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.vision.domain.VisionSliceResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Server-thread totals. Count discarded work too. Never log observations or one line per ray. */
@Slf4j
final class SurveyTiming {
    private final long submitted = System.nanoTime();
    private long tickNanos, maxTickNanos, idleNanos, fieldNanos, panoramaNanos, detailNanos, workerNanos;
    private int ticks, idleSlices, idleRays, maxFront;
    @InfoParam(ParamTag.QUANTITY)
    private int front, entities, panorama, details;
    @InfoParam(ParamTag.QUANTITY)
    int restarts;

    /** A single deadline per frame, even when the queue advances many independent surveys. */
    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    static BooleanSupplier budget(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
        long deadline = frame.read(Long.class, SurveyTiming.class, () -> System.nanoTime() + SCAN_NANOS);
        return () -> System.nanoTime() - deadline < 0;
    }

    void end(long start, boolean idle) {
        long nanos = System.nanoTime() - start;
        if (idle) {
            idleSlices++;
            idleNanos += nanos;
        } else {
            ticks++;
            tickNanos += nanos;
            maxTickNanos = Math.max(maxTickNanos, nanos);
        }
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void field(long start, @InfoParam(ParamTag.EVIDENCE) VisionSliceResult slice, boolean idle) {
        fieldNanos += System.nanoTime() - start;
        if (slice == null) return;
        front += slice.getBlockRays();
        entities += slice.getEntityRays();
        maxFront = Math.max(maxFront, slice.getBlockRays());
        if (idle) idleRays += slice.getBlockRays() + slice.getEntityRays();
    }

    void panorama(long start, int count, boolean idle) {
        panoramaNanos += System.nanoTime() - start;
        panorama += count;
        if (idle) idleRays += count;
    }

    void details(long start, int count) {
        detailNanos += System.nanoTime() - start;
        details += count;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void collect(@InfoParam(ParamTag.EVIDENCE) SurveyLandmarks analysis) {
        workerNanos += analysis.getWorkerNanos();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void report(@InfoParam(ParamTag.RESULT) PerceptionResult result, @InfoParam(ParamTag.EVIDENCE) VisibleResult sight,
            @InfoParam(ParamTag.REASON) String partial, boolean sliced,
            @InfoParam(ParamTag.EVIDENCE) SurveyLandmarks.Read landmarks, @InfoParam(ParamTag.TRUNCATED) boolean nearbyCut) {
        if (!log.isInfoEnabled()) return;
        var view = sight == null ? null : sight.getObservation();
        var senses = result.getSenses();
        log.info("perception.visible sliced={} totalUs={} ticks={} tickUs={} maxTickUs={} idleSlices={} idleUs={} "
                        + "idleRays={} fieldUs={} entityRays={} entityHits={} frontRays={} maxFront={} blockHits={} "
                        + "panoramaUs={} panoramaRays={} detailUs={} details={} workerUs={} restarts={} "
                        + "beHits={} beSelected={} beInspected={} beValid={} beFront={} beSummary={} "
                        + "truncated={} partial={} entityCut={} entityCap={} blockCap={} landmarkCut={} nearbyCut={} "
                        + "peripheral={} intuition={} motion={} sensesCut={}",
                sliced, (System.nanoTime() - submitted) / 1000, ticks, tickNanos / 1000, maxTickNanos / 1000,
                idleSlices, idleNanos / 1000, idleRays, fieldNanos / 1000, sliced ? entities : -1,
                view == null ? 0 : view.entityHits().size(), sliced ? front : -1, sliced ? maxFront : -1,
                view == null ? 0 : view.blockHits().size(),
                panoramaNanos / 1000, panorama, detailNanos / 1000, details, workerNanos / 1000, restarts,
                landmarks == null ? 0 : landmarks.getBeHits(), landmarks == null ? 0 : landmarks.getBeSelected(),
                landmarks == null ? 0 : landmarks.getBeInspected(), landmarks == null ? 0 : landmarks.getBeValid(),
                landmarks == null ? 0 : landmarks.getBeFront(), landmarks == null ? 0 : landmarks.getBeSummary(),
                result.isTruncated(), partial == null ? "none" : partial, sight != null && sight.isEntityRaysTruncated(),
                sight != null && sight.isEntityLimitReached(), sight != null && sight.isBlockLimitReached(),
                landmarks != null && landmarks.isTruncated(), nearbyCut,
                senses == null ? 0 : senses.getPeripheral().size(), senses == null ? 0 : senses.getIntuition().size(),
                senses == null ? 0 : senses.getMotion().size(), senses != null && senses.isPartial());
    }
}
