package mcbot.task.scheduler;

import java.util.Set;

/**
 * Optional external claim hook for per-tick resource ownership.
 * {@code null} on {@link TaskScheduler} keeps direct in-scheduler claim maps.
 */
public interface TaskResourceClaimer {

    /**
     * @param onSuccess run only after every resource in {@code resources} is granted to {@code owner}
     */
    boolean tryClaim(Set<String> resources, long owner, Runnable onSuccess);

    default void release(long owner) {}
}