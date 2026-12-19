package mcbot.task.scheduler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.junit.Test;

import mcbot.task.spec.TaskHandler;
import mcbot.task.spec.TaskSnapshot;
import mcbot.task.spec.TaskSpec;
import mcbot.task.spec.TaskStatus;

import static org.junit.Assert.*;

public class TaskSchedulerTest {
  private static final String MOVEMENT = "movement";
  private static final String INTERACTION = "interaction";
  private static final String ATTACK = "attack";
  private static final String ADJUSTMENT = "adjustment";
  private static final String SNEAK = "sneak";

  private static final class Work implements TaskSpec {
    private final Set<String> resources;
    private Set<String> blockedWhileHeld = Set.of();
    private String waitingFor;
    private boolean recovering;

    private Work(String... resources) {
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

    @Override
    public Set<String> blockedResourcesWhileHeld() {
      return blockedWhileHeld;
    }

    @Override
    public String waitingForResource() {
      return waitingFor;
    }

    @Override
    public boolean isRecovering() {
      return recovering;
    }
  }

  private static final class Legacy implements TaskSpec {
    private final Integer total;

    Legacy(Integer total) {
      this.total = total;
    }

    @Override
    public Integer total() {
      return total;
    }
  }

  private final TaskQueue queue =
      new TaskQueueFactory(
              List.of(
                  new TaskHandler<Work>() {
                    @Override
                    public Class<Work> specType() {
                      return Work.class;
                    }
                  },
                  new TaskHandler<Legacy>() {
                    @Override
                    public Class<Legacy> specType() {
                      return Legacy.class;
                    }
                  }))
          .create("test");
  private final Map<String, Long> externalOwners = new HashMap<>();
  private final TaskScheduler scheduler =
      new TaskScheduler(
          queue,
          (resource, owner) ->
              !externalOwners.containsKey(resource) || externalOwners.get(resource).equals(owner),
          externalOwners::containsKey);

  @Test
  public void heldInteractionLetsIndependentTasksRunAndBlocksQueuedInteractions() {
    var heldSpec = new Work(INTERACTION);
    heldSpec.blockedWhileHeld = Set.of(INTERACTION);
    var held = queue.create(heldSpec);
    queue.hold(held.id());
    var interaction = queue.create(new Work(INTERACTION));
    var move = queue.create(new Work(MOVEMENT));
    var attack = queue.create(new Work(ATTACK));
    var running = new ArrayList<Long>();

    scheduler.tick(false, row -> true, row -> running.add(row.id()));
    assertEquals(List.of(move.id(), attack.id()), running);
    assertEquals(TaskStatus.HELD, queue.get(held.id()).status());
    assertEquals(TaskStatus.QUEUED, queue.get(interaction.id()).status());

    queue.end(held.id(), TaskStatus.CANCELLED);
    running.clear();
    scheduler.tick(false, row -> true, row -> running.add(row.id()));
    assertEquals(List.of(move.id(), attack.id(), interaction.id()), running);
  }

  @Test
  public void waitingAndRecoveringTasksLendTheirIdleChannels() {
    var work = new Work(INTERACTION, MOVEMENT);
    var lender = queue.create(work);
    var borrower = queue.create(new Work(ATTACK));
    scheduler.tick(false, row -> true, row -> {});

    assertFalse(scheduler.available(INTERACTION, borrower.id()));
    assertTrue(scheduler.available(INTERACTION, lender.id()));

    work.waitingFor = MOVEMENT;
    assertTrue(scheduler.available(INTERACTION, borrower.id()));
    assertFalse(scheduler.available(MOVEMENT, borrower.id()));
    assertTrue(scheduler.tryClaimResource(INTERACTION, borrower.id()));
    assertFalse(scheduler.available(INTERACTION, lender.id()));

    scheduler.release(borrower.id());
    work.recovering = true;
    assertTrue(scheduler.available(MOVEMENT, borrower.id()));
    assertFalse(scheduler.owns(INTERACTION));
  }

  @Test
  public void externalMovementYieldsNavigationAndResumesItsRemainingSteps() {
    var move = queue.create(new Work(MOVEMENT));
    var interaction = queue.create(new Work(INTERACTION));
    scheduler.tick(false, row -> true, row -> {});
    queue.progress(move.id(), 1L, 1);

    externalOwners.put(MOVEMENT, -1L);
    queue.yieldRunning(row -> row.spec().resources().contains(MOVEMENT));
    var ran = new ArrayList<TaskSnapshot>();
    scheduler.tick(false, row -> true, ran::add);
    assertEquals(List.of(interaction.id()), ran.stream().map(TaskSnapshot::id).toList());
    assertEquals(TaskStatus.QUEUED, queue.get(move.id()).status());
    assertFalse(queue.paused());

    externalOwners.remove(MOVEMENT);
    ran.clear();
    scheduler.tick(false, row -> true, ran::add);
    var resumed = ran.stream().filter(row -> row.id().equals(move.id())).findFirst().orElseThrow();
    assertEquals(2L, resumed.run().longValue());
    assertEquals(1, resumed.completed().intValue());
  }

