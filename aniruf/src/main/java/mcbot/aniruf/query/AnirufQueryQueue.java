package mcbot.aniruf.query;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import mcbot.aniruf.exception.AnirufException;
import mcbot.aniruf.exception.QueryBudgetException;
import mcbot.aniruf.query.constant.QueryLimits;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.exception.McbotExceptions;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.server.ServerIdleListener;
import mcbot.platform.api.server.ServerIdleWindow;
import mcbot.task.scheduler.SessionTaskCoordinator;
import mcbot.task.scheduler.TaskOrigin;
import mcbot.task.scheduler.TaskQueue;
import mcbot.task.spec.TaskHandler;
import mcbot.task.spec.TaskSnapshot;
import mcbot.task.spec.TaskSpec;
import mcbot.task.spec.TaskStatus;

/**
 * One per session. The binding supplier reads a thread-safe handle, never the live world.
 * Each bind must publish a fresh handle even when reusing a UUID. Tick on the server thread,
 * also after unbinding. Futures complete on this thread, so use async continuations for heavy work.
 */
public final class AnirufQueryQueue implements AutoCloseable, ServerIdleListener {
    private static final class QuerySpec implements TaskSpec {
        @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
        @Override public Integer total() { return 1; }
        @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
        @Override public Set<String> resources() { return Set.of(); }
    }

    private static final class Request<R extends AnirufResult> {
        @InfoParam(ParamTag.RESULT)
        final CompletableFuture<R> reply = new CompletableFuture<>();
        @InfoParam(ParamTag.REFERENCE)
        final AnirufRef binding;
        @InfoParam(ParamTag.DEADLINE)
        final long deadline;
        final QuerySampler<R> sampler;
        FutureTask<R> worker;
        long run;

        Request(@InfoParam(ParamTag.REFERENCE) AnirufRef binding,
                @InfoParam(ParamTag.DEADLINE) long deadline, QuerySampler<R> sampler) {
            this.binding = binding;
            this.deadline = deadline;
            this.sampler = sampler;
        }
    }

    private final SessionTaskCoordinator coordinator;
    private final boolean ownCoordinator;
    private final TaskQueue tasks;
    @InfoParam(ParamTag.COLLECTION)
    private final Map<Long, Request<?>> requests = new HashMap<>();
    private final Supplier<Optional<AnirufRef>> binding;
    private final ThreadPoolExecutor workers;
    private final LongSupplier clock;
    private final long timeoutNanos;
    @InfoParam(ParamTag.CONSTRAINT)
    private final int budget;
    @InfoParam(ParamTag.TIMESTAMP)
    private Long lastTick;
    @InfoParam(ParamTag.REFERENCE)
    private AnirufRef lastBinding;
    private QueryPrefetch background;
    private boolean idleOffered;
    private int first;
    private boolean closed;

    public static List<TaskHandler<?>> taskHandlers() {
        return List.of((TaskHandler<QuerySpec>) () -> QuerySpec.class);
    }

    public AnirufQueryQueue(Supplier<Optional<AnirufRef>> binding) {
        this(binding, QueryLimits.WORKERS, QueryLimits.WAITING, QueryLimits.UNITS_PER_TICK,
                QueryLimits.TIMEOUT, System::nanoTime);
    }

    public AnirufQueryQueue(Supplier<Optional<AnirufRef>> binding, QueryPrefetch background) {
        this(binding);
        this.background = AnirufException.required(background, "background");
    }

    public AnirufQueryQueue(Supplier<Optional<AnirufRef>> binding, SessionTaskCoordinator coordinator) {
        this(binding, QueryLimits.WORKERS, QueryLimits.WAITING, QueryLimits.UNITS_PER_TICK,
                QueryLimits.TIMEOUT, System::nanoTime, coordinator);
    }

    public AnirufQueryQueue(Supplier<Optional<AnirufRef>> binding, QueryPrefetch background,
            SessionTaskCoordinator coordinator) {
        this(binding, QueryLimits.WORKERS, QueryLimits.WAITING, QueryLimits.UNITS_PER_TICK,
                QueryLimits.TIMEOUT, System::nanoTime, coordinator);
        this.background = AnirufException.required(background, "background");
    }

