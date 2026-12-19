package mcbot.task.scheduler;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.Test;

import mcbot.task.TaskException;
import mcbot.task.spec.TaskHandler;
import mcbot.task.spec.TaskSnapshot;
import mcbot.task.spec.TaskSpec;
import mcbot.task.spec.TaskStatus;

import static org.junit.Assert.*;

public class TaskQueueTest {
  private static final String MOVEMENT = "movement";
  private static final String INTERACTION = "interaction";
  private static final String ATTACK = "attack";
  private static final String ADJUSTMENT = "adjustment";
  private static final String SNEAK = "sneak";

  private static final class Work implements TaskSpec {
    private final Set<String> resources;

    Work(String... resources) {
      this.resources = Set.of(resources);
    }

    @Override
    public Integer total() {
      return 2;
    }

    @Override
    public Set<String> resources() {
      return resources;
    }
  }

  private final List<Long> interrupted = new ArrayList<>();
  private final TaskQueue queue =
      new TaskQueueFactory(
              List.of(
                  new TaskHandler<Work>() {
                    @Override
                    public Class<Work> specType() {
                      return Work.class;
                    }

                    @Override
                    public void interrupt(String session, TaskSnapshot task) {
                      interrupted.add(task.id());
                    }

                    @Override
                    public void edit(String session, TaskSnapshot task, Work work) {}
                  }))
          .create("test");

  @Test
  public void occupiedControlDoesNotBlockOtherQueuedWork() {
    var move = queue.create(new Work(MOVEMENT));
    var waitingMove = queue.create(new Work(MOVEMENT));
    var interact = queue.create(new Work(INTERACTION));
    var attack = queue.create(new Work(ATTACK));
    var adjust = queue.create(new Work(ADJUSTMENT));
    var sneak = queue.create(new Work(SNEAK));
    var waitingSneak = queue.create(new Work(SNEAK));
    for (var task : List.of(move, interact, attack, adjust, sneak))
      assertEquals(task.id(), queue.startNext().orElseThrow().id());
    assertTrue(queue.startNext().isEmpty());
    assertFalse(queue.start(waitingMove.id()));
    assertFalse(queue.start(waitingSneak.id()));
    assertEquals(move.id(), queue.list().current().orElseThrow().id());
    assertEquals(5, queue.list().running().size());
    assertThrows(TaskException.class, () -> queue.edit(attack.id(), new Work(INTERACTION)));
    queue.progress(interact.id(), 1L, 2);
    assertTrue(queue.running(move.id()).isPresent());
    queue.hold(move.id());
    assertTrue(queue.running(sneak.id()).isPresent());
    queue.progress(sneak.id(), 1L, 2);
    assertTrue(queue.start(waitingSneak.id()));
    assertTrue(queue.start(waitingMove.id()));
    assertEquals(List.of(move.id()), interrupted);
  }

  @Test
  public void interruptPriorityOnlyYieldsConflictsAndRejectsLateProgress() {
    var move = queue.create(new Work(MOVEMENT));
    var mine = queue.create(new Work(INTERACTION));
    var attack = queue.create(new Work(ATTACK));
    for (var task : List.of(move, mine, attack)) assertTrue(queue.start(task.id()));
    var compound = queue.create(new Work(MOVEMENT, INTERACTION), TaskQueue.Priority.FIRST);
    assertEquals(List.of(attack.id()), queue.running().stream().map(TaskSnapshot::id).toList());
    assertEquals(
        List.of(compound.id(), move.id(), mine.id()),
        queue.list().queued().stream().map(TaskSnapshot::id).toList());
    assertEquals(compound.id(), queue.startNext().orElseThrow().id());
    queue.end(compound.id(), TaskStatus.CANCELLED);
    assertTrue(queue.start(move.id()));
    assertThrows(TaskException.class, () -> queue.progress(move.id(), 1L, 2));
    assertEquals(2L, queue.get(move.id()).run().longValue());
    assertEquals(1L, queue.get(attack.id()).run().longValue());
  }

