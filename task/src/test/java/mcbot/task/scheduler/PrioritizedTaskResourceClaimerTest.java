package mcbot.task.scheduler;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.Test;

import mcbot.task.spec.TaskHandler;
import mcbot.task.spec.TaskSnapshot;
import mcbot.task.spec.TaskSpec;
import mcbot.task.spec.TaskStatus;

import static org.junit.Assert.*;

public class PrioritizedTaskResourceClaimerTest {
  private static final String MOVEMENT = "movement";
  private static final String ATTACK = "attack";

  private static final class Work implements TaskSpec {
    private final Set<String> resources;

    Work(String... resources) {
      this.resources = Set.of(resources);
    }

    @Override
    public Integer total() {
      return 1;
    }

    @Override
    public Set<String> resources() {
      return resources;
    }
  }

  private static TaskHandler<Work> workHandler() {
    return new TaskHandler<>() {
      @Override
      public Class<Work> specType() {
        return Work.class;
      }
    };
  }

  private static TaskSnapshot snap(long id, TaskSpec spec, TaskStatus status, int completed, long run) {
    return new TaskSnapshot(id, spec, status, completed, run);
  }

  @Test
  public void hookTierBlocksBehaviorClaimUntilReleased() {
    var claimer = new PrioritizedTaskResourceClaimer();
    long hookOwner = 1L;
    long behaviorOwner = 2L;
    claimer.register(hookOwner, TaskEnqueueAttributes.of(TaskOrigin.HOOK), snap(hookOwner, new Work(MOVEMENT), TaskStatus.RUNNING, 0, 1L));
    claimer.onRunningDeclared(hookOwner, snap(hookOwner, new Work(MOVEMENT), TaskStatus.RUNNING, 0, 1L));
    claimer.register(behaviorOwner, TaskEnqueueAttributes.of(TaskOrigin.BEHAVIOR), snap(behaviorOwner, new Work(MOVEMENT), TaskStatus.QUEUED, 0, 0L));

    assertFalse(claimer.tryClaim(Set.of(MOVEMENT), behaviorOwner, () -> {}));
    claimer.onStopped(hookOwner);
    assertTrue(claimer.tryClaim(Set.of(MOVEMENT), behaviorOwner, () -> {}));
  }

  @Test
  public void behaviorUrgencyPreemptsHookOnConflictingResource() {
    var preempted = new ArrayList<Long>();
    var claimer = new PrioritizedTaskResourceClaimer(preempted::add);
    long hookOwner = 10L;
    long behaviorOwner = 20L;
    claimer.register(hookOwner, TaskEnqueueAttributes.of(TaskOrigin.HOOK), snap(hookOwner, new Work(MOVEMENT), TaskStatus.RUNNING, 0, 1L));
    claimer.onRunningDeclared(hookOwner, snap(hookOwner, new Work(MOVEMENT), TaskStatus.RUNNING, 0, 1L));
    var urgentBehavior =
        new TaskEnqueueAttributes(TaskOrigin.BEHAVIOR, TaskTierDefaults.HOOK - TaskTierDefaults.BEHAVIOR + 1);
    claimer.register(
        behaviorOwner,
        urgentBehavior,
        snap(behaviorOwner, new Work(MOVEMENT), TaskStatus.QUEUED, 0, 0L));

    AtomicBoolean claimed = new AtomicBoolean();
    assertTrue(claimer.tryClaim(Set.of(MOVEMENT), behaviorOwner, () -> claimed.set(true)));
    assertTrue(claimed.get());
    assertEquals(List.of(hookOwner), preempted);
  }

