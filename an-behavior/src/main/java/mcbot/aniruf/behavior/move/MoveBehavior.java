package mcbot.aniruf.behavior.move;

import static mcbot.aniruf.behavior.move.constant.MoveLimits.*;
import static mcbot.aniruf.behavior.move.enums.MoveOutcome.*;
import static mcbot.aniruf.behavior.move.enums.MoveStage.*;
import static mcbot.aniruf.behavior.move.enums.MoveStopReason.TIMEOUT;
import static mcbot.aniruf.behavior.runtime.enums.BehaviorResidency.QUEUED;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.behavior.move.domain.MoveAccess;
import mcbot.aniruf.behavior.move.domain.MoveParam;
import mcbot.aniruf.behavior.move.domain.MoveResult;
import mcbot.aniruf.behavior.move.domain.MoveTicket;
import mcbot.aniruf.behavior.move.domain.MoveToParam;
import mcbot.aniruf.behavior.move.domain.WalkParam;
import mcbot.aniruf.behavior.move.enums.MoveOutcome;
import mcbot.aniruf.behavior.move.enums.MoveStopReason;
import mcbot.aniruf.behavior.runtime.BehaviorJob;
import mcbot.aniruf.behavior.runtime.BehaviorRuntime;
import mcbot.aniruf.behavior.runtime.domain.BehaviorSubmitParam;
import mcbot.aniruf.behavior.runtime.domain.BehaviorTickParam;
import mcbot.aniruf.behavior.runtime.enums.BehaviorTickStatus;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.aniruf.navigation.route.domain.RouteParam;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.perception.scene.SceneReferenceLiveCheck;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.common.exception.McbotExceptions;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.motion.scheduler.AnirufActionScheduler;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRead;
import mcbot.task.scheduler.TaskQueue;
import org.slf4j.LoggerFactory;
import org.springframework.lang.Nullable;

/** Movement orchestration: goals, routes, execution, and ticket completion. */
public final class MoveBehavior {
    private static final System.Logger LOG = System.getLogger(MoveBehavior.class.getName());

    @RequiredArgsConstructor
    private static final class MoveSpec {
        @InfoParam({ParamTag.TARGET, ParamTag.POSITION})
        private final Vec3d target;
        private final MoveResources resources;
        @InfoParam(ParamTag.GOAL)
        private final MoveGoal goal;
        @InfoParam(ParamTag.DIRECTION)
        private final Double heading;
        @InfoParam(ParamTag.DISTANCE)
        private final Double distance;
        @InfoParam(ParamTag.CONSTRAINT)
        private final boolean publicRequest;
    }

    private static final class PendingMove {
        private final MoveSpec spec;
        @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
        private final AnirufRef owner;
        private final long submitted;
        private MoveTrace trace;
        @InfoParam(ParamTag.EVIDENCE)
        private final MoveFacts facts;
        @InfoParam(ParamTag.RESULT)
        private final CompletableFuture<MoveResult> reply = new CompletableFuture<>();
        private WalkRun walk;
        private MoveRun moveTo;

        private PendingMove(MoveSpec spec, AnirufRef owner, long submitted, MoveFacts facts) {
            this.spec = spec;
            this.owner = owner;
            this.submitted = submitted;
            this.facts = facts;
        }
    }

    private final class MoveJob implements BehaviorJob {
        private final PendingMove move;
        private long taskId;
        private MovementRun runner;
        private boolean dispatched;
        @InfoParam(ParamTag.RESULT)
        private MoveOutcome terminalOutcome;

        private MoveJob(PendingMove move) { this.move = move; }

        private void bind(long id) { this.taskId = id; }

        @Override public long lastProgressTick() { return move.facts.progressTick(); }

