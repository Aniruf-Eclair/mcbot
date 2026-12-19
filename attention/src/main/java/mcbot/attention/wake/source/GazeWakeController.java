package mcbot.attention.wake.source;

import static mcbot.common.information.enums.InfoUnit.TICK;
import static mcbot.common.information.enums.MethodTag.EVENT;
import static mcbot.common.information.enums.MethodTag.SOUND;
import static mcbot.common.information.enums.MethodTag.VISION;
import static mcbot.common.information.enums.ParamTag.*;

import mcbot.attention.exception.AttentionException;
import mcbot.attention.wake.WakeSink;
import mcbot.attention.wake.annotation.Wake;
import mcbot.attention.wake.domain.WakeSignal;
import mcbot.attention.wake.enums.WakePriority;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;

/**
 * Voice of the gaze-onset wake source. The annotated method stays a thin edge: it converts one already
 * observed onset fact into a detached {@link WakeSignal} and hands it to the sink.
 */
public final class GazeWakeController {
    public static final String SOURCE_ID = "attention.gaze.onset";

    private final WakeSink sink;

    public GazeWakeController(WakeSink sink) {
        if (sink == null) {
            throw new AttentionException("wake.invalid_sink", "Wake sink is null");
        }
        this.sink = sink;
    }

    @Wake(id = SOURCE_ID, priority = WakePriority.NORMAL, cooldownTicks = 20, ttlTicks = 40)
    @InfoMethod({VISION, SOUND, EVENT})
    public void gazeOnset(
            @InfoParam(value = SAMPLE_TICK, unit = TICK) long serverTick,
            @InfoParam(DIMENSION) String dimensionKey,
            @InfoParam({SUBJECT, REFERENCE}) String subject,
            @InfoParam(REFERENCE) String eventId,
            @InfoParam(REASON) String reason,
            @InfoParam(value = DEADLINE, unit = TICK) long expiresTick,
            @InfoParam(EVIDENCE) String evidence) {
        var signal = new WakeSignal();
        signal.setSourceId(SOURCE_ID);
        signal.setServerTick(serverTick);
        signal.setBindingGeneration(0);
        signal.setDimensionKey(dimensionKey);
        signal.setSubject(subject);
        signal.setTaskId(null);
        signal.setEventId(eventId);
        signal.setReason(reason);
        signal.setExpiresTick(expiresTick);
        signal.setPriority(WakePriority.NORMAL);
        signal.setEvidence(evidence);
        sink.emit(signal);
    }
}
