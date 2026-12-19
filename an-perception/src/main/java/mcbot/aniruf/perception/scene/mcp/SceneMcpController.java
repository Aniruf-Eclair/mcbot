package mcbot.aniruf.perception.scene.mcp;

import java.util.concurrent.CompletableFuture;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import mcbot.mcp.annotation.McpTool;
import mcbot.aniruf.perception.scene.SceneQuery;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.scene.domain.SceneObservationParam;
import mcbot.aniruf.perception.scene.domain.SceneObservationResult;

@McpTool.Group
@RequiredArgsConstructor
public final class SceneMcpController {
    private final AnirufQueryQueue queue;
    private final SceneQuery scene;
    private final SceneReferenceResolver references;

    public SceneMcpController(AnirufQueryQueue queue, SceneQuery scene) {
        this(queue, scene, new SceneReferenceResolver());
    }

    /** Dev and in-process use; not registered for public chat models. */
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public CompletableFuture<SceneObservationResult> observeEnvironment() {
        return queue.submit(scene.observation(references), new SceneObservationParam());
    }
}