  @Test
  public void inputClaimsBelongToOneOwnerForOneTickOrUntilReleased() {
    long owner = 100L;
    long other = 200L;
    assertTrue(scheduler.tryClaimResource(ADJUSTMENT, null));
    assertFalse(scheduler.owns(ADJUSTMENT));
    assertTrue(scheduler.tryClaimResource(ADJUSTMENT, owner));
    assertTrue(scheduler.owns(ADJUSTMENT));
    assertTrue(scheduler.tryClaimResource(ADJUSTMENT, owner));
    assertFalse(scheduler.tryClaimResource(ADJUSTMENT, other));
    assertFalse(scheduler.tryClaimResource(ADJUSTMENT, null));

    scheduler.release(other);
    assertFalse(scheduler.tryClaimResource(ADJUSTMENT, other));
    scheduler.beginTick();
    assertTrue(scheduler.tryClaimResource(ADJUSTMENT, other));
    scheduler.release(other);
    assertFalse(scheduler.owns(ADJUSTMENT));

    externalOwners.put(ADJUSTMENT, owner);
    assertTrue(scheduler.owns(ADJUSTMENT));
    assertTrue(scheduler.tryClaimResource(ADJUSTMENT, owner));
    assertFalse(scheduler.tryClaimResource(ADJUSTMENT, other));
    scheduler.beginTick();
    assertTrue(scheduler.owns(ADJUSTMENT));
    assertFalse(scheduler.available(ADJUSTMENT, other));
  }

  @Test
  public void waitingForSneakDoesNotClaimInteractionForACompoundStep() {
    var controls = Set.of(INTERACTION, SNEAK);
    long route = 10L;
    long emote = 20L;
    long interaction = 30L;
    externalOwners.put(SNEAK, emote);

    assertFalse(scheduler.tryClaimResources(controls, route));
    assertFalse(scheduler.owns(INTERACTION));
    assertTrue(scheduler.tryClaimResource(INTERACTION, interaction));

    externalOwners.remove(SNEAK);
    assertFalse(scheduler.tryClaimResources(controls, route));
    assertFalse(scheduler.owns(SNEAK));
    scheduler.beginTick();
    assertTrue(scheduler.tryClaimResources(controls, route));
    assertFalse(scheduler.available(INTERACTION, interaction));
    assertFalse(scheduler.available(SNEAK, emote));
  }

  @Test
  public void pauseBlocksPreparationAndLegacySpecsStillReserveEveryChannel() {
    var legacy = queue.create(new Legacy(2));
    var move = queue.create(new Work(MOVEMENT));
    var prepared = new ArrayList<Long>();
    var ran = new ArrayList<Long>();
    Predicate<TaskSnapshot> prepare = row -> prepared.add(row.id());
    Consumer<TaskSnapshot> execute = row -> ran.add(row.id());

    scheduler.tick(true, prepare, execute);
    queue.pause();
    scheduler.tick(false, prepare, execute);
    assertTrue(prepared.isEmpty());
    assertTrue(ran.isEmpty());

    queue.unpause();
    scheduler.tick(false, prepare, execute);
    assertEquals(List.of(legacy.id(), move.id()), prepared);
    assertEquals(List.of(legacy.id()), ran);
    assertTrue(scheduler.owns(MOVEMENT));
    assertTrue(scheduler.owns(ATTACK));
  }

  @Test
  public void onlyTheSnapshottedRunCanTickAndExecutionOwnerIsCleared() {
    var move = queue.create(new Work(MOVEMENT));
    var attack = queue.create(new Work(ATTACK));
    var ran = new ArrayList<TaskSnapshot>();

    scheduler.tick(false, row -> true, row -> {
      assertEquals(move.id(), scheduler.tickingId());
      ran.add(row);
      queue.interrupt(attack.id());
      queue.resume(attack.id());
      assertTrue(queue.start(attack.id()));
    });
    assertEquals(List.of(move.id()), ran.stream().map(TaskSnapshot::id).toList());
    assertNull(scheduler.tickingId());

    queue.end(move.id(), TaskStatus.CANCELLED);
    scheduler.tick(false, row -> true, ran::add);
    assertEquals(attack.id(), ran.get(1).id());
    assertEquals(2L, ran.get(1).run().longValue());
    assertThrows(
        IllegalStateException.class,
        () ->
            scheduler.tick(
                false,
                row -> true,
                row -> {
                  throw new IllegalStateException("failed tick");
                }));
    assertNull(scheduler.tickingId());
  }
}