package mcbot.agent.task;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import mcbot.agent.task.domain.AgentQueryTaskSpec;
import mcbot.task.scheduler.TaskQueue;
import mcbot.task.scheduler.TaskQueueFactory;
import mcbot.task.scheduler.TaskSchedulingPolicy;
import mcbot.task.spec.TaskHandler;
import mcbot.task.spec.TaskSnapshot;
import mcbot.task.spec.TaskStatus;

/** One save's serial lane. Only work already dispatched by mod/task reaches the worker. */
public final class AgentQueryQueue implements CancellableWork {
    private final ExecutorService worker;
    private final TaskQueue queue;
    private Future<?> active;
    private TaskSnapshot running;
    private boolean closed;

    public AgentQueryQueue() {
        this("agent-chat", "mcbot-agent-query");
    }

    AgentQueryQueue(String lane, String name) {
        queue = new TaskQueueFactory(List.of(new QueryHandler()), TaskSchedulingPolicy.SERIAL).create(lane);
        worker = Executors.newSingleThreadExecutor(work -> {
            Thread thread = new Thread(work, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    public void submit(Runnable work) {
        submit(work, false);
    }

    synchronized void submit(Runnable work, boolean first) {
        if (closed) return;
        var task = queue.create(new AgentQueryTaskSpec(work));
        // create(FIRST) interrupts the running turn. Reorder pending work only.
        if (first) queue.moveFirst(task.id(), false);
        if (queue.current().isEmpty()) dispatch();
    }

    synchronized void submitIdle(Runnable work) {
        if (!closed && queue.list().queued().isEmpty()) {
            submit(() -> {
                if (idleApartFromCurrent()) work.run();
            });
        }
    }

    private synchronized boolean idleApartFromCurrent() {
        return !closed && queue.list().queued().isEmpty();
    }

    private void dispatch() {
        queue.startNext().ifPresent(task -> {
            running = task;
            active = worker.submit(() -> {
                boolean completed = false;
                try {
                    ((AgentQueryTaskSpec) task.spec()).work().run();
                    completed = true;
                } finally {
                    finish(task, completed);
                }
            });
        });
    }

    // Submission, retiring the running ticket and the next dispatch share one lock.
    private synchronized void finish(TaskSnapshot task, boolean completed) {
        // A cancelled worker can unwind after a new player has already reactivated the lane.
        if (running != task) return;
        running = null;
        active = null;
        if (completed) queue.progress(task.id(), task.run(), 1);
        else queue.end(task.id(), TaskStatus.BLOCKED);
        queue.delete(task.id());
        dispatch();
    }

    @Override
    public synchronized void cancelAll() {
        queue.cancelAll();
        queue.clear();
        running = null;
        active = null;
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        cancelAll();
        worker.shutdownNow();
    }

    private final class QueryHandler implements TaskHandler<AgentQueryTaskSpec> {
        @Override
        public Class<AgentQueryTaskSpec> specType() {
            return AgentQueryTaskSpec.class;
        }

        @Override
        public void interrupt(String session, TaskSnapshot task) {
            if (active != null) active.cancel(true);
        }
    }
}
