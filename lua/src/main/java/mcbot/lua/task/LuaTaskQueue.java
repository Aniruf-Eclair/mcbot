package mcbot.lua.task;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;

import com.google.gson.JsonElement;
import mcbot.common.exception.McbotExceptions;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.lua.exception.LuaException;
import mcbot.lua.runtime.RestrictedLuaRunner;
import mcbot.lua.task.domain.LuaProgramTaskSpec;
import mcbot.task.scheduler.TaskQueue;
import mcbot.task.spec.TaskSnapshot;
import mcbot.task.spec.TaskStatus;

/** Serial Lua program queue backed by {@link TaskQueue} with {@link mcbot.task.scheduler.TaskSchedulingPolicy#SERIAL}. */
public final class LuaTaskQueue<C> implements AutoCloseable {
    public enum Priority { NORMAL, FIRST }

    public static final String PREEMPTED_BY_PROGRAM = "lua_program_preempted";
    private static final int MAX_SOURCE_LENGTH = 32_768;
    private static final int MAX_PENDING = 32;
    private static final int MAX_RECENT = 32;
    private static final Duration RUN_LIMIT = Duration.ofMinutes(10);
    private static final String TIME_LIMIT_EXCEEDED = "Lua execution time limit exceeded";
    private static final System.Logger LOGGER = System.getLogger(LuaTaskQueue.class.getName());

    @FunctionalInterface
    public interface HostFunction<C> {
        JsonElement call(C context, com.google.gson.JsonArray args, Gate gate) throws Exception;
    }

    public interface Gate {
        @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
        String state();

        @InfoMethod({MethodTag.TASK, MethodTag.ASSESSMENT})
        void checkpoint() throws InterruptedException;

        default <T> T await(CompletableFuture<T> receipt) throws InterruptedException, ExecutionException {
            T value = receipt.get();
            checkpoint();
            return value;
        }
    }

    public record LoopProgress(@InfoParam(ParamTag.DETAIL) int line,
            @InfoParam(ParamTag.PROGRESS) int iteration, @InfoParam(ParamTag.QUANTITY) Long total) {}

    public record ExecutionProgress(
            @InfoParam(ParamTag.DETAIL) String source,
            @InfoParam(ParamTag.DETAIL) Integer line,
            @InfoParam(ParamTag.REFERENCE) String luaFunction,
            @InfoParam(ParamTag.REFERENCE) String currentMethod,
            @InfoParam(ParamTag.REFERENCE) String lastMethod,
            @InfoParam(ParamTag.PROGRESS) int completedCalls,
            @InfoParam(ParamTag.COLLECTION) List<LoopProgress> loops) {}

    public record ToolCorrection(String requested, @InfoParam(ParamTag.TARGET) String target,
            @InfoParam(ParamTag.COLLECTION) List<String> fields) {
        public ToolCorrection(String requested, @InfoParam(ParamTag.TARGET) String target) {
            this(requested, target, List.of());
        }
    }

    public record Snapshot(
            @InfoParam(ParamTag.IDENTITY) long id,
            @InfoParam(ParamTag.STATUS) String status,
            @InfoParam(ParamTag.RESULT) JsonElement result,
            @InfoParam(ParamTag.FAILURE) String error,
            @InfoParam(ParamTag.REASON) String reason,
            @InfoParam(ParamTag.IDENTITY) Long blockerProgramId,
            @InfoParam(ParamTag.PROGRESS) ExecutionProgress execution,
            @InfoParam(ParamTag.COLLECTION) List<ToolCorrection> toolCorrections) {
        public Snapshot(@InfoParam(ParamTag.IDENTITY) long id,
                @InfoParam(ParamTag.STATUS) String status,
                @InfoParam(ParamTag.RESULT) JsonElement result, @InfoParam(ParamTag.FAILURE) String error) {
            this(id, status, result, error, null);
        }

        public Snapshot(
                @InfoParam(ParamTag.IDENTITY) long id,
                @InfoParam(ParamTag.STATUS) String status,
                @InfoParam(ParamTag.RESULT) JsonElement result,
                @InfoParam(ParamTag.FAILURE) String error,
                @InfoParam(ParamTag.REASON) String reason) {
            this(id, status, result, error, reason, null);
        }

        public Snapshot(
                @InfoParam(ParamTag.IDENTITY) long id,
                @InfoParam(ParamTag.STATUS) String status,
                @InfoParam(ParamTag.RESULT) JsonElement result,
                @InfoParam(ParamTag.FAILURE) String error,
                @InfoParam(ParamTag.REASON) String reason,
                @InfoParam(ParamTag.IDENTITY) Long blockerProgramId) {
            this(id, status, result, error, reason, blockerProgramId, null, List.of());
        }

        @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
        @Override
        public JsonElement result() {
            return result == null ? null : result.deepCopy();
        }

        @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
        public boolean superseded() {
            return "terminated".equals(status) && PREEMPTED_BY_PROGRAM.equals(reason);
        }
    }

