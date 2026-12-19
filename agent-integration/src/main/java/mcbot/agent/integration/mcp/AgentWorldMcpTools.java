package mcbot.agent.integration.mcp;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.Function;
import mcbot.aniruf.behavior.move.MoveBehavior;
import mcbot.aniruf.behavior.move.mcp.MoveMcpController;
import mcbot.aniruf.perception.common.PerceptionQueries;
import mcbot.aniruf.perception.look.LookControl;
import mcbot.aniruf.perception.mcp.PerceptionMcpController;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.mcp.task.TaskQueueMcpController;
import mcbot.task.scheduler.SessionTaskCoordinator;

/** In-process agent MCP targets from session ports; no loader-specific types. */
public final class AgentWorldMcpTools {
    private AgentWorldMcpTools() {}

    public static Function<Class<?>, Object> table(
            AnirufQueryQueue queue,
            PerceptionQueries perception,
            SceneReferenceResolver sceneReferences,
            LookControl<?> lookControl,
            MoveBehavior moves,
            Executor serverThread,
            SessionTaskCoordinator tasks) {
        Map<Class<?>, Object> instances = new HashMap<>();
        if (queue != null && perception != null) {
            var references = sceneReferences == null ? new SceneReferenceResolver() : sceneReferences;
            @SuppressWarnings("unchecked")
            var look = (LookControl<PerceptionResult>) lookControl;
            instances.put(PerceptionMcpController.class,
                    new PerceptionMcpController(queue, perception, references, look));
        }
        if (moves != null && serverThread != null) {
            instances.put(MoveMcpController.class, new MoveMcpController(moves, serverThread));
        }
        if (tasks != null) {
            instances.put(TaskQueueMcpController.class, new TaskQueueMcpController(tasks));
        }
        return instances::get;
    }
}