  @Test
  public void queriesHaveNoSessionOwnersAndCannotClaimActionResources() {
    var coordinator = new SessionTaskCoordinator(List.of(workHandler()));
    assertThrows(mcbot.task.TaskException.class, () -> coordinator.create(TaskOrigin.QUERY, new Work(MOVEMENT)));
    coordinator.create(TaskOrigin.QUERY, new Work());
    coordinator.create(TaskOrigin.QUERY, new Work());
    var behavior = coordinator.create(TaskOrigin.BEHAVIOR, new Work(MOVEMENT));
    assertEquals(1L, coordinator.ownerFor(TaskOrigin.BEHAVIOR, behavior.id()));
    assertTrue(coordinator.queue(TaskOrigin.BEHAVIOR).start(behavior.id()));
    var dispatched = new ArrayList<TaskSnapshot>();
    var scheduler = coordinator.scheduler(TaskOrigin.QUERY);
    scheduler.tick(false, row -> true, dispatched::add);
    assertEquals(2, dispatched.size());
    assertFalse(scheduler.tryClaimResource(MOVEMENT, dispatched.get(0).id()));
    assertTrue(coordinator.queue(TaskOrigin.BEHAVIOR).running(behavior.id()).isPresent());
  }

  @Test
  public void deletingMovesReleasesOnlyTheirSessionOwnersAndFrameClaims() {
    var session = new SessionTaskCoordinator(List.of(workHandler()));
    var hook = session.create(TaskOrigin.HOOK, new Work(ATTACK));
    assertTrue(session.queue(TaskOrigin.HOOK).start(hook.id()));
    var queue = session.queue(TaskOrigin.BEHAVIOR);
    var scheduler = session.scheduler(TaskOrigin.BEHAVIOR);
    var urgent = new TaskEnqueueAttributes(TaskOrigin.BEHAVIOR, TaskTierDefaults.HOOK + 1);
    for (int i = 0; i < 512; i++) {
      var move = session.create(TaskOrigin.BEHAVIOR, new Work(MOVEMENT), TaskQueue.Priority.NORMAL, urgent);
      long owner = session.ownerFor(TaskOrigin.BEHAVIOR, move.id());
      assertNotEquals(move.id().longValue(), owner);
      assertTrue(queue.start(move.id()));
      assertTrue(scheduler.tryClaimResource("turn", move.id()));
      if (i % 2 == 0) queue.progress(move.id(), queue.get(move.id()).run(), 1);
      assertEquals(owner, session.ownerFor(TaskOrigin.BEHAVIOR, move.id()));
      assertTrue(session.claimer().canUseResource(ATTACK, owner));

      queue.delete(move.id());
      assertEquals(move.id().longValue(), session.ownerFor(TaskOrigin.BEHAVIOR, move.id()));
      assertFalse(session.claimer().canUseResource(ATTACK, owner));
      assertFalse(session.claimer().canUseResource(ATTACK, null));
      assertTrue(session.claimer().canUseResource(MOVEMENT, null));
      assertTrue(session.claimer().canUseResource("turn", null));
      assertFalse(scheduler.owns("turn"));
    }
  }

  @Test
  public void lateReleaseCannotTouchTheHookWithTheSameLocalId() {
    var session = new SessionTaskCoordinator(List.of(workHandler()));
    var hook = session.create(TaskOrigin.HOOK, new Work(ATTACK));
    assertTrue(session.queue(TaskOrigin.HOOK).start(hook.id()));
    assertTrue(session.scheduler(TaskOrigin.HOOK).tryClaimResource("look", hook.id()));
    var move = session.create(TaskOrigin.BEHAVIOR, new Work(MOVEMENT));
    assertEquals(hook.id(), move.id());
    var scheduler = session.scheduler(TaskOrigin.BEHAVIOR);
    assertTrue(session.queue(TaskOrigin.BEHAVIOR).start(move.id()));
    assertTrue(scheduler.tryClaimResource("turn", move.id()));
    session.queue(TaskOrigin.BEHAVIOR).delete(move.id());
    assertTrue(session.claimer().canUseResource("turn", null));
    assertFalse(session.claimer().canUseResource(ATTACK, null));

    scheduler.release(move.id());
    assertFalse(session.claimer().canUseResource(ATTACK, null));
    assertFalse(session.claimer().canUseResource("look", null));
    assertFalse(scheduler.tryClaimResource(ATTACK, move.id()));
    assertFalse(scheduler.tryClaimResource("turn", move.id()));
  }