  @Test
  public void pauseAndClearCoverEveryRunningTaskIncludingWorkWithNoControls() {
    var work =
        List.of(
            queue.create(new Work(MOVEMENT)),
            queue.create(new Work(ATTACK)),
            queue.create(new Work()));
    for (var task : work) assertTrue(queue.start(task.id()));
    queue.pause();
    assertTrue(queue.running().isEmpty());
    assertTrue(queue.startNext().isEmpty());
    queue.unpause();
    for (var task : work) assertEquals(task.id(), queue.startNext().orElseThrow().id());
    assertEquals(work.size(), queue.cancelAll().size());
    assertTrue(queue.running().isEmpty());
    assertFalse(queue.hasRunnableWork());
    for (var task : work) assertEquals(TaskStatus.CANCELLED, queue.get(task.id()).status());
    var next = queue.create(new Work(MOVEMENT));
    assertTrue(queue.start(next.id()));
    queue.clear();
    assertTrue(queue.list().inactive().isEmpty());
    assertTrue(queue.running().isEmpty());
    assertTrue(queue.issued(next.id()));
  }

  @Test
  public void legacyTaskIsExclusiveAndItsRunSurvivesUnrelatedQueueEdits() {
    final class Legacy implements TaskSpec {
      private final Integer total;

      Legacy(Integer total) {
        this.total = total;
      }

      @Override
      public Integer total() {
        return total;
      }
    }
    var legacyHandler =
        new TaskHandler<Legacy>() {
          @Override
          public Class<Legacy> specType() {
            return Legacy.class;
          }
        };
    var workHandler =
        new TaskHandler<Work>() {
          @Override
          public Class<Work> specType() {
            return Work.class;
          }
        };
    var session = new TaskQueueFactory(List.of(legacyHandler, workHandler)).create("legacy");
    var legacy = session.create(new Legacy(2));
    var move = session.create(new Work(MOVEMENT));
    var attack = session.create(new Work(ATTACK));
    assertTrue(session.start(legacy.id()));
    assertTrue(session.startNext().isEmpty());
    assertEquals(legacy.id(), session.interrupt().orElseThrow().id());
    session.resume(legacy.id());
    assertTrue(session.start(move.id()));
    assertTrue(session.start(attack.id()));
    session.moveFirst(legacy.id(), true);
    assertTrue(session.running().isEmpty());
    assertEquals(2L, session.startNext().orElseThrow().run().longValue());
    session.end(attack.id(), TaskStatus.CANCELLED);
    session.delete(move.id());
    assertEquals(TaskStatus.COMPLETED, session.progress(legacy.id(), 2L, 0, true).status());
  }

  private static TaskQueue queueWithPolicy(TaskSchedulingPolicy policy) {
    return new TaskQueueFactory(
            List.of(
                new TaskHandler<Work>() {
                  @Override
                  public Class<Work> specType() {
                    return Work.class;
                  }

                  @Override
                  public void interrupt(String session, TaskSnapshot task) {}
                }),
            policy)
        .create("policy-test");
  }

  @Test
  public void serialAllowsOnlyOneRunningAndFirstPreemptsAllRunning() {
    var queue = queueWithPolicy(TaskSchedulingPolicy.SERIAL);
    var first = queue.create(new Work());
    var second = queue.create(new Work());
    assertTrue(queue.start(first.id()));
    assertFalse(queue.start(second.id()));
    assertEquals(1, queue.running().size());
    var urgent = queue.create(new Work(), TaskQueue.Priority.FIRST);
    assertTrue(queue.running().isEmpty());
    assertEquals(
        List.of(urgent.id(), first.id(), second.id()),
        queue.list().queued().stream().map(TaskSnapshot::id).toList());
    assertEquals(urgent.id(), queue.startNext().orElseThrow().id());
  }

  @Test
  public void parallelStartsManyTasksWithNoResourceOverlap() {
    var queue = queueWithPolicy(TaskSchedulingPolicy.PARALLEL);
    var tasks =
        List.of(queue.create(new Work()), queue.create(new Work()), queue.create(new Work()));
    for (var task : tasks) assertTrue(queue.start(task.id()));
    assertEquals(3, queue.running().size());
    var move = queue.create(new Work(MOVEMENT));
    var sneak = queue.create(new Work(SNEAK));
    assertTrue(queue.start(move.id()));
    assertTrue(queue.start(sneak.id()));
    assertEquals(5, queue.running().size());
    var firstPriority = queue.create(new Work(), TaskQueue.Priority.FIRST);
    assertEquals(5, queue.running().size());
    assertEquals(firstPriority.id(), queue.list().queued().get(0).id());
  }
}