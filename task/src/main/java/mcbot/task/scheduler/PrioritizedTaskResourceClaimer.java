package mcbot.task.scheduler;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import mcbot.task.spec.TaskResources;
import mcbot.task.spec.TaskSnapshot;
import mcbot.task.spec.TaskSpec;
import mcbot.task.spec.TaskStatus;

/**
 * Session-scoped {@link TaskResourceClaimer} that arbitrates per-tick claims and running
 * reservations across multiple {@link TaskQueue} instances by effective priority
 * ({@link TaskEnqueueAttributes#effectivePriority()}).
 */
public final class PrioritizedTaskResourceClaimer implements TaskResourceClaimer, TaskSessionStartGate {
    record Claimant(long owner, int effectivePriority, int completed, long run, boolean running) {}

    private final Consumer<Long> onPreempt;
    private final Map<Long, Claimant> claimants = new HashMap<>();
    private final Map<String, Long> resourceOwners = new HashMap<>();
    private final Map<String, Long> tickClaims = new HashMap<>();

    public PrioritizedTaskResourceClaimer() {
        this(ignored -> {});
    }

    public PrioritizedTaskResourceClaimer(Consumer<Long> onPreempt) {
        this.onPreempt = onPreempt == null ? ignored -> {} : onPreempt;
    }

    public void register(long owner, TaskEnqueueAttributes attributes, TaskSnapshot snapshot) {
        int completed = snapshot == null ? 0 : snapshot.completed();
        long run = snapshot == null ? 0L : snapshot.run();
        boolean running = snapshot != null && snapshot.status() == TaskStatus.RUNNING;
        claimants.put(owner, new Claimant(owner, attributes.effectivePriority(), completed, run, running));
    }

    public void updateSnapshot(long owner, TaskSnapshot snapshot) {
        var existing = claimants.get(owner);
        if (existing == null) return;
        claimants.put(
                owner,
                new Claimant(
                        owner,
                        existing.effectivePriority,
                        snapshot.completed(),
                        snapshot.run(),
                        snapshot.status() == TaskStatus.RUNNING));
    }

    /** Uses {@link TaskSnapshot#id()} as the session owner (single-queue tests). */
    @Override
    public boolean mayStart(TaskSnapshot candidate) {
        return mayStartAs(candidate.id(), candidate);
    }

    public boolean mayStartAs(long owner, TaskSnapshot candidate) {
        updateSnapshot(owner, candidate);
        return canUseDeclaredResources(owner, candidate.spec());
    }

    public boolean canUseDeclaredResources(long owner, TaskSpec spec) {
        return mayUseDeclaredResources(spec, owner, null);
    }

    /** {@code null} task owner checks whether any claimant blocks the resource for a hypothetical start. */
    public boolean canUseResource(String resource, Long owner) {
        Long holder = tickHolder(resource);
        if (holder == null) return true;
        if (owner != null && holder.equals(owner)) return true;
        if (owner == null) return false;
        var challenger = claimants.get(owner);
        var incumbent = claimants.get(holder);
        if (challenger == null || incumbent == null) return false;
        return compare(challenger, incumbent) > 0;
    }

    @Override
    public boolean tryClaim(Set<String> resources, long owner, Runnable onSuccess) {
        if (resources.isEmpty()) {
            onSuccess.run();
            return true;
        }
        Set<String> normalized = normalize(resources);
        Set<Long> toPreempt = new HashSet<>();
        for (var resource : normalized) {
            Long holder = tickHolder(resource);
            if (holder == null || holder == owner) continue;
            var challenger = claimants.get(owner);
            var incumbent = claimants.get(holder);
            if (challenger == null || incumbent == null) return false;
            int cmp = compare(challenger, incumbent);
            if (cmp < 0) return false;
            if (cmp > 0) toPreempt.add(holder);
        }
        for (var displaced : toPreempt) {
            onPreempt.accept(displaced);
            clearOwnerClaims(displaced);
        }
        for (var resource : normalized) {
            tickClaims.put(resource, owner);
        }
        onSuccess.run();
        return true;
    }