  @Test
  public void queuedDeletionAndClearKeepPreemptedOwnersUntilRemoval() {
    var session = new SessionTaskCoordinator(List.of(workHandler()));
    session.create(TaskOrigin.HOOK, new Work(ATTACK));
    var queue = session.queue(TaskOrigin.BEHAVIOR);
    var first = session.create(TaskOrigin.BEHAVIOR, new Work(MOVEMENT));
    long owner = session.ownerFor(TaskOrigin.BEHAVIOR, first.id());
    assertTrue(queue.start(first.id()));
    var next = session.create(TaskOrigin.BEHAVIOR, new Work(MOVEMENT), TaskQueue.Priority.FIRST, null);
    assertEquals(TaskStatus.QUEUED, queue.get(first.id()).status());
    assertEquals(owner, session.ownerFor(TaskOrigin.BEHAVIOR, first.id()));
    queue.delete(next.id());
    assertEquals(next.id().longValue(), session.ownerFor(TaskOrigin.BEHAVIOR, next.id()));
    assertTrue(queue.start(first.id()));
    assertEquals(owner, session.ownerFor(TaskOrigin.BEHAVIOR, first.id()));
    var queued = session.create(TaskOrigin.BEHAVIOR, new Work(MOVEMENT));
    var cancelled = session.create(TaskOrigin.BEHAVIOR, new Work(MOVEMENT));
    queue.end(cancelled.id(), TaskStatus.CANCELLED);
    assertNotEquals(cancelled.id().longValue(), session.ownerFor(TaskOrigin.BEHAVIOR, cancelled.id()));
    queue.clear();
    for (var task : List.of(first, queued, cancelled)) {
      assertEquals(task.id().longValue(), session.ownerFor(TaskOrigin.BEHAVIOR, task.id()));
    }
    assertTrue(session.claimer().canUseResource(MOVEMENT, null));
  }

  @Test
  public void deletingUnregisteredTasksCannotReleaseAnotherLanesMatchingId() {
    var session = new SessionTaskCoordinator(List.of(workHandler()));
    var hook = session.create(TaskOrigin.HOOK, new Work(ATTACK));
    assertTrue(session.queue(TaskOrigin.HOOK).start(hook.id()));
    var queue = session.queue(TaskOrigin.BEHAVIOR);
    var local = queue.create(new Work(MOVEMENT));
    assertEquals(hook.id(), local.id());
    assertTrue(queue.start(local.id()));
    queue.delete(local.id());
    assertFalse(session.claimer().canUseResource(ATTACK, null));
    assertTrue(session.claimer().canUseResource(MOVEMENT, null));
  }

  @Test
  public void nonConflictingResourcesRunInParallelAcrossQueues() {
    var coordinator = new SessionTaskCoordinator(List.of(workHandler()));
    var hook = coordinator.create(TaskOrigin.HOOK, new Work(MOVEMENT));
    var behavior = coordinator.create(TaskOrigin.BEHAVIOR, new Work(ATTACK));

    assertTrue(coordinator.queue(TaskOrigin.HOOK).start(hook.id()));
    assertTrue(coordinator.queue(TaskOrigin.BEHAVIOR).start(behavior.id()));

    long hookOwner = coordinator.ownerFor(TaskOrigin.HOOK, hook.id());
    long behaviorOwner = coordinator.ownerFor(TaskOrigin.BEHAVIOR, behavior.id());
    assertTrue(coordinator.claimer().tryClaim(Set.of(MOVEMENT), hookOwner, () -> {}));
    assertTrue(coordinator.claimer().tryClaim(Set.of(ATTACK), behaviorOwner, () -> {}));
    assertFalse(coordinator.claimer().canUseResource(MOVEMENT, behaviorOwner));
    assertTrue(coordinator.claimer().canUseResource(ATTACK, behaviorOwner));
  }
}