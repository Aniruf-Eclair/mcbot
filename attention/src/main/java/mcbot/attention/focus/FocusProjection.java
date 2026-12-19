package mcbot.attention.focus;

import static mcbot.attention.algorithm.enums.FocusPriority.*;
import static mcbot.common.information.enums.ParamTag.EVIDENCE;
import static mcbot.common.information.enums.ParamTag.PRIORITY;
import static mcbot.common.information.enums.ParamTag.RESULT;
import static mcbot.common.information.enums.ParamTag.SUMMARY;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map;
import mcbot.attention.algorithm.RepeatHistory;
import mcbot.attention.append.ObservationRecall;
import mcbot.attention.append.domain.AttentionResult;
import mcbot.attention.append.enums.ObservationChannel;
import mcbot.attention.information.TaggedDisplay;
import mcbot.attention.information.domain.Appearance;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import org.slf4j.LoggerFactory;

/** One list channel, retaining at most the previous bounded set of rows. */
final class FocusProjection {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(FocusProjection.class);
    private final RepeatHistory<SubjectKey, Appearance> history;

    private final ObservationChannel channel;

    FocusProjection(int maxGap, ObservationChannel channel) {
        history = new RepeatHistory<>(maxGap);
        this.channel = channel;
    }

    @InfoMethod(MethodTag.ASSESSMENT)
    List<Integer> project(@InfoParam(RESULT) Object result, Field list, @InfoParam(EVIDENCE) List<SubjectKey> keys,
            @InfoParam(PRIORITY) List<Integer> order, FocusOrder ranker, @InfoParam(SUMMARY) AttentionResult note,
            ObservationRecall recall, boolean replay) throws IllegalAccessException {
        boolean visual = channel != ObservationChannel.PROXIMITY;
        var rows = (List<?>) list.get(result);
        var stable = new HashMap<SubjectKey, Appearance>();
        for (int i = 0; i < keys.size(); i++) {
            var key = keys.get(i);
            if (key == null) continue;
            var movement = ranker.getMotion().get(key);
            var priority = ranker.priority(key);
            var appearance = TaggedDisplay.appearance(rows.get(i), movement == null ? null : movement.getPoint(),
                    priority == THREAT);
            recall.remember(ranker.getTick(), key, appearance, channel, priority == THREAT);
            if (appearance != null && appearance.getCategory().getDirection() != null
                    && priority != THREAT && priority != INTENT && !ranker.getVigilance().containsKey(key)
                    && (movement == null || movement.getStreak() == 0)) {
                stable.put(key, appearance);
            }
        }
        var hidden = coveredRepeats(keys, order, ranker, stable);
        var kept = new ArrayList<Integer>();
        var threats = new ArrayList<Integer>();
        var intent = new ArrayList<Integer>();
        var approach = new ArrayList<Integer>();
        var discoveries = new ArrayList<Integer>();
        var changes = new ArrayList<Integer>();
        for (int i = 0; i < keys.size(); i++) {
            int index = order.isEmpty() ? i : order.get(i);
            var key = keys.get(index);
            if (key == null) {
                kept.add(index);
                continue;
            }
            if (hidden.contains(key)) continue;
            var priority = ranker.priority(key);
            kept.add(index);
            // Shared subjects report motion and explicit intent once, in the proximity column.
            if (!visual || !ranker.getMotion().containsKey(key)) {
                if (priority == INTENT) intent.add(kept.size());
                if (priority == APPROACH || priority == REPEATED_APPROACH) approach.add(kept.size());
            }
            if (!visual) continue;
            switch (ranker.getVisual().getOrDefault(key, ORIGINAL)) {
                case THREAT -> threats.add(kept.size());
                case FIRST_SEEN -> discoveries.add(kept.size());
                case BLOCK_CHANGE -> changes.add(kept.size());
                default -> {}
            }
        }
        int omitted = keys.size() - kept.size();
        if (omitted == 0 && threats.isEmpty() && discoveries.isEmpty() && changes.isEmpty()
                && intent.isEmpty() && approach.isEmpty()) return order;
        var column = new AttentionResult.Column(omitted > 0 ? omitted : null, ranks(threats),
                ranks(intent), ranks(approach), ranks(discoveries), ranks(changes));
        if (!visual) note.setProximity(column);
        else if (channel == ObservationChannel.VISION_BLOCK) note.setVisionBlocks(column);
        else note.setVisionEntities(column);
        if (!replay) {
            LOG.info("attention_append tick={} reason=summary channel={} hidden_repeats={} threats={} intent={} approach={} first_seen={} block_change={}",
                    ranker.getTick(), channel.getLabel(), omitted, threats.size(), intent.size(), approach.size(), discoveries.size(), changes.size());
        }
        return omitted > 0 ? List.copyOf(kept) : order;
    }

    /** Protected and changing rows never substitute for a stable ordinary representative. */
    @InfoMethod(MethodTag.ASSESSMENT)
    private Set<SubjectKey> coveredRepeats(@InfoParam(EVIDENCE) List<SubjectKey> keys,
            @InfoParam(PRIORITY) List<Integer> order, FocusOrder ranker,
            @InfoParam(EVIDENCE) Map<SubjectKey, Appearance> stable) {
        var repeated = history.redundant(ranker.getTick(), stable);
        if (repeated.size() < 2) return Set.of();
        var represented = new HashSet<Appearance.Category>();
        var candidates = new ArrayList<SubjectKey>();
        for (int i = 0; i < keys.size(); i++) {
            var key = keys.get(order.isEmpty() ? i : order.get(i));
            if (key == null || !repeated.contains(key) || ranker.priority(key) != ORIGINAL) continue;
            if (!represented.add(stable.get(key).getCategory())) candidates.add(key);
        }
        // Drop from the end of the ranked list, leaving at least half of the original rows.
        int from = Math.max(0, candidates.size() - keys.size() / 2);
        return Set.copyOf(candidates.subList(from, candidates.size()));
    }

    private static List<Integer> ranks(List<Integer> values) {
        return values.isEmpty() ? null : List.copyOf(values);
    }
}