        @Override public BehaviorTickStatus tick(BehaviorTickParam context, AnirufActionScheduler actions) {
            taskId = context.getTaskId();
            var bindingAtTick = runtime.binding();
            if (bindingAtTick == null || runtime.liveBinding() != bindingAtTick) {
                return BehaviorTickStatus.RUNNING;
            }
            if (!dispatched) {
                move.trace.dispatch(context.getRun());
                move.facts.stage(START);
                var spec = move.spec;
                long owner = context.getOwner();
                if (spec.heading != null) {
                    if (move.walk == null) {
                        move.walk = new WalkRun(spec.heading, spec.distance, WalkTargets.direction(spec.heading),
                                actions, owner, spec.resources, move.facts);
                    }
                    runner = move.walk;
                } else {
                    if (move.moveTo == null) {
                        move.moveTo = new MoveRun(spec.target, plan, prefetchPlan, actions, owner, spec.resources,
                                move.trace, move.facts, spec.goal, spec.publicRequest);
                    }
                    runner = move.moveTo;
                }
                dispatched = true;
                active = runner;
                activeId = taskId;
            }
            MoveOutcome outcome;
            try {
                var body = entities.read(bindingAtTick.entity());
                if (runtime.liveBinding() != bindingAtTick) {
                    return BehaviorTickStatus.RUNNING;
                }
                if (WalkTargets.matches(bindingAtTick, body)) {
                    move.facts.sampleContact(body, context.getRuntimeTick());
                    outcome = runner.tick(body);
                } else {
                    outcome = INSUFFICIENT_DATA;
                }
            } catch (RuntimeException failure) {
                McbotExceptions.log(LOG, "Move execution failed", failure);
                outcome = FAILED;
            }
            if (outcome == null) return BehaviorTickStatus.RUNNING;
            releaseRunner();
            terminalOutcome = outcome;
            return MoveFacts.succeeded(outcome) ? BehaviorTickStatus.SUCCEEDED : BehaviorTickStatus.BLOCKED;
        }

        @Override public void afterQueueSuccess() { finish(move, terminalOutcome); }

        @Override public void afterQueueBlocked() {
            if (terminalOutcome != null) finish(move, terminalOutcome);
        }

        @Override public void onYielded() {
            releaseRunner();
            dispatched = false;
            if (!move.spec.publicRequest) {
                move.walk = null;
                move.moveTo = null;
            }
        }

        @Override public void onTimeout() { end(CANCELLED, TIMEOUT); }

        @Override public void onCancelled() { end(CANCELLED, MoveStopReason.CANCELLED); }

        @Override public void onUnbound() { finish(move, UNBOUND); }

        @Override public void onBindingChanged() { finish(move, BINDING_CHANGED); }

        @Override public void onClosed() { finish(move, CLOSED); }

        private void end(MoveOutcome legacy, MoveStopReason reason) {
            if (move.spec.publicRequest) {
                if (Long.valueOf(taskId).equals(activeId)) {
                    var bindingAtTick = runtime.binding();
                    if (bindingAtTick != null) {
                        try {
                            var body = entities.read(bindingAtTick.entity());
                            if (WalkTargets.matches(bindingAtTick, body)) {
                                move.spec.resources.observe(body, move.facts);
                            }
                        } catch (RuntimeException failure) {
                            McbotExceptions.log(LOG, "Movement stopped without a final pose", failure);
                        }
                    }
                }
                move.facts.reason(reason);
            }
            releaseRunner();
            finish(move, move.spec.publicRequest ? INTERRUPTED : legacy);
        }
    }

    private final BehaviorRuntime runtime;
    private final EntityRead entities;
    private final Function<RouteParam, CompletableFuture<RouteResult>> plan;
    private final Function<RouteParam, CompletableFuture<RouteResult>> prefetchPlan;
    private final @Nullable MoveAccess access;
    private final @Nullable SceneReferenceResolver references;
    private final @Nullable LongSupplier serverTick;
    private final Consumer<String> diagnostics;
    private final Map<Long, PendingMove> pending = new LinkedHashMap<>();
    @InfoParam(ParamTag.STATUS)
    private MovementRun active;
    @InfoParam(ParamTag.IDENTITY)
    private Long activeId;

    public MoveBehavior(BehaviorRuntime runtime, EntityRead entities, AnirufQueryQueue queries,
            AnirufQuery<RouteParam, RouteResult> route, @Nullable MoveAccess access,
            @Nullable SceneReferenceResolver references, LongSupplier serverTick) {
        this(runtime, entities, queries, route, route, access, references, serverTick,
                LoggerFactory.getLogger(MoveTrace.class)::info);
    }

