package mcbot.attention.focus;

import static mcbot.attention.algorithm.enums.FocusPriority.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import mcbot.attention.algorithm.enums.FocusPriority;
import mcbot.attention.algorithm.spatial.domain.Approach;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import org.slf4j.LoggerFactory;

/** One sample time. Stable sort over confirmed slots, leaving every unconfirmed row in place. */
@Getter
@RequiredArgsConstructor
final class FocusOrder {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(FocusOrder.class);
    private static final int HABITUATED = 3;

    @InfoParam(ParamTag.SAMPLE_TICK)
    private final long tick;
    @InfoParam(ParamTag.TARGET)
    private final SubjectKey intent;
    @InfoParam(ParamTag.PRIORITY)
    private final Map<SubjectKey, FocusPriority> visual;
    @InfoParam(ParamTag.EVIDENCE)
    private final Map<SubjectKey, Approach> motion;
    @InfoParam(ParamTag.RISK)
    private final Map<SubjectKey, Integer> risk;
    @InfoParam(ParamTag.PRIORITY)
    private final Map<SubjectKey, Integer> vigilance;

    @InfoMethod(MethodTag.ASSESSMENT)
    FocusPriority priority(@InfoParam(ParamTag.SUBJECT) SubjectKey key) {
        var seen = visual.getOrDefault(key, ORIGINAL);
        if (seen == THREAT) return THREAT;
        if (key.equals(intent)) return INTENT;
        if (seen != ORIGINAL) return seen;
        var movement = motion.get(key);
        if (movement == null) return ORIGINAL;
        return switch (movement.getStreak()) {
            case 1 -> APPROACH;
            case 2 -> REPEATED_APPROACH;
            default -> ORIGINAL;
        };
    }

    @InfoMethod(MethodTag.ASSESSMENT)
    List<Integer> rank(@InfoParam(ParamTag.EVIDENCE) List<SubjectKey> rows, boolean replay, boolean vision) {
        var indices = new ArrayList<Integer>(rows.size());
        var priorities = new FocusPriority[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            var key = rows.get(i);
            if (key == null) continue;
            priorities[i] = priority(key);
            indices.add(i);
        }
        // A residual hint breaks ties only. It never changes a row's current evidence or priority class.
        indices.sort(Comparator.comparingInt((Integer i) -> priorities[i].getScore())
                .thenComparingInt(i -> vigilance.getOrDefault(rows.get(i), 0)).reversed());
        // Preserve the producer's threat slot for a missing/invalid score. Ties stay stable.
        if (risk.size() > 1) {
            var scored = new ArrayList<Integer>();
            for (var i : indices) {
                if (priorities[i] == THREAT && risk.containsKey(rows.get(i))) scored.add(i);
            }
            scored.sort(Comparator.comparingInt((Integer i) -> risk.get(rows.get(i))).reversed());
            int cursor = 0;
            for (int i = 0; i < indices.size(); i++) {
                int source = indices.get(i);
                if (priorities[source] == THREAT && risk.containsKey(rows.get(source))) {
                    indices.set(i, scored.get(cursor++));
                }
            }
        }
        var order = new ArrayList<Integer>(rows.size());
        int next = 0;
        boolean changed = false;
        var logged = EnumSet.noneOf(FocusPriority.class);
        boolean habituated = false;
        boolean observerOnly = false;
        boolean vigilanceLogged = false;
        for (int i = 0; i < rows.size(); i++) {
            int source = rows.get(i) == null ? i : indices.get(next++);
            order.add(source);
            changed |= source != i;
            if (replay || priorities[source] == null) continue;
            var key = rows.get(source);
            var channel = !vision ? "proximity" : key.getCell() == null ? "vision_entity" : "vision_block";
            var priority = priorities[source];
            if (!vigilanceLogged && source > i && vigilance.containsKey(key)) {
                LOG.info("attention_order tick={} reason=vigilance channel={} rank={}->{} vigilance={}",
                        tick, channel, source + 1, i + 1, vigilance.get(key));
                vigilanceLogged = true;
            }
            if (priority.getScore() >= FIRST_SEEN.getScore()) {
                if (!logged.add(priority)) continue;
                LOG.info("attention_order tick={} reason={} channel={} rank={}->{} risk={}",
                        tick, priority.getReason(), channel, source + 1, i + 1, risk.get(key));
                continue;
            }
            var movement = motion.get(key);
            if (movement == null) continue;
            if (source > i && logged.add(APPROACH)) {
                LOG.info("attention_order tick={} reason=approach channel={} rank={}->{} closing={} target_share={} streak={}",
                        tick, channel, source + 1, i + 1, rounded(movement.getClosing()),
                        rounded(movement.getTargetShare()), movement.getStreak());
            } else if (movement.getStreak() == HABITUATED && !habituated) {
                LOG.info("attention_order tick={} reason=habituated channel={} original_rank={} streak={}",
                        tick, channel, source + 1, HABITUATED);
                habituated = true;
            } else if (movement.getClosing() > 0 && movement.getVelocity().lengthSquared() == 0 && !observerOnly) {
                LOG.debug("attention_order tick={} reason=self channel={} original_rank={} closing={} target_share=0",
                        tick, channel, source + 1, rounded(movement.getClosing()));
                observerOnly = true;
            }
        }
        return changed ? List.copyOf(order) : List.of();
    }

    private static double rounded(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
