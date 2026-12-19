package mcbot.task.scheduler;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import mcbot.task.spec.TaskSnapshot;

/**
 * Pluggable storage and ordering for tasks in one session queue.
 * Subclass or reimplement to customize indexing, prioritization, or persistence;
 * {@link TaskQueue} drives lifecycle through this interface.
 */
public interface TaskList {
    Optional<TaskSnapshot> get(Long id);

    void put(TaskSnapshot task);

    void remove(Long id);

    Collection<TaskSnapshot> all();

    void enqueueReady(long id, boolean first);

    void removeReady(long id);

    void clearReady();

    Iterable<Long> readyIds();

    boolean addRunning(long id);

    boolean removeRunning(long id);

    boolean containsRunning(long id);

    List<Long> runningIds();

    long allocateId();

    long reserveId();

    /** Smallest id not yet issued by {@link #allocateId()}. */
    long nextId();
}