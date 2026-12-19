package mcbot.aniruf.behavior.runtime;

import static mcbot.aniruf.behavior.runtime.enums.BehaviorResidency.QUEUED;
import static mcbot.aniruf.behavior.runtime.enums.BehaviorTickStatus.RUNNING;
import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import mcbot.aniruf.behavior.runtime.domain.BehaviorSubmitParam;
import mcbot.aniruf.behavior.runtime.domain.BehaviorTickParam;
import mcbot.aniruf.behavior.runtime.enums.BehaviorTickStatus;
import mcbot.aniruf.motion.scheduler.AnirufActionScheduler;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.aniruf.query.QueryStep;
import mcbot.common.aniruf.AnirufParam;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.platform.api.entity.EntityRef;
import mcbot.task.scheduler.SessionTaskCoordinator;
import mcbot.task.scheduler.TaskOrigin;
import mcbot.task.scheduler.TaskQueue;
import mcbot.task.spec.TaskHandler;
import org.junit.Test;

public class SharedSessionTaskCoordinatorTest {
    @Test
    public void behaviorAndQueryShareOneCoordinatorList() {
        var self = new AnirufRef(new EntityRef(UUID.randomUUID(), "shared"));
        var binding = new AtomicReference<>(self);
        var behaviorHost = new AtomicReference<BehaviorRuntime>();
        var handlers = new ArrayList<TaskHandler<?>>();
        handlers.addAll(AnirufQueryQueue.taskHandlers());
        handlers.addAll(BehaviorRuntime.taskHandlers(behaviorHost));
        var coordinator = new SessionTaskCoordinator(handlers);
        var queries = new AnirufQueryQueue(() -> Optional.of(binding.get()), coordinator);
        var session = stubSession(self);
        var behavior = new BehaviorRuntime(session, new AnirufActionScheduler(), coordinator);
        behaviorHost.set(behavior);
        var submit = new BehaviorSubmitParam();
        submit.setResidency(QUEUED);
        submit.setResources(Set.of("movement"));
        submit.setPriority(TaskQueue.Priority.NORMAL);
        var queued = behavior.submit(new BehaviorJob() {
            @Override public BehaviorTickStatus tick(BehaviorTickParam context, AnirufActionScheduler actions) {
                return RUNNING;
            }
        }, submit);
        assertTrue(Boolean.TRUE.equals(queued.getAccepted()));
        queries.submit(ignored -> frame -> QueryStep.defer(), new AnirufParam() {});

        var views = coordinator.list();
        assertEquals(1, views.get(TaskOrigin.BEHAVIOR).queued().size());
        assertEquals(1, views.get(TaskOrigin.QUERY).queued().size());
    }

    private static AnirufSession stubSession(AnirufRef bound) {
        return new AnirufSession() {
            private AnirufTickDriver driver = AnirufTickDrivers.noOp();

            @Override public Optional<AnirufRef> bound() {
                return Optional.of(bound);
            }

            @Override public void bind(EntityRef controlledBody) {}

            @Override public void clear() {}

            @Override public void tick() {}

            @Override public void setTickDriver(AnirufTickDriver driver) {
                this.driver = driver;
            }

            @Override public AnirufTickDriver tickDriver() {
                return driver;
            }
        };
    }
}