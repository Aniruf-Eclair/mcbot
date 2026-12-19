package mcbot.agent.integration.mcp;

import static org.junit.Assert.*;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import mcbot.aniruf.behavior.move.MoveBehavior;
import mcbot.aniruf.behavior.move.mcp.MoveMcpController;
import mcbot.aniruf.behavior.runtime.BehaviorRuntime;
import mcbot.aniruf.perception.common.PerceptionQueries;
import mcbot.aniruf.perception.mcp.PerceptionMcpController;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.common.aniruf.AnirufParam;
import mcbot.mcp.task.TaskQueueMcpController;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.task.scheduler.SessionTaskCoordinator;
import mcbot.task.scheduler.TaskOrigin;
import org.junit.Test;

public class AgentWorldMcpToolsTest {
    @Test
    public void fullPortsExposePerceptionMoveAndTaskQueueControllers() {
        var coordinator = new SessionTaskCoordinator(AnirufQueryQueue.taskHandlers());
        var queue = new AnirufQueryQueue(Optional::empty);
        var perception = new PerceptionQueries(null, null, null, null, null, null);
        var moves = new MoveBehavior(null, null, null, null, null, null, (java.util.function.LongSupplier) () -> 0L);
        var table = AgentWorldMcpTools.table(queue, perception, new SceneReferenceResolver(), null, moves,
                Runnable::run, coordinator);
        assertTrue(table.apply(PerceptionMcpController.class) instanceof PerceptionMcpController);
        assertTrue(table.apply(MoveMcpController.class) instanceof MoveMcpController);
        assertTrue(table.apply(TaskQueueMcpController.class) instanceof TaskQueueMcpController);
    }

    @Test
    public void missingPerceptionOrMovePortsOmitThoseControllers() {
        var coordinator = new SessionTaskCoordinator(AnirufQueryQueue.taskHandlers());
        var moves = new MoveBehavior(null, null, null, null, null, null, (java.util.function.LongSupplier) () -> 0L);
        var withMove = AgentWorldMcpTools.table(null, null, null, null, moves, Runnable::run, coordinator);
        assertNull(withMove.apply(PerceptionMcpController.class));
        assertTrue(withMove.apply(MoveMcpController.class) instanceof MoveMcpController);
        assertTrue(withMove.apply(TaskQueueMcpController.class) instanceof TaskQueueMcpController);

        var queue = new AnirufQueryQueue(Optional::empty);
        var perception = new PerceptionQueries(null, null, null, null, null, null);
        var withPerception = AgentWorldMcpTools.table(queue, perception, null, null, null, Runnable::run, null);
        assertTrue(withPerception.apply(PerceptionMcpController.class) instanceof PerceptionMcpController);
        assertNull(withPerception.apply(MoveMcpController.class));
        assertNull(withPerception.apply(TaskQueueMcpController.class));
    }

    @Test
    public void taskQueueControllerReadsTheSuppliedCoordinator() {
        var behaviorHost = new AtomicReference<BehaviorRuntime>();
        var handlers = new java.util.ArrayList<mcbot.task.spec.TaskHandler<?>>();
        handlers.addAll(AnirufQueryQueue.taskHandlers());
        handlers.addAll(BehaviorRuntime.taskHandlers(behaviorHost));
        var coordinator = new SessionTaskCoordinator(handlers);
        var self = new AnirufRef(new EntityRef(UUID.randomUUID(), "test"));
        var queue = new AnirufQueryQueue(() -> Optional.of(self), coordinator);
        var perception = new PerceptionQueries(null, null, null, null, null, null);
        var controller = (TaskQueueMcpController) AgentWorldMcpTools.table(queue, perception, null, null, null,
                Runnable::run, coordinator).apply(TaskQueueMcpController.class);
        queue.submit(ignored -> frame -> mcbot.aniruf.query.QueryStep.defer(), new AnirufParam() {});
        assertEquals(1, coordinator.list().get(TaskOrigin.QUERY).queued().size());
        assertEquals(1, controller.listTasks().getTasks().size());
        assertEquals(TaskOrigin.QUERY, controller.listTasks().getTasks().get(0).getOrigin());
    }
}