    public record View(
            @InfoParam(ParamTag.CURRENT) Snapshot current,
            @InfoParam(ParamTag.COLLECTION) List<Snapshot> queued,
            @InfoParam(ParamTag.COLLECTION) List<Snapshot> interrupted,
            @InfoParam(ParamTag.COLLECTION) List<Snapshot> recent) {}

    public record Submission<C>(@InfoParam({ParamTag.GOAL, ParamTag.DETAIL}) String source, C context) {}

    public record Accepted(@InfoParam(ParamTag.COLLECTION) List<Snapshot> queued,
            @InfoParam(ParamTag.EVIDENCE) Snapshot terminated) {}

    private static final class Job<C> {
        final long id;
        final String source;
        final C context;
        final LuaExecutionTrace trace = new LuaExecutionTrace();
        volatile Snapshot snapshot;
        long remainingNanos;
        long deadline;
        long clockRevision;
        ScheduledFuture<?> alarm;
        Thread worker;

        Job(long id, String source, C context, long remainingNanos) {
            this.id = id;
            this.source = source;
            this.context = context;
            this.remainingNanos = remainingNanos;
            snapshot = new Snapshot(id, "queued", null, null);
        }
    }

    private final Map<String, HostFunction<C>> functions;
    private final Function<String, String> modules;
    private final BiFunction<String, com.google.gson.JsonArray, String> correction;
    private final Consumer<Snapshot> onTerminal;
    private final LuaProgramRunner<C> runner;
    private final long runLimitNanos;
    private final TaskQueue taskQueue;
    private final Map<Long, Job<C>> jobs = new LinkedHashMap<>();
    private final Map<Long, Snapshot> recent = new LinkedHashMap<>();
    private final ScheduledThreadPoolExecutor timer =
            new ScheduledThreadPoolExecutor(1, work -> daemon(work, "mcbot-lua-timeout"));
    private long discardedThrough;
    private boolean closed;
    private boolean finishingPreemption;

    LuaTaskQueue(
            Map<String, HostFunction<C>> functions,
            Consumer<Snapshot> onTerminal,
            LuaProgramRunner<C> runner,
            Function<String, String> modules,
            BiFunction<String, com.google.gson.JsonArray, String> correction) {
        this.functions = Map.copyOf(functions);
        this.onTerminal = Objects.requireNonNull(onTerminal);
        this.runner = Objects.requireNonNullElseGet(runner, RestrictedLuaRunner::new);
        this.modules = modules == null ? ignored -> null : modules;
        this.correction = correction;
        this.runLimitNanos = RUN_LIMIT.toNanos();
        timer.setRemoveOnCancelPolicy(true);
        var handler = new LuaProgramTaskHandler<>(this);
        this.taskQueue = LuaTaskQueues.serialFactory(handler).create("lua-programs");
    }

    public LuaTaskQueue(Map<String, HostFunction<C>> functions) {
        this(functions, ignored -> {}, null, null, null);
    }