    AnirufQueryQueue(Supplier<Optional<AnirufRef>> binding, int threads, int waiting, int budget,
            Duration timeout, LongSupplier clock) {
        this(binding, threads, waiting, budget, timeout, clock, null);
    }

    AnirufQueryQueue(Supplier<Optional<AnirufRef>> binding, int threads, int waiting, int budget,
            Duration timeout, LongSupplier clock, SessionTaskCoordinator shared) {
        this.binding = AnirufException.required(binding, "binding");
        this.clock = clock;
        this.budget = budget;
        this.timeoutNanos = timeout.toNanos();
        if (shared == null) {
            this.coordinator = new SessionTaskCoordinator(taskHandlers());
            this.ownCoordinator = true;
        } else {
            this.coordinator = shared;
            this.ownCoordinator = false;
        }
        this.tasks = coordinator.queue(TaskOrigin.QUERY);
        this.workers = new ThreadPoolExecutor(threads, threads, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(waiting), runnable -> {
                    var thread = new Thread(runnable, "aniruf-query");
                    thread.setDaemon(true);
                    return thread;
                });
    }

    /** Cancellation removes the queued task and interrupts any in-flight calculation. */
    @InfoMethod({MethodTag.OBSERVATION, MethodTag.INTENTION})
    public <P extends AnirufParam, R extends AnirufResult> CompletableFuture<R> submit(
            AnirufQuery<P, R> query, @InfoParam(ParamTag.CONSTRAINT) P param) {
        try {
            var self = binding.get().orElseThrow(() -> AnirufException.invalidState("No bound companion"));
            var sampler = AnirufException.required(query.prepare(AnirufException.required(param, "param")), "sampler");
            synchronized (this) {
                if (closed) throw AnirufException.invalidState("Query queue is closed");
                if (requests.size() >= QueryLimits.PENDING) throw new RejectedExecutionException("Too many queries");
                var request = new Request<>(self, clock.getAsLong() + timeoutNanos, sampler);
                long id = coordinator.create(TaskOrigin.QUERY, new QuerySpec()).id();
                requests.put(id, request);
                request.reply.whenComplete((ignored, failure) -> remove(id, TaskStatus.CANCELLED));
                return request.reply;
            }
        } catch (RuntimeException failure) {
            return CompletableFuture.failedFuture(failure);
        }
    }

    /** Start, sample, and collect completed calculations without waiting on the worker pool. */
    @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
    public synchronized void tick(@InfoParam(ParamTag.TIMESTAMP) long tick) {
        if (closed) return;
        var self = binding.get().orElse(null);
        if (lastTick != null && lastTick == tick && lastBinding == self) return;
        if (lastBinding != self && background != null) background.reset();
        idleOffered = false;
        lastTick = tick;
        lastBinding = self;
        if (requests.isEmpty()) return;

        var frame = new QueryFrame(self, tick, budget, null);
        var running = new ArrayList<TaskSnapshot>(requests.size());
        var scheduler = coordinator.scheduler(TaskOrigin.QUERY);
        scheduler.beginTick();
        scheduler.tick(false, row -> true, running::add);
        int count = running.size();
        for (int i = 0; i < count; i++) {
            var row = running.get((first + i) % count);
            var request = requests.get(row.id());
            if (request != null) advance(row, request, frame);
        }
        // Rotate the first slice so repeated large scans cannot starve later requests.
        first = count == 0 ? 0 : (first + 1) % count;
    }

