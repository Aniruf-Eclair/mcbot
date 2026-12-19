package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.runtime.enums.BehaviorResidency.OPPORTUNISTIC;
import static mcbot.aniruf.behavior.runtime.enums.BehaviorResidency.QUEUED;
import static mcbot.aniruf.behavior.runtime.enums.BehaviorTickStatus.BLOCKED;
import static mcbot.aniruf.behavior.runtime.enums.BehaviorTickStatus.RUNNING;
import static mcbot.aniruf.behavior.runtime.enums.BehaviorTickStatus.SUCCEEDED;
import static mcbot.task.scheduler.TaskOrigin.BEHAVIOR;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.behavior.runtime.domain.BehaviorSubmitParam;
import mcbot.aniruf.behavior.runtime.domain.BehaviorSubmitResult;
import mcbot.aniruf.behavior.runtime.domain.BehaviorTickParam;
import mcbot.aniruf.behavior.runtime.enums.BehaviorResidency;
import mcbot.aniruf.behavior.runtime.enums.BehaviorTickStatus;
import mcbot.aniruf.motion.scheduler.AnirufActionScheduler;
import mcbot.aniruf.motion.scheduler.AnirufSchedulerTickDriver;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.platform.api.aniruf.driver.AnirufTickSink;
import mcbot.task.scheduler.SessionTaskCoordinator;
import mcbot.task.scheduler.TaskEnqueueAttributes;
import mcbot.task.scheduler.TaskQueue;
import mcbot.task.spec.TaskHandler;
import mcbot.task.spec.TaskSnapshot;
import mcbot.task.spec.TaskSpec;
import mcbot.task.spec.TaskStatus;
import org.springframework.lang.Nullable;

/** Session-bound task coordinator and per-frame action arbitration for behavior jobs. */
public final class BehaviorRuntime implements AutoCloseable {
    @RequiredArgsConstructor
    private static final class BehaviorTaskSpec implements TaskSpec {
        private final Set<String> resources;
        @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
        @Override public Integer total() { return 1; }
        @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
        @Override public Set<String> resources() { return resources; }
    }

  private final class JobHandle implements BehaviorJobHandle {
        private final long id;
        JobHandle(long id) { this.id = id; }
        @Override public void succeed() { finishOpportunistic(id, true); }
        @Override public void fail() { finishOpportunistic(id, false); }
    }

    @RequiredArgsConstructor
    private static final class ActiveJob {
        private final BehaviorJob job;
        private final BehaviorResidency residency;
        private final long submittedTick;
        @Nullable
        private final Long timeoutTicks;
        private final AnirufRef owner;
    }

    private final AnirufSession session;
    private final SessionTaskCoordinator tasks;
    private final boolean ownTasks;
    private final TaskQueue queue;
    private final Map<Long, ActiveJob> active = new LinkedHashMap<>();
    private final AnirufActionScheduler actions;
    private final AnirufSchedulerTickDriver motion;
    private final AnirufTickDriver driver = this::drive;
    @InfoParam(ParamTag.REFERENCE)
    private AnirufRef binding;
    @InfoParam(ParamTag.TIMESTAMP)
    private long tick;
    private boolean closed;

  public static List<TaskHandler<?>> taskHandlers(AtomicReference<BehaviorRuntime> host) {
        return List.of(new TaskHandler<BehaviorTaskSpec>() {
            @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
            @Override public Class<BehaviorTaskSpec> specType() { return BehaviorTaskSpec.class; }
            @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
            @Override public void interrupt(String session,
                    @InfoParam(ParamTag.EVIDENCE) TaskSnapshot task) {
                var runtime = host.get();
                if (runtime != null) runtime.yieldJob(task.id());
            }
        });
    }

    public BehaviorRuntime(AnirufSession session) {
        this(session, new AnirufActionScheduler());
    }

    /** Other session producers can offer to the same frame before this driver runs. */
    public BehaviorRuntime(AnirufSession session, AnirufActionScheduler actions) {
        this(session, actions, null);
    }