    public LuaTaskQueue(Map<String, HostFunction<C>> functions, Consumer<Snapshot> onTerminal) {
        this(functions, onTerminal, null, null, null);
    }

    public static void validateSource(String source) {
        if (source == null || source.isBlank()) throw LuaException.invalidArgument("Lua source is required");
        if (source.length() > MAX_SOURCE_LENGTH)
            throw LuaException.invalidArgument("Lua source exceeds 32,768 characters");
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public Snapshot submit(@InfoParam({ParamTag.GOAL, ParamTag.DETAIL}) String source, C context) {
        return submitAll(List.of(new Submission<>(source, context))).get(0);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public List<Snapshot> submitAll(@InfoParam({ParamTag.GOAL, ParamTag.DETAIL}) List<Submission<C>> submissions) {
        return submitAll(submissions, Priority.NORMAL, (context, receipt) -> {}).queued();
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public Accepted submitAll(
            @InfoParam({ParamTag.GOAL, ParamTag.DETAIL})
            List<Submission<C>> submissions,
                    @InfoParam(ParamTag.PRIORITY) Priority priority, BiConsumer<C, Snapshot> register) {
        return submitAll(submissions, priority, ignored -> {}, register);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public Accepted submitAll(
            @InfoParam({ParamTag.GOAL, ParamTag.DETAIL}) List<Submission<C>> submissions,
            @InfoParam(ParamTag.PRIORITY) Priority priority,
            Consumer<List<Snapshot>> save,
            BiConsumer<C, Snapshot> register) {
        return submitAll(submissions, Collections.nCopies(submissions.size(), Objects.requireNonNull(priority)), save, register);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public Accepted submitAll(
            @InfoParam({ParamTag.GOAL, ParamTag.DETAIL}) List<Submission<C>> submissions,
            @InfoParam(ParamTag.COLLECTION) List<Priority> priorities,
            Consumer<List<Snapshot>> save,
            BiConsumer<C, Snapshot> register) {
        return submitAll(submissions, priorities, save, register, ignored -> {});
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public Accepted submitAll(
            @InfoParam({ParamTag.GOAL, ParamTag.DETAIL}) List<Submission<C>> submissions,
            @InfoParam(ParamTag.COLLECTION) List<Priority> priorities,
            Consumer<List<Snapshot>> save,
            BiConsumer<C, Snapshot> register,
            Consumer<Snapshot> onPreempted) {
        priorities = List.copyOf(priorities);
        if (priorities.size() != submissions.size())
            throw LuaException.invalidArgument("Expected one priority per Lua submission");
        if (submissions.isEmpty()) return new Accepted(List.of(), null);
        for (var submission : submissions) validateSource(submission.source());
        Snapshot terminated = null;
        List<Snapshot> receipts;
        var createdJobs = new ArrayList<Job<C>>(submissions.size());
        synchronized (this) {
            requireCapacity(submissions.size());
            for (var submission : submissions) {
                var created = taskQueue.create(new LuaProgramTaskSpec(submission.source()));
                var job = new Job<>(created.id(), submission.source(), submission.context(), runLimitNanos);
                jobs.put(job.id, job);
                createdJobs.add(job);
            }
            receipts = createdJobs.stream().map(job -> job.snapshot).toList();
            // Do not supersede a running program until its replacement has been registered.
            try {
                save.accept(receipts);
                createdJobs.forEach(job -> register.accept(job.context, job.snapshot));
            } catch (RuntimeException | Error failure) {
                for (var job : createdJobs) {
                    taskQueue.delete(job.id);
                    jobs.remove(job.id);
                }
                throw failure;
            }
            for (int i = 0; i < priorities.size(); i++) {
                if (priorities.get(i) == Priority.FIRST) taskQueue.moveFirst(createdJobs.get(i).id, false);
            }
            if (priorities.contains(Priority.FIRST) && taskQueue.current().isPresent()) {
                finishingPreemption = true;
                terminated = stopWorker(runningJob().orElseThrow(), "terminated", PREEMPTED_BY_PROGRAM);
            }
            dispatchWorkers();
        }
        if (terminated != null) {
            var failed = new ArrayList<Snapshot>();
            try {
                onPreempted.accept(terminated);
            } catch (RuntimeException error) {
                McbotExceptions.log(LOGGER, "Lua preemption cleanup failed", error);
                synchronized (this) {
                    for (var job : createdJobs) {
                        if (!priorities.get(createdJobs.indexOf(job)).equals(Priority.FIRST)) continue;
                        if (!jobs.containsKey(job.id)) continue;
                        var outcome = end(job, "failed", null, errorMessage(error), "lua_preemption_cleanup_failed");
                        failed.add(outcome);
                    }
                }
            } finally {
                try {
                    publish(terminated);
                    failed.forEach(this::publish);
                } finally {
                    synchronized (this) {
                        finishingPreemption = false;
                        dispatchWorkers();
                    }
                }
            }
        }
        return new Accepted(receipts, terminated);
    }

    void onQueueInterrupt(long id) {
        synchronized (this) {
            var job = jobs.get(id);
            if (job == null) return;
            stopClock(job);
            // A resumable pause must keep the existing interpreter and its stack alive.
            job.snapshot = new Snapshot(id, "interrupted", null, null);
            notifyAll();
        }
    }

    public synchronized void advanceNextId(long minimum) {
        while (taskQueue.reserveId() < minimum) {}
    }

    public synchronized void requireCapacity(int count) {
        if (closed) throw LuaException.invalidState("Lua queue is closed");
        int pending = jobs.size() - taskQueue.running().size();
        if (count > MAX_PENDING - pending) throw LuaException.invalidState("Lua queue is full");
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OBSERVATION})
    public synchronized Optional<Snapshot> status(@InfoParam(ParamTag.IDENTITY) long id) {
        if (id <= discardedThrough) return Optional.empty();
        var job = jobs.get(id);
        if (job != null) return Optional.of(isActive(job) ? liveProgress(job) : job.snapshot);
        return Optional.ofNullable(recent.get(id));
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OBSERVATION})
    public synchronized View view() {
        var current = runningJob().map(job -> job.snapshot).orElse(null);
        return new View(
                current,
                queuedJobs().stream().map(job -> job.snapshot).toList(),
                jobs.values().stream().filter(LuaTaskQueue::isInterrupted).map(job -> job.snapshot).toList(),
                List.copyOf(recent.values()));
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OBSERVATION})
    public synchronized boolean hasActiveProgram() {
        return runningJob().filter(LuaTaskQueue::isActive).isPresent();
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    public synchronized View progress() {
        return new View(
                runningJob().filter(LuaTaskQueue::isActive).map(LuaTaskQueue::liveProgress).orElse(null),
                queuedJobs().stream().map(job -> job.snapshot).toList(),
                jobs.values().stream().filter(LuaTaskQueue::isInterrupted).map(LuaTaskQueue::liveProgress).toList(),
                List.copyOf(recent.values()));
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    public Optional<Snapshot> cancel(@InfoParam(ParamTag.IDENTITY) long id) {
        Snapshot terminal;
        synchronized (this) {
            var job = jobs.get(id);
            if (job == null) return Optional.ofNullable(recent.get(id));
            terminal = stopWorker(job, "cancelled", null);
        }
        publishAndContinue(terminal);
        return Optional.of(terminal);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public synchronized Optional<Snapshot> interrupt(@InfoParam(ParamTag.IDENTITY) long id,
            @InfoParam(ParamTag.REASON) String reason) {
        var job = jobs.get(id);
        if (job == null) return Optional.ofNullable(recent.get(id));
        taskQueue.interrupt(id);
        job.snapshot = new Snapshot(id, "interrupted", null, null, reason);
        dispatchWorkers();
        return Optional.of(job.snapshot);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.INTENTION})
    public synchronized Optional<Snapshot> resume(@InfoParam(ParamTag.IDENTITY) long id) {
        var job = jobs.get(id);
        if (job == null) return Optional.ofNullable(recent.get(id));
        if (isInterrupted(job)) {
            taskQueue.resume(id);
            job.snapshot = new Snapshot(id, "queued", null, null);
            dispatchWorkers();
        }
        return Optional.of(job.snapshot);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    public int cancelAll() {
        List<Snapshot> cancelled;
        synchronized (this) {
            cancelled = cancelActive();
        }
        cancelled.forEach(this::publish);
        return cancelled.size();
    }

    public long clear() {
        List<Snapshot> cancelled;
        long discarded;
        synchronized (this) {
            cancelled = cancelActive();
            recent.clear();
            taskQueue.clear();
            discarded = discardedThrough = taskQueue.reserveId() - 1;
        }
        cancelled.forEach(this::publish);
        return discarded;
    }

    @Override
    public void close() {
        List<Snapshot> cancelled;
        synchronized (this) {
            if (closed) return;
            closed = true;
            cancelled = cancelActive();
            timer.shutdownNow();
            notifyAll();
        }
        cancelled.forEach(this::publish);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    private List<Snapshot> cancelActive() {
        List<Snapshot> cancelled = new ArrayList<>();
        for (var job : List.copyOf(jobs.values())) {
            cancelled.add(stopWorker(job, "cancelled", null));
        }
        return cancelled;
    }

    private void dispatchWorkers() {
        if (closed || finishingPreemption) return;
        taskQueue.startNext().ifPresent(task -> start(jobs.get(task.id())));
    }

    private void start(Job<C> job) {
        job.snapshot = new Snapshot(job.id, "running", null, null);
        startClock(job);
        if (job.worker == null) {
            job.worker = daemon(() -> work(job), "mcbot-lua-" + job.id);
            job.worker.start();
        }
        notifyAll();
    }

    private void work(Job<C> job) {
        JsonElement result = null;
        String error = null;
        try {
            result = runner.run(job.source, job.context, new ProgramGate(job), job.trace);
        } catch (StackOverflowError failure) {
            LOGGER.log(System.Logger.Level.WARNING, "Lua stack limit exceeded");
            error = "Lua stack limit exceeded";
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (Exception | Error failure) {
            error = errorMessage(failure);
            // Lua errors can contain source, arbitrary strings and game data.
            if (isActive(job)) LOGGER.log(System.Logger.Level.WARNING, "Lua program failed ({0})",
                    failure.getClass().getSimpleName());
        }

        Snapshot terminal;
        synchronized (this) {
            while (isWaiting(job)) {
                try {
                    wait();
                } catch (InterruptedException ignored) {
                    // A permanent stop changes the snapshot under this lock before waking us.
                }
            }
            if (!isRunning(job)) return;
            terminal = end(job, error == null ? "completed" : "failed", result, error, null);
        }
        publishAndContinue(terminal);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    private void publishAndContinue(@InfoParam(ParamTag.EVIDENCE) Snapshot terminal) {
        try {
            publish(terminal);
        } finally {
            synchronized (this) {
                dispatchWorkers();
            }
        }
    }

    private Optional<Job<C>> runningJob() {
        return taskQueue.current().flatMap(task -> Optional.ofNullable(jobs.get(task.id())));
    }

    private List<Job<C>> queuedJobs() {
        var ids = taskQueue.list().queued().stream().map(TaskSnapshot::id).toList();
        var rows = new ArrayList<Job<C>>();
        for (var id : ids) {
            var job = jobs.get(id);
            if (job != null) rows.add(job);
        }
        return rows;
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    private static Snapshot liveProgress(Job<?> job) {
        var row = job.snapshot;
        return new Snapshot(
                row.id(),
                row.status(),
                null,
                null,
                row.reason(),
                row.blockerProgramId(),
                job.trace.snapshot(),
                job.trace.corrections());
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    private Snapshot stopWorker(Job<C> job, @InfoParam(ParamTag.STATUS) String status,
            @InfoParam(ParamTag.REASON) String reason) {
        Snapshot snapshot = end(job, status, null, null, reason);
        if (job.worker != null) job.worker.interrupt();
        notifyAll();
        return snapshot;
    }

    private void startClock(Job<C> job) {
        long revision = ++job.clockRevision;
        job.deadline = System.nanoTime() + job.remainingNanos;
        job.alarm = timer.schedule(() -> timeout(job, revision), job.remainingNanos, TimeUnit.NANOSECONDS);
    }

    private static void stopClock(Job<?> job) {
        if (job.alarm == null) return;
        job.clockRevision++;
        job.alarm.cancel(false);
        job.alarm = null;
        job.remainingNanos = Math.max(0, job.deadline - System.nanoTime());
    }

    private void timeout(Job<C> job, long revision) {
        Snapshot terminal;
        synchronized (this) {
            if (!taskQueue.running(job.id).isPresent() || !isRunning(job) || job.clockRevision != revision) return;
            terminal = stopWorker(job, "terminated", TIME_LIMIT_EXCEEDED);
        }
        publishAndContinue(terminal);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    private static boolean isRunning(Job<?> job) {
        return "running".equals(job.snapshot.status());
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    private static boolean isInterrupted(Job<?> job) {
        return "interrupted".equals(job.snapshot.status());
    }

    @InfoMethod({MethodTag.TASK, MethodTag.PROGRESS})
    private static boolean isWaiting(Job<?> job) {
        return isInterrupted(job) || "queued".equals(job.snapshot.status());
    }

    private static boolean isActive(Job<?> job) {
        return isRunning(job) || isInterrupted(job);
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    private Snapshot end(Job<C> job,
            @InfoParam(ParamTag.STATUS) String status,
            @InfoParam(ParamTag.RESULT) JsonElement result,
            @InfoParam(ParamTag.FAILURE) String error,
            @InfoParam(ParamTag.REASON) String reason) {
        // Retire both queue entries before publishing. Late returns and listener re-entry cannot finish twice.
        jobs.remove(job.id);
        if ("completed".equals(status)) {
            var row = taskQueue.get(job.id);
            taskQueue.progress(job.id, row.run(), row.spec().total());
        } else {
            taskQueue.end(job.id, "cancelled".equals(status) ? TaskStatus.CANCELLED : TaskStatus.BLOCKED);
        }
        taskQueue.delete(job.id);
        stopClock(job);
        job.snapshot =
                new Snapshot(
                        job.id,
                        status,
                        result,
                        error,
                        reason,
                        null,
                        job.trace.terminalSnapshot(),
                        job.trace.corrections());
        recent.put(job.id, job.snapshot);
        if (recent.size() > MAX_RECENT) recent.remove(recent.keySet().iterator().next());
        return job.snapshot;
    }

    @InfoMethod({MethodTag.TASK, MethodTag.OUTCOME})
    private void publish(@InfoParam(ParamTag.EVIDENCE) Snapshot snapshot) {
        try {
            onTerminal.accept(snapshot);
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (RuntimeException | Error error) {
            McbotExceptions.log(LOGGER, "Lua terminal listener failed", error);
        }
    }

    private static String errorMessage(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.isBlank()) return "Lua execution failed";
        return message.substring(0, Math.min(message.length(), 2_048));
    }

    private static Thread daemon(Runnable work, String name) {
        Thread thread = new Thread(work, name);
        thread.setDaemon(true);
        return thread;
    }

    private final class ProgramGate implements Gate {
        private final Job<C> job;

        ProgramGate(Job<C> job) {
            this.job = job;
        }

        @Override
        public String state() {
            return job.snapshot.status();
        }

        @Override
        public void checkpoint() throws InterruptedException {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Lua program stopped");
            if ("running".equals(state())) return;
            synchronized (LuaTaskQueue.this) {
                while (isWaiting(job)) LuaTaskQueue.this.wait();
                if (isRunning(job)) return;
            }
            throw new InterruptedException("Lua program stopped");
        }
    }
}