    @Override
    public void release(long owner) {
        clearOwnerClaims(owner);
    }

    /** Forget priority metadata after the scheduler has released the owner's claims. */
    void unregister(long owner) {
        claimants.remove(owner);
    }

    public void onRunningDeclared(long owner, TaskSnapshot task) {
        updateSnapshot(owner, task);
        for (var resource : declaredResources(task.spec())) {
            resourceOwners.put(resource, owner);
        }
    }

    public void onStopped(long owner) {
        clearOwnerClaims(owner);
        var claimant = claimants.get(owner);
        if (claimant != null) {
            claimants.put(
                    owner, new Claimant(owner, claimant.effectivePriority(), claimant.completed(), claimant.run(), false));
        }
    }

    public void beginTick() {
        tickClaims.clear();
    }

    private boolean mayUseDeclaredResources(TaskSpec spec, long owner, TaskSnapshot snapshot) {
        var challenger = claimants.get(owner);
        if (challenger == null) return true;
        if (snapshot != null) {
            updateSnapshot(owner, snapshot);
            challenger = claimants.get(owner);
        }
        Long exclusiveHolder = resourceOwners.get(TaskResources.EXCLUSIVE);
        if (exclusiveHolder != null && exclusiveHolder != owner) {
            var incumbent = claimants.get(exclusiveHolder);
            if (incumbent == null || compare(challenger, incumbent) <= 0) return false;
        }
        for (var resource : declaredResources(spec)) {
            Long holder = holderOf(resource);
            if (holder == null || holder == owner) continue;
            var incumbent = claimants.get(holder);
            if (incumbent == null) return false;
            if (compare(challenger, incumbent) <= 0) return false;
        }
        if (declaredResources(spec).contains(TaskResources.EXCLUSIVE)) {
            for (var entry : resourceOwners.entrySet()) {
                if (entry.getValue() == owner) continue;
                var incumbent = claimants.get(entry.getValue());
                if (incumbent == null) return false;
                if (compare(challenger, incumbent) <= 0) return false;
            }
        }
        return true;
    }

    private Long tickHolder(String resource) {
        Long tick = tickClaims.get(resource);
        if (tick != null) return tick;
        return holderOf(resource);
    }

    private Long holderOf(String resource) {
        Long exclusive = resourceOwners.get(TaskResources.EXCLUSIVE);
        if (exclusive != null) return exclusive;
        return resourceOwners.get(resource);
    }

    private void clearOwnerClaims(long owner) {
        tickClaims.entrySet().removeIf(entry -> entry.getValue() == owner);
        resourceOwners.entrySet().removeIf(entry -> entry.getValue() == owner);
    }

    private static Set<String> declaredResources(TaskSpec spec) {
        Set<String> resources = spec.resources();
        if (resources.isEmpty()) return Set.of();
        if (resources.contains(TaskResources.EXCLUSIVE)) return Set.of(TaskResources.EXCLUSIVE);
        return resources;
    }

    private static Set<String> normalize(Set<String> resources) {
        if (resources.contains(TaskResources.EXCLUSIVE)) return Set.of(TaskResources.EXCLUSIVE);
        return Set.copyOf(resources);
    }

    /**
     * Higher return value means the challenger wins. On a tie, prefer the incumbent
     * (running, then more completed, then stable owner id).
     */
    static int compare(Claimant challenger, Claimant incumbent) {
        if (challenger.effectivePriority != incumbent.effectivePriority) {
            return Integer.compare(challenger.effectivePriority, incumbent.effectivePriority);
        }
        if (challenger.running != incumbent.running) {
            return Boolean.compare(challenger.running, incumbent.running);
        }
        if (challenger.completed != incumbent.completed) {
            return Integer.compare(challenger.completed, incumbent.completed);
        }
        return Long.compare(incumbent.owner, challenger.owner);
    }
}