package mcbot.attention.append;

import static mcbot.common.information.enums.MethodTag.*;
import static mcbot.common.information.enums.ParamTag.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import mcbot.attention.append.domain.AttentionResult;
import mcbot.attention.append.domain.AttentionResult.PreviousObservation;
import mcbot.attention.append.domain.ObservationMemory;
import mcbot.attention.append.enums.ObservationChannel;
import mcbot.attention.information.domain.Appearance;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.information.domain.VisionFrame;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.result.append.domain.ResultAppend;
import mcbot.common.result.append.enums.AppendPosition;
import org.slf4j.LoggerFactory;

/** Historical observations only. A newer visual sample revokes all previous threat indications. */
@RequiredArgsConstructor
public final class ObservationRecall {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(ObservationRecall.class);
    private final int maxGap;
    private final int capacity;
    private final Map<SubjectKey, ObservationMemory> recent = new LinkedHashMap<>();
    // Preserve the actual visual sample, even if a later proximity read updates the same target.
    private final Map<SubjectKey, ObservationMemory> threats = new LinkedHashMap<>();
    private long completion = -1;

    @InfoMethod({VISION, OBSERVATION})
    public void beginVision(@InfoParam(EVIDENCE) VisionFrame vision) {
        // A same-tick replay must not reissue a warning, even if proximity has advanced.
        threats.entrySet().removeIf(e -> !vision.getTick().equals(e.getValue().getTick())
                || !vision.getThreats().contains(e.getKey()));
    }

    @InfoMethod(OBSERVATION)
    public void remember(@InfoParam(SAMPLE_TICK) long tick, @InfoParam(SUBJECT) SubjectKey key,
            @InfoParam(EVIDENCE) Appearance appearance, @InfoParam(SOURCE) ObservationChannel channel,
            @InfoParam(THREAT) boolean threat) {
        boolean visual = channel != ObservationChannel.PROXIMITY;
        if (appearance == null) {
            if (visual) threats.remove(key);
            return;
        }
        var prior = recent.get(key);
        var sample = prior != null && prior.getTick() == tick && prior.getChannel() == channel
                ? prior : new ObservationMemory(tick, channel, appearance.getCategory(), appearance.getDistance());
        if (visual && threat) threats.putIfAbsent(key, sample);
        if (prior != null && (prior.getTick() > tick || prior.getTick() == tick && !visual)) return;
        recent.remove(key);
        recent.put(key, sample);
        while (recent.size() > capacity) recent.remove(recent.keySet().iterator().next());
    }

    @InfoMethod({MEMORY, ASSESSMENT})
    public void recall(@InfoParam(SAMPLE_TICK) long now, @InfoParam(TARGET) SubjectKey target,
            @InfoParam(SUMMARY) Consumer<ResultAppend> append) {
        if (now < completion || now < 0) return;
        completion = now;
        var previous = target != null ? recent.get(target) : threats.values().stream().findFirst().orElse(null);
        if (previous == null || (target == null ? previous.isSharedAsThreat() : previous.isSharedAsTarget())) return;
        long age = now - previous.getTick();
        if (age < 0 || age > maxGap) return;
        var result = new AttentionResult();
        var channel = previous.getChannel().getLabel();
        result.setPreviousObservation(new PreviousObservation(target != null ? "target" : "threat", channel, age,
                previous.getCategory().getType(), previous.getCategory().getDirection(), previous.getDistance(),
                target == null || threats.get(target) == previous ? true : null));
        publish(result, append);
        if (target == null) previous.setSharedAsThreat(true);
        else previous.setSharedAsTarget(true);
        LOG.info("attention_append tick={} reason={} channel={} age_ticks={}",
                now, target == null ? "prior_threat" : "prior_target", channel, age);
    }

    @InfoMethod(ASSESSMENT)
    public static void publish(@InfoParam(SUMMARY) AttentionResult result, @InfoParam(SUMMARY) Consumer<ResultAppend> append) {
        append.accept(new ResultAppend(result, "attention", "summary", AppendPosition.AFTER, 0, false, false));
    }
}