    /** No scheduling, completion, or worker waits between ticks. The normal tick owns all three. */
    @InfoMethod({MethodTag.OBSERVATION, MethodTag.EVENT})
    @Override public synchronized void onIdle(@InfoParam(ParamTag.CONSTRAINT) ServerIdleWindow window) {
        if (closed || idleOffered || lastTick == null || lastTick != window.tick()
                || lastBinding == null || lastBinding != binding.get().orElse(null) || !window.hasTime()) return;
        idleOffered = true;
        var frame = new QueryFrame(lastBinding, lastTick, budget, window);
        if (!frame.begin(budget)) return;
        try {
            for (var request : requests.values()) {
                frame.checkTime();
                if (request.binding == lastBinding && request.run != 0 && request.worker == null
                        && !request.reply.isDone() && clock.getAsLong() - request.deadline < 0) {
                    request.sampler.prefetch(frame);
                }
            }
            if (background != null) {
                frame.checkTime();
                background.prefetch(frame);
            }
        } catch (QueryBudgetException exhausted) {
            // The next tick can still make progress independently.
        } catch (RuntimeException failure) {
            // An actor can leave its dimension in a vanilla task after the session tick.
            if (background != null) background.reset();
            McbotExceptions.log(System.getLogger(getClass().getName()), "Idle sampling interrupted", failure);
        } finally {
            frame.end();
        }
    }

    @InfoMethod({MethodTag.OBSERVATION, MethodTag.PROGRESS})
    private <R extends AnirufResult> void advance(
            @InfoParam(ParamTag.EVIDENCE) TaskSnapshot row, Request<R> request,
            @InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
        try {
            if (request.run == 0) request.run = row.run();
            checkCurrent(row, request, frame);
            R result = null;
            if (request.worker != null) {
                if (!request.worker.isDone()) return;
                if (!frame.begin(QueryLimits.UNITS_PER_REQUEST)) return;
                try {
                    var completed = request.worker.get();
                    if (request.sampler.current(frame)) result = completed;
                    request.worker = null;
                } catch (QueryBudgetException exhausted) {
                    return;
                } finally {
                    frame.end();
                }
            }
            if (result == null) {
                if (!frame.begin(QueryLimits.UNITS_PER_REQUEST)) return;
                QueryStep<R> step;
                try {
                    step = request.sampler.sample(frame);
                } catch (QueryBudgetException exhausted) {
                    return;
                } finally {
                    frame.end();
                }
                if (step.calculation != null) {
                    checkCurrent(row, request, frame);
                    request.worker = new FutureTask<>(step.calculation::get);
                    workers.execute(request.worker);
                    return;
                }
                if (step.result == null) return;
                result = step.result;
            }
            checkCurrent(row, request, frame);
            remove(row.id(), TaskStatus.COMPLETED);
            request.reply.complete(result);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            fail(row, request, interrupted);
        } catch (ExecutionException failure) {
            fail(row, request, failure.getCause());
        } catch (RuntimeException | TimeoutException failure) {
            fail(row, request, failure);
        }
    }

    @InfoMethod({MethodTag.OBSERVATION, MethodTag.ASSESSMENT})
    private void checkCurrent(
            @InfoParam(ParamTag.EVIDENCE) TaskSnapshot row, Request<?> request,
            @InfoParam(ParamTag.EVIDENCE) QueryFrame frame) throws TimeoutException {
        // Identity covers bind generation, UUID and dimension because AnirufRef is immutable.
        if (request.binding != frame.self() || request.binding != binding.get().orElse(null)
                || request.run != row.run() || request.reply.isDone()
                || tasks.running(row.id()).filter(active -> active.run().equals(row.run())).isEmpty()) {
            throw AnirufException.invalidState("Stale companion query");
        }
        if (clock.getAsLong() - request.deadline >= 0) throw new TimeoutException("Companion query timed out");
    }

    @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
    private void fail(@InfoParam(ParamTag.EVIDENCE) TaskSnapshot row, Request<?> request, Throwable failure) {
        remove(row.id(), TaskStatus.BLOCKED);
        request.reply.completeExceptionally(failure);
    }

    @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
    private synchronized void remove(@InfoParam(ParamTag.IDENTITY) long id,
            @InfoParam(ParamTag.STATUS) TaskStatus status) {
        var request = requests.remove(id);
        if (request == null) return;
        if (status == TaskStatus.COMPLETED) {
            tasks.progress(id, request.run, 1);
        } else {
            tasks.end(id, status);
            if (request.worker != null) {
                request.worker.cancel(true);
                workers.remove(request.worker);
            }
        }
        tasks.delete(id);
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        if (background != null) background.reset();
        lastBinding = null;
        for (var request : List.copyOf(requests.values())) request.reply.cancel(false);
        workers.shutdownNow();
    }
}
