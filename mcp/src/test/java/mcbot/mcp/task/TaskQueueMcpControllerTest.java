package mcbot.mcp.task;

import java.util.List;
import java.util.Set;
import mcbot.task.scheduler.SessionTaskCoordinator;
import mcbot.task.scheduler.TaskOrigin;
import mcbot.task.spec.TaskHandler;
import mcbot.task.spec.TaskSpec;
import mcbot.task.spec.TaskStatus;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class TaskQueueMcpControllerTest {
    private static final class Work implements TaskSpec {
        private final Set<String> resources;

        Work(String... resources) {
            this.resources = Set.of(resources);
        }

        @Override public Integer total() { return 1; }
        @Override public Set<String> resources() { return resources; }
    }

    @Test
    public void listTasksCopiesCoordinatorViewsAndLeavesTheQueue() {
        var coordinator = new SessionTaskCoordinator(List.of(handler()));
        var behavior = coordinator.create(TaskOrigin.BEHAVIOR, new Work("movement"));
        var query = coordinator.create(TaskOrigin.QUERY, new Work());
        var controller = new TaskQueueMcpController(coordinator);

        var listed = controller.listTasks().getTasks();

        assertEquals(2, listed.size());
        var move = listed.get(0);
        assertEquals(TaskOrigin.BEHAVIOR, move.getOrigin());
        assertEquals(behavior.id(), move.getId());
        assertEquals(behavior.run(), move.getRun());
        assertEquals(TaskStatus.QUEUED, move.getStatus());
        assertEquals(Integer.valueOf(0), move.getCompleted());
        assertEquals(Integer.valueOf(1), move.getRemaining());
        assertEquals(List.of("movement"), move.getResources());
        var read = listed.get(1);
        assertEquals(TaskOrigin.QUERY, read.getOrigin());
        assertEquals(query.id(), read.getId());
        assertTrue(read.getResources().isEmpty());

        assertEquals(1, coordinator.list().get(TaskOrigin.BEHAVIOR).queued().size());
        assertEquals(1, coordinator.list().get(TaskOrigin.QUERY).queued().size());
    }

    @Test
    public void missingCoordinatorReturnsNoRows() {
        assertTrue(new TaskQueueMcpController(null).listTasks().getTasks().isEmpty());
    }

    private static TaskHandler<Work> handler() {
        return new TaskHandler<>() {
            @Override public Class<Work> specType() { return Work.class; }
        };
    }
}
