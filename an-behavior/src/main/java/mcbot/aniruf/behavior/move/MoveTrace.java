package mcbot.aniruf.behavior.move;

import static mcbot.aniruf.behavior.move.constant.MoveLimits.MAX_LOGGED_SEGMENTS;

import java.util.List;
import java.util.StringJoiner;
import java.util.function.Consumer;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.behavior.move.enums.MoveOutcome;
import mcbot.aniruf.behavior.move.enums.MoveStopReason;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.navigation.route.domain.RouteStep;

/** One ticket across pauses and replans. Only the first and latest valid feet are retained. */
@RequiredArgsConstructor
public final class MoveTrace {
    private final Consumer<String> log;
    @InfoParam(ParamTag.IDENTITY)
    private final Long taskId;
    @InfoParam({ParamTag.TARGET, ParamTag.POSITION})
    private final Vec3d target;
    @InfoParam(ParamTag.TIMESTAMP)
    private final long submitted;
    @InfoParam(ParamTag.EVIDENCE)
    private final MoveFacts facts;
    private long run;
    @InfoParam(ParamTag.QUANTITY)
    private int plans, replans;

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public void dispatch(long run) {
        this.run = run;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.MEMORY})
    void planning() {
        plans++;
        write(() -> "plan attempt=" + plans + " run=" + run + " target=" + point(target) + " from=" + point(facts.last));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    void route(@InfoParam(ParamTag.RESULT) RouteResult result) {
        write(() -> "route attempt=" + plans + " " + summary(result));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.TERRAIN, MethodTag.PREDICTION})
    void blocked(@InfoParam(ParamTag.OBSTRUCTION) MoveStopReason reason, @InfoParam(ParamTag.CURRENT) int segment,
            @InfoParam(ParamTag.TRAJECTORY) RouteStep step, @InfoParam(ParamTag.DESTINATION) Vec3d destination,
            @InfoParam(ParamTag.EVIDENCE) MoveLiveScene terrain) {
        write(() -> "blocked attempt=" + plans + " reason=" + reason + " segment=" + segment
                + " feet=" + point(facts.last) + " destination=" + point(destination)
                + (step == null ? "" : " step=" + step.getMovement() + "@" + point(step.getFrom()) + ">" + point(step.getTo()))
                + (terrain.predictedEnd == null || reason == MoveStopReason.LEFT_LINE ? ""
                        : " coast_end=" + point(terrain.coastEnd) + " input_end=" + point(terrain.inputEnd)
                        + " predicted_end=" + point(terrain.predictedEnd))
                + (reason != MoveStopReason.NO_SUPPORT ? ""
                        : " gap_at=" + point(terrain.supportGap) + " failed_end=" + point(terrain.failedEnd)));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    void replan(@InfoParam(ParamTag.REASON) MoveOutcome reason, @InfoParam(ParamTag.CURRENT) int segment,
            @InfoParam(ParamTag.QUANTITY) int consecutive) {
        replans++;
        write(() -> "replan attempt=" + plans + " reason=" + reason + " segment=" + segment + " feet=" + point(facts.last)
                + (consecutive == 0 ? "" : " obstruction=" + facts.stopReason(reason) + " consecutive_replans=" + consecutive));
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public void finish(@InfoParam(ParamTag.RESULT) MoveOutcome outcome, @InfoParam(ParamTag.TIMESTAMP) long tick) {
        if (taskId == null) {
            write(() -> "rejected outcome=" + outcome + " target=" + point(target));
            return;
        }
        write(() -> "end outcome=" + outcome + " target=" + point(target) + " start=" + point(facts.first)
                + " last_feet=" + point(facts.last) + " net_blocks=" + (facts.first == null ? "-" : facts.first.distanceTo(facts.last))
                + " observations=" + facts.observations + " elapsed_ticks=" + (tick - submitted)
                + (MoveFacts.succeeded(outcome) ? "" : " stop_reason=" + facts.stopReason(outcome))
                + " plans=" + plans + " replans=" + replans);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.MEMORY})
    private void write(Supplier<String> event) {
        if (log == null) return;
        try {
            log.accept("walk task_id=" + (taskId == null ? "-" : taskId) + " event=" + event.get());
        } catch (RuntimeException ignored) {
            // A broken diagnostic sink must never change movement or strand a ticket.
        }
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static String point(@InfoParam(ParamTag.POSITION) Vec3d p) {
        return p == null ? "-" : p.x() + "," + p.y() + "," + p.z();
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static String summary(@InfoParam(ParamTag.RESULT) RouteResult result) {
        var sample = result.getSampling();
        Long firstTick = sample == null ? null : sample.getFirstTick();
        String span = firstTick == null || sample.getLastTick() == null
                ? "-" : Long.toString(sample.getLastTick() - firstTick + 1);
        var path = result.getSimplified();
        var blocked = new StringJoiner(",").setEmptyValue("-");
        if (result.getBlocked() != null) {
            result.getBlocked().stream().map(String::valueOf).sorted().forEach(blocked::add);
        }
        return "status=" + result.getStatus() + " blocked=" + blocked
                + " cost=" + (result.getCost() == null ? "-" : result.getCost()) + " expanded=" + result.getExpanded()
                + " cells=" + (sample == null ? "-" : sample.getCells())
                + " unknown_cells=" + (sample == null ? "-" : sample.getUnknownCells())
                + " first_tick=" + (firstTick == null ? "-" : firstTick)
                + " sample_span_ticks=" + span + " segments=" + (path == null ? "-" : path.size())
                + " actions=" + actions(path);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static String actions(@InfoParam(ParamTag.TRAJECTORY) List<RouteStep> path) {
        if (path == null || path.isEmpty()) return "-";
        var out = new StringJoiner(">");
        for (int i = 0; i < Math.min(MAX_LOGGED_SEGMENTS, path.size()); i++) {
            var step = path.get(i);
            out.add(step == null ? "-" : step.getMovement() + "@" + point(step.getTo()));
        }
        if (path.size() > MAX_LOGGED_SEGMENTS) out.add("...");
        return out.toString();
    }
}
