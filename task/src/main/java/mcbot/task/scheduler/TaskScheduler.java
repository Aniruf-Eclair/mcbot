package mcbot.task.scheduler;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.LongUnaryOperator;
import java.util.function.Predicate;

import mcbot.task.spec.TaskResources;
import mcbot.task.spec.TaskSnapshot;
import mcbot.task.spec.TaskStatus;

/** Coordinates task reservations and per-tick resource claims on the queue's runtime thread. */
public final class TaskScheduler {
    private final TaskQueue queue;
    private final BiPredicate<String, Long> canUseResource;
    private final Predicate<String> hasExternalResourceOwner;
    private final TaskResourceClaimer resourceClaimer;
    private final LongUnaryOperator claimOwnerId;
    private final Map<String, Long> tickClaims = new ConcurrentHashMap<>();

    private Long tickingId;

    public TaskScheduler(TaskQueue queue, BiPredicate<String, Long> canUseResource,
                         Predicate<String> hasExternalResourceOwner) {
        this(queue, canUseResource, hasExternalResourceOwner, null, null);
    }

    public TaskScheduler(TaskQueue queue, BiPredicate<String, Long> canUseResource,
                         Predicate<String> hasExternalResourceOwner, TaskResourceClaimer resourceClaimer) {
        this(queue, canUseResource, hasExternalResourceOwner, resourceClaimer, null);
    }

    public TaskScheduler(TaskQueue queue, BiPredicate<String, Long> canUseResource,
                         Predicate<String> hasExternalResourceOwner, TaskResourceClaimer resourceClaimer,
                         LongUnaryOperator claimOwnerId) {
        this.queue = queue;
        this.canUseResource = canUseResource;
        this.hasExternalResourceOwner = hasExternalResourceOwner;
        this.resourceClaimer = resourceClaimer;
        this.claimOwnerId = claimOwnerId == null ? taskOwner -> taskOwner : claimOwnerId;
    }

    public Long tickingId() { return tickingId; }

    public void tick(boolean blocked, Predicate<TaskSnapshot> prepare, Consumer<TaskSnapshot> execute) {
        if (blocked || queue.paused()) return;
        var pending = queue.list().queued();
        Set<String> blockedWhileHeld = new HashSet<>();
        for (var row : pending) {
            if (row.status() == TaskStatus.HELD) blockedWhileHeld.addAll(row.spec().blockedResourcesWhileHeld());
        }
        for (var row : pending) {
            if (row.status() != TaskStatus.QUEUED || !prepare.test(row)) continue;
            if (!blockedWhileHeld.isEmpty() && !java.util.Collections.disjoint(row.spec().resources(), blockedWhileHeld)) continue;
            if (resourcesAvailableForStart(row))
                queue.start(row.id());
        }

        for (var dispatched : queue.running()) {
            var current = queue.running(dispatched.id()).orElse(null);
            if (current == null || !current.run().equals(dispatched.run())) continue;
            if (!resourcesAvailableForRun(current)) continue;
            tickingId = current.id();
            try { execute.accept(current); }
            finally { tickingId = null; }
        }
    }

    public void beginTick() { tickClaims.clear(); }

    public void release(long taskOwner) {
        long owner = claimOwnerId.applyAsLong(taskOwner);
        tickClaims.entrySet().removeIf(entry -> entry.getValue() == taskOwner);
        if (resourceClaimer != null) resourceClaimer.release(owner);
    }

    public boolean owns(String resource) {
        return tickClaims.containsKey(resource) || hasExternalResourceOwner.test(resource) || reserved(resource, null);
    }

    public boolean available(String resource, Long owner) {
        return resourceAvailable(resource, owner) && !reserved(resource, owner);
    }

    private boolean resourceAvailable(String resource, Long owner) {
        var claimOwner = tickClaims.get(resource);
        return (claimOwner == null || claimOwner.equals(owner)) && canUseResource.test(resource, owner);
    }

    /** Records a winning claim for this tick (for callers that resolve claims out of band). */
    public void recordClaim(String resource, long owner) {
        tickClaims.put(resource, owner);
    }

    /** Claims a resource until the next tick or release. A null owner only checks availability. */
    public boolean tryClaimResource(String resource, Long owner) {
        if (!available(resource, owner)) return false;
        if (owner == null) return true;
        if (owner.equals(tickClaims.get(resource))) return true;
        return commitClaim(Set.of(resource), owner);
    }

    /** Claims all requested resources in this tick if every one is available. */
    public boolean tryClaimResources(Set<String> resources, Long owner) {
        if (resources.stream().anyMatch(resource -> !available(resource, owner))) return false;
        if (owner == null) return true;
        if (resources.stream().allMatch(resource -> owner.equals(tickClaims.get(resource)))) return true;
        return commitClaim(resources, owner);
    }

    private boolean commitClaim(Set<String> resources, long taskOwner) {
        long sessionOwner = claimOwnerId.applyAsLong(taskOwner);
        if (resourceClaimer == null) {
            resources.forEach(resource -> tickClaims.put(resource, taskOwner));
            return true;
        }
        return resourceClaimer.tryClaim(
                resources,
                sessionOwner,
                () -> resources.forEach(resource -> tickClaims.put(resource, taskOwner)));
    }

    private boolean resourcesAvailableForStart(TaskSnapshot row) {
        var resources = row.spec().resources();
        if (resources.contains(TaskResources.EXCLUSIVE) || resources.isEmpty()) return true;
        return resources.stream().allMatch(resource -> resourceAvailable(resource, null));
    }

    private boolean resourcesAvailableForRun(TaskSnapshot current) {
        var resources = current.spec().resources();
        if (resources.contains(TaskResources.EXCLUSIVE) || resources.isEmpty()) return true;
        return resources.stream().allMatch(resource -> resourceAvailable(resource, current.id()));
    }

    private boolean reserved(String resource, Long requester) {
        for (var row : queue.running()) {
            if (row.id().equals(requester)) continue;
            var declared = row.spec().resources();
            if (declared.contains(TaskResources.EXCLUSIVE)) return true;
            if (!declared.contains(resource)) continue;
            var task = row.spec();
            if (task.isRecovering()) continue;
            var waitingFor = task.waitingForResource();
            if (waitingFor == null || waitingFor.equals(resource)) return true;
        }
        return false;
    }
}