    public MoveBehavior(BehaviorRuntime runtime, EntityRead entities, AnirufQueryQueue queries,
            AnirufQuery<RouteParam, RouteResult> planRoute, AnirufQuery<RouteParam, RouteResult> prefetchRoute,
            @Nullable MoveAccess access, @Nullable SceneReferenceResolver references,
            @Nullable LongSupplier serverTick, Consumer<String> diagnostics) {
        this.runtime = runtime;
        this.entities = entities;
        this.plan = param -> queries.submit(planRoute, param);
        this.prefetchPlan = param -> queries.submit(prefetchRoute, param);
        this.access = access;
        this.references = references;
        this.serverTick = serverTick;
        this.diagnostics = diagnostics;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.TASK, MethodTag.INTENTION})
    public MoveTicket move(@InfoParam(ParamTag.GOAL) MoveParam param) {
        var binding = runtime.refreshAndReadBinding();
        var target = param == null ? null : param.getTarget();
        if (runtime.isClosed()) return rejected(CLOSED, target, null);
        if (binding == null) return rejected(UNBOUND, target, null);
        if (target == null || !binding.dimensionKey().equals(param.getDimension())
                || !Double.isFinite(target.x()) || !Double.isFinite(target.y()) || !Double.isFinite(target.z())) {
            return rejected(INVALID_TARGET, target, null);
        }
        if (!MoveResources.valid(param)) return rejected(INVALID_POLICY, target, null);
        if (param.getPolicy() != null && access == null) return rejected(INSUFFICIENT_DATA, target, null);
        var resources = new MoveResources(param, access, binding);
        var priority = param.isPreempt() ? TaskQueue.Priority.FIRST : TaskQueue.Priority.NORMAL;
        return enqueue(binding, new MoveSpec(target, resources, null, null, null, false), priority, null);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.TASK, MethodTag.INTENTION})
    public MoveTicket moveTo(@InfoParam(ParamTag.GOAL) MoveToParam param) {
        return moveTo(param, null);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.TASK, MethodTag.INTENTION})
    public MoveTicket moveTo(@InfoParam(ParamTag.GOAL) MoveToParam param,
            @InfoParam({ParamTag.SOURCE, ParamTag.IDENTITY}) UUID player) {
        if (!WalkTargets.valid(param)) return rejected(INVALID_TARGET, null, null);
        var binding = runtime.refreshAndReadBinding();
        if (runtime.isClosed()) return rejected(CLOSED, null, null);
        if (binding == null) return rejected(UNBOUND, null, null);
        if (access == null) return rejected(INSUFFICIENT_DATA, null, null);
        var self = binding;
        Vec3d target = param.getX() == null ? null : new Vec3d(param.getX(), param.getY(), param.getZ());
        if (target == null && param.getDirection() != null && param.getDistance() != null) {
            try {
                var body = entities.read(self.entity());
                if (!WalkTargets.matches(self, body)) return rejected(INSUFFICIENT_DATA, null, param.getDistance());
                var view = body.view().orElse(null);
                if (view == null || !Float.isFinite(view.yaw())) {
                    return rejected(INSUFFICIENT_DATA, null, param.getDistance());
                }
                var feet = new MoveResources(new MoveParam(self.dimensionKey(), null), access, self).feet(body);
                var step = WalkTargets.direction(view.yaw(), param.getDirection()).scale(param.getDistance());
                target = feet.add(step);
            } catch (RuntimeException failure) {
                McbotExceptions.log(LOG, "Directional move target unavailable", failure);
                return rejected(INSUFFICIENT_DATA, null, param.getDistance());
            }
        }
        var reference = param.getReferenceId();
        boolean sender = SENDER_REFERENCE.equals(reference);
        if (sender && (player == null || self.uuid().equals(player))) return rejected(REFERENCE_INVALID, null, null);
        var resources = new MoveResources(access, self, sender ? player : null);
        MoveGoal goal = null;
        if (sender) {
            target = resources.playerFeet();
            if (target == null) return rejected(REFERENCE_INVALID, null, null);
        } else if (reference != null) {
            if (references == null || serverTick == null) return rejected(INSUFFICIENT_DATA, null, null);
            double radius = param.getRadius() == null ? DEFAULT_REFERENCE_RADIUS : param.getRadius();
            goal = new MoveGoal(null, null, radius, reference, resources, entities, references, sceneLiveCheck(),
                    serverTick);
        } else if (target == null) {
            try {
                var body = entities.read(self.entity());
                if (!WalkTargets.matches(self, body)) return rejected(INSUFFICIENT_DATA, null, null);
                var origin = resources.feet(body);
                if (!Double.isFinite(origin.x()) || !Double.isFinite(origin.y()) || !Double.isFinite(origin.z())) {
                    return rejected(INSUFFICIENT_DATA, null, null);
                }
                var view = body.view().orElse(null);
                var direction = param.getDirection();
                if (direction != null && (view == null || !Float.isFinite(view.yaw()))) {
                    return rejected(INSUFFICIENT_DATA, null, null);
                }
                double radius = param.getRadius() == null ? DEFAULT_EXPLORE_RADIUS : param.getRadius();
                goal = new MoveGoal(origin, direction == null ? null : WalkTargets.direction(view.yaw(), direction),
                        radius, null, resources, entities, references, sceneLiveCheck(), serverTick);
            } catch (RuntimeException failure) {
                McbotExceptions.log(LOG, "Exploration pose unavailable", failure);
                return rejected(INSUFFICIENT_DATA, null, null);
            }
        }
        if (self != runtime.refreshAndReadBinding()) return rejected(BINDING_CHANGED, target, null);
        return enqueue(self, new MoveSpec(target, resources, goal, null, param.getDistance(), true),
                TaskQueue.Priority.NORMAL, (long) MOVE_TIMEOUT_TICKS);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.TASK, MethodTag.INTENTION})
    public MoveTicket walk(@InfoParam(ParamTag.GOAL) WalkParam param) {
        if (!WalkTargets.valid(param)) return rejected(INVALID_TARGET, null, null);
        var binding = runtime.refreshAndReadBinding();
        double distance = param.getDistance();
        if (runtime.isClosed()) return rejected(CLOSED, null, distance);
        if (binding == null) return rejected(UNBOUND, null, distance);
        if (access == null) return rejected(INSUFFICIENT_DATA, null, distance);
        var self = binding;
        double heading;
        try {
            var body = entities.read(self.entity());
            if (!WalkTargets.matches(self, body)) return rejected(INSUFFICIENT_DATA, null, distance);
            var view = body.view().orElse(null);
            if (view == null || !Float.isFinite(view.yaw())) return rejected(INSUFFICIENT_DATA, null, distance);
            heading = WalkTargets.heading(view.yaw(), param.getAngle());
        } catch (RuntimeException failure) {
            McbotExceptions.log(LOG, "Walk heading unavailable", failure);
            return rejected(INSUFFICIENT_DATA, null, distance);
        }
        if (self != runtime.refreshAndReadBinding()) return rejected(BINDING_CHANGED, null, distance);
        var resources = new MoveResources(new MoveParam(self.dimensionKey(), null), access, self);
        return enqueue(self, new MoveSpec(null, resources, null, heading, distance, true), TaskQueue.Priority.NORMAL,
                (long) MOVE_TIMEOUT_TICKS);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    public boolean cancel(@InfoParam(ParamTag.IDENTITY) Long id) {
        if (id == null || !pending.containsKey(id)) return false;
        return runtime.cancel(id);
    }

    private MoveTicket enqueue(AnirufRef binding, MoveSpec spec, TaskQueue.Priority priority,
            @Nullable Long timeoutTicks) {
        long submitted = runtime.currentTick();
        var facts = new MoveFacts(spec.distance, spec.heading == null ? null : WalkTargets.direction(spec.heading));
        var move = new PendingMove(spec, binding, submitted, facts);
        var job = new MoveJob(move);
        var result = runtime.submit(job, new BehaviorSubmitParam(Set.of("movement"), priority, QUEUED, timeoutTicks));
        if (!Boolean.TRUE.equals(result.getAccepted())) {
            return rejected(BINDING_CHANGED, spec.target, spec.distance);
        }
        long id = result.getTaskId();
        job.bind(id);
        move.trace = new MoveTrace(diagnostics, id, spec.target, submitted, facts);
        pending.put(id, move);
        return new MoveTicket(id, move.reply.minimalCompletionStage(), facts::progressTick);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    private MoveTicket rejected(@InfoParam(ParamTag.REASON) MoveOutcome reason,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) Vec3d target,
            @InfoParam(ParamTag.DISTANCE) Double distance) {
        var facts = new MoveFacts(distance, null);
        new MoveTrace(diagnostics, null, target, runtime.currentTick(), facts).finish(reason, runtime.currentTick());
        return new MoveTicket(null, CompletableFuture.completedStage(facts.result(reason)), facts::progressTick);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    private void finish(PendingMove move, MoveOutcome outcome) {
        pending.entrySet().removeIf(entry -> entry.getValue() == move);
        move.trace.finish(outcome, runtime.currentTick());
        var result = move.facts.result(outcome);
        if (outcome == PARTIAL && move.spec.target != null) {
            result.setOriginalTarget(move.spec.target);
            result.setRemainingDistance(move.spec.target.distanceTo(result.getFinalFeet()));
        }
        if (move.spec.publicRequest && MoveFacts.succeeded(outcome) && serverTick != null) {
            try {
                long now = serverTick.getAsLong();
                if (now >= 0 && move.owner != null && move.owner == runtime.liveBinding()) {
                    result.setBinding(move.owner);
                    result.setSampleTick(now);
                }
            } catch (RuntimeException unavailable) {
                // A missing optional clock must never strand an otherwise complete movement.
            }
        }
        move.reply.complete(result);
    }

    private void releaseRunner() {
        if (active != null) active.close();
        active = null;
        activeId = null;
    }

    private SceneReferenceLiveCheck sceneLiveCheck() {
        return new SceneReferenceLiveCheck(references, entities, access.getBlocks());
    }
}