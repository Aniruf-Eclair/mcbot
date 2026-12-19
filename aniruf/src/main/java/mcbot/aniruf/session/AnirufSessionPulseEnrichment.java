package mcbot.aniruf.session;

import java.util.List;
import java.util.function.Supplier;
import mcbot.common.domain.VecCoords;
import mcbot.aniruf.motion.session.MotionSessionPulseEnrichment;
import mcbot.aniruf.motion.session.domain.IdleGazeFeedbackResult;
import mcbot.aniruf.motion.session.domain.IdleGazeTickParam;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.activity.AnirufActivityReader;
import mcbot.platform.api.aniruf.control.AnirufControlState;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import mcbot.platform.api.entity.EntityView;

/**
 * Stable aniruf entry for forge tick commit; delegates pulse enrichment to {@link MotionSessionPulseEnrichment}.
 */
public final class AnirufSessionPulseEnrichment {

    private final MotionSessionPulseEnrichment delegate = new MotionSessionPulseEnrichment();

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public void reset() {
        delegate.reset();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public void enrich(
            @InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime,
            AnirufTickSinkCollector collector,
            @InfoParam(ParamTag.STATUS) AnirufControlState control,
            @InfoParam({ParamTag.ORIENTATION, ParamTag.EVIDENCE}) EntityView entityView,
            AnirufActivityReader activityReader) {
        delegate.enrich(ref, worldTime, collector, control, entityView, activityReader);
    }

    /** A null sampler disables idle gaze, including any turn already under way. */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public void enrich(
            @InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime,
            AnirufTickSinkCollector collector,
            @InfoParam(ParamTag.STATUS) AnirufControlState control,
            @InfoParam({ParamTag.ORIENTATION, ParamTag.EVIDENCE}) EntityView entityView,
            AnirufActivityReader activityReader,
            Supplier<VecCoords> idlePlayerSample) {
        delegate.enrich(ref, worldTime, collector, control, entityView, activityReader, idlePlayerSample);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public void enrich(
            @InfoParam(ParamTag.REFERENCE) AnirufRef ref,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime,
            @InfoParam(ParamTag.GOAL) AnirufTickSinkCollector collector,
            @InfoParam(ParamTag.STATUS) AnirufControlState control,
            @InfoParam({ParamTag.ORIENTATION, ParamTag.EVIDENCE}) EntityView entityView,
            @InfoParam(ParamTag.STATUS) AnirufActivityReader activityReader,
            @InfoParam(ParamTag.TARGET) Supplier<VecCoords> idlePlayerSample,
            @InfoParam(ParamTag.GOAL) IdleGazeTickParam idleTick) {
        delegate.enrich(ref, worldTime, collector, control, entityView, activityReader, idlePlayerSample, idleTick);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    public List<IdleGazeFeedbackResult> takeIdleGazeFeedback(
            @InfoParam(ParamTag.REFERENCE) AnirufTickSinkCollector committedCollector) {
        return delegate.takeIdleGazeFeedback(committedCollector);
    }
}