    /** Uses {@code tasks} without taking ownership; the holder closes a privately owned coordinator. */
    public BehaviorRuntime(AnirufSession session, AnirufActionScheduler actions, SessionTaskCoordinator tasks) {
        this.session = session;
        this.actions = actions;
        this.motion = new AnirufSchedulerTickDriver(actions);
        if (tasks == null) {
            var host = new AtomicReference<BehaviorRuntime>();
            this.tasks = new SessionTaskCoordinator(taskHandlers(host));
            this.ownTasks = true;
            this.queue = this.tasks.queue(BEHAVIOR);
            host.set(this);
        } else {
            this.tasks = tasks;
            this.ownTasks = false;
            this.queue = tasks.queue(BEHAVIOR);
        }
    }

    public AnirufActionScheduler actions() { return actions; }

    public boolean isClosed() { return closed; }

    public long currentTick() { return tick; }

    @InfoMethod({MethodTag.TASK, MethodTag.STATE})
    public @Nullable AnirufRef binding() { return binding; }

    @InfoMethod({MethodTag.TASK, MethodTag.STATE})
    public @Nullable AnirufRef liveBinding() {
        return session.bound().orElse(null);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.STATE})
    public @Nullable AnirufRef refreshAndReadBinding() {
        if (!closed) refreshBinding();
        return binding;
    }

    @InfoMethod({MethodTag.TASK, MethodTag.STATE})
    public boolean ownsControl(@InfoParam(ParamTag.REFERENCE) AnirufRef expected) {
        return !closed && session.bound().orElse(null) == expected && session.tickDriver() == driver;
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public BehaviorSubmitResult submit(@InfoParam(ParamTag.TARGET) BehaviorJob job,
            @InfoParam(ParamTag.CONSTRAINT) BehaviorSubmitParam param) {
        if (!closed) refreshBinding();
        if (closed || binding == null) {
            return new BehaviorSubmitResult(false, null, binding, null, null);
        }
        if (param.getResidency() == OPPORTUNISTIC) {
            if (!active.isEmpty()) return new BehaviorSubmitResult(false, null, binding, null, null);
            var currentDriver = session.tickDriver();
            if (currentDriver != AnirufTickDrivers.noOp() && currentDriver != driver) {
                return new BehaviorSubmitResult(false, null, binding, null, null);
            }
        }
        if (param.getResidency() == QUEUED) supersedeOpportunistic();
        var spec = new BehaviorTaskSpec(param.getResources());
        var created = tasks.create(BEHAVIOR, spec, param.getPriority(), TaskEnqueueAttributes.of(BEHAVIOR));
        var owner = binding;
        active.put(created.id(), new ActiveJob(job, param.getResidency(), tick, param.getTimeoutTicks(), owner));
        if (active.size() == 1 && session.tickDriver() == AnirufTickDrivers.noOp()) {
            session.setTickDriver(driver);
        }
        return new BehaviorSubmitResult(true, created.id(), owner, tick, new JobHandle(created.id()));
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    public boolean cancel(@InfoParam(ParamTag.IDENTITY) Long taskId) {
        if (taskId == null) return false;
        var flight = active.get(taskId);
        if (flight == null) return false;
        cancelJob(taskId, flight, true);
        return true;
    }

    /** Call immediately before AnirufSession.tick(), including ticks without a bound body. */
    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    public void beforeTick() {
        if (closed) return;
        tick++;
        refreshBinding();
        for (long id : List.copyOf(active.keySet())) {
            var flight = active.get(id);
            if (flight == null) continue;
            if (flight.residency == QUEUED && flight.timeoutTicks != null
                    && tick - Math.max(flight.submittedTick, flight.job.lastProgressTick()) >= flight.timeoutTicks) {
                cancelJob(id, flight, false);
                flight.job.onTimeout();
            }
        }
        for (long id : List.copyOf(active.keySet())) {
            var flight = active.get(id);
            if (flight != null && flight.residency == OPPORTUNISTIC && lostOpportunisticControl()) {
                cancelJob(id, flight, false);
                flight.job.onControlLost();
            }
        }
        if (active.isEmpty()) {
            detach();
            return;
        }
        var current = session.tickDriver();
        if (current == driver) return;
        queue.yieldRunning(task -> true);
        if (current == AnirufTickDrivers.noOp()) session.setTickDriver(driver);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    private void drive(
            @InfoParam(ParamTag.REFERENCE) AnirufRef self,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime, AnirufTickSink sink) {
        if (closed || self != binding || self != session.bound().orElse(null) || session.tickDriver() != driver) return;
        tasks.beginTick();
        var progressed = new ArrayList<BehaviorTickParam>();
        tasks.scheduler(BEHAVIOR).tick(false, task -> true, snapshot -> advance(snapshot, worldTime, progressed));
        motion.tick(self, worldTime, sink);
        for (var context : progressed) {
            var flight = active.get(context.getTaskId());
            if (flight != null) flight.job.afterArbitration(context);
        }
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    private void advance(@InfoParam(ParamTag.EVIDENCE) TaskSnapshot task,
            @InfoParam(ParamTag.TIMESTAMP) long worldTime, List<BehaviorTickParam> progressed) {
        var flight = active.get(task.id());
        if (flight == null) return;
        var bindingAtTick = binding;
        if (bindingAtTick == null) return;
        var context = new BehaviorTickParam(task.id(), tasks.ownerFor(BEHAVIOR, task.id()), task.run(),
                bindingAtTick, tick, worldTime);
        var status = flight.job.tick(context, actions);
        if (liveBinding() != bindingAtTick) {
            refreshBinding();
            return;
        }
        if (status == null || status == RUNNING) {
            progressed.add(context);
            return;
        }
        progressed.add(context);
        if (status == SUCCEEDED) {
            queue.progress(task.id(), task.run(), 1);
            flight.job.afterQueueSuccess();
        } else if (status == BLOCKED) {
            queue.end(task.id(), TaskStatus.BLOCKED);
            flight.job.afterQueueBlocked();
        }
        removeJob(task.id(), false);
    }

    private void yieldJob(long id) {
        var flight = active.get(id);
        if (flight != null && flight.residency == QUEUED) flight.job.onYielded();
    }

    private void finishOpportunistic(long id, boolean success) {
        var flight = active.get(id);
        if (flight == null) return;
        actions.withdraw(tasks.ownerFor(BEHAVIOR, id));
        if (success) queue.progress(id, queue.get(id).run(), 1);
        else queue.end(id, TaskStatus.CANCELLED);
        removeJob(id, false);
    }

    private void cancelJob(long id, ActiveJob flight, boolean notify) {
        // Leave active before the queue yield, so onYielded cannot drop the final pose.
        active.remove(id);
        queue.end(id, TaskStatus.CANCELLED);
        queue.delete(id);
        if (active.isEmpty()) detach();
        if (notify) flight.job.onCancelled();
    }

    private void removeJob(long id, boolean notifyClosed) {
        queue.delete(id);
        var flight = active.remove(id);
        if (active.isEmpty()) detach();
        if (notifyClosed && flight != null) flight.job.onClosed();
    }

    private void supersedeOpportunistic() {
        for (long id : List.copyOf(active.keySet())) {
            var flight = active.get(id);
            if (flight != null && flight.residency == OPPORTUNISTIC) {
                cancelJob(id, flight, false);
                flight.job.onSuperseded();
            }
        }
    }

    private boolean lostOpportunisticControl() {
        var current = session.tickDriver();
        if (current == driver) return false;
        if (current != AnirufTickDrivers.noOp()) return true;
        for (long id : active.keySet()) {
            if (queue.running(id).isPresent()) return true;
        }
        return false;
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    private void refreshBinding() {
        var current = session.bound().orElse(null);
        if (current == binding) return;
        binding = current;
        var snapshot = List.copyOf(active.values());
        for (var task : queue.cancelAll()) queue.delete(task.id());
        detach();
        var ids = List.copyOf(active.keySet());
        for (long id : ids) active.remove(id);
        for (var flight : snapshot) {
            if (current == null) flight.job.onUnbound();
            else flight.job.onBindingChanged();
        }
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    private void detach() {
        if (session.tickDriver() == driver) session.setTickDriver(AnirufTickDrivers.noOp());
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        binding = null;
        for (var task : queue.cancelAll()) queue.delete(task.id());
        detach();
        var snapshot = List.copyOf(active.values());
        active.clear();
        for (var flight : snapshot) flight.job.onClosed();
    }
}