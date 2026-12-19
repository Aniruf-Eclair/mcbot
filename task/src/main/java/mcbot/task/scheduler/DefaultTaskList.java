package mcbot.task.scheduler;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import mcbot.task.spec.TaskSnapshot;

/** Default in-memory list: stable id order, FIFO ready queue with head insert for priority. */
public class DefaultTaskList implements TaskList {
    private final Map<Long, TaskSnapshot> tasks = new LinkedHashMap<>();
    private final Deque<Long> ready = new ArrayDeque<>();
    private final Set<Long> running = new LinkedHashSet<>();
    private long nextId = 1L;

    @Override public Optional<TaskSnapshot> get(Long id) { return Optional.ofNullable(tasks.get(id)); }

    @Override public void put(TaskSnapshot task) { tasks.put(task.id(), task); }

    @Override public void remove(Long id) { tasks.remove(id); }

    @Override public Collection<TaskSnapshot> all() { return tasks.values(); }

    @Override public void enqueueReady(long id, boolean first) {
        if (first) ready.addFirst(id);
        else ready.addLast(id);
    }

    @Override public void removeReady(long id) { ready.remove(id); }

    @Override public void clearReady() { ready.clear(); }

    @Override public Iterable<Long> readyIds() { return ready; }

    @Override public boolean addRunning(long id) { return running.add(id); }

    @Override public boolean removeRunning(long id) { return running.remove(id); }

    @Override public boolean containsRunning(long id) { return running.contains(id); }

    @Override public List<Long> runningIds() { return List.copyOf(running); }

    @Override public long allocateId() { return nextId++; }

    @Override public long reserveId() { return nextId++; }

    @Override public long nextId() { return nextId; }
}