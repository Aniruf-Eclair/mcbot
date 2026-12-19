package mcbot.task.scheduler;

import java.util.List;
import java.util.Set;

import org.junit.Test;

import mcbot.task.spec.TaskHandler;
import mcbot.task.spec.TaskSpec;

import static org.junit.Assert.*;

public class SessionTaskCoordinatorListTest {
    private static final String MOVEMENT = "movement";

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

    @Test
    public void listShowsEveryOriginQueueOnOneCoordinator() {
        var coordinator = new SessionTaskCoordinator(List.of(workHandler()));
        var behavior = coordinator.create(TaskOrigin.BEHAVIOR, new Work(MOVEMENT));
        var query = coordinator.create(TaskOrigin.QUERY, new Work());

        var views = coordinator.list();

        assertEquals(3, views.size());
        assertEquals(1, views.get(TaskOrigin.BEHAVIOR).queued().size());
        assertEquals(behavior.id(), views.get(TaskOrigin.BEHAVIOR).queued().get(0).id());
        assertTrue(views.get(TaskOrigin.BEHAVIOR).running().isEmpty());

        assertEquals(1, views.get(TaskOrigin.QUERY).queued().size());
        assertEquals(query.id(), views.get(TaskOrigin.QUERY).queued().get(0).id());
        assertTrue(views.get(TaskOrigin.QUERY).running().isEmpty());

        var hook = views.get(TaskOrigin.HOOK);
        assertTrue(hook.running().isEmpty());
        assertTrue(hook.queued().isEmpty());
        assertTrue(hook.inactive().isEmpty());
    }
}