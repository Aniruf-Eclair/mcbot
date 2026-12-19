package mcbot.aniruf.perception;

import java.util.Optional;
import mcbot.aniruf.perception.common.PerceptionQueries;
import mcbot.aniruf.perception.events.PerceptionMemory;
import mcbot.platform.api.world.environment.domain.ClimateResult;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import mcbot.aniruf.perception.lua.PerceptionLuaController;
import mcbot.aniruf.perception.look.domain.LookAtParam;
import mcbot.aniruf.perception.look.domain.LookAtResult;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.mcp.PerceptionMcpController;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.tool.ToolGuard;
import mcbot.common.tool.ToolThread;
import mcbot.lua.contrib.LuaToolContributions;
import mcbot.mcp.wire.ModJson;
import mcbot.platform.console.ConsoleMcpWiring;
import org.junit.Test;

public class PerceptionLuaTest extends ObservationFixture {
    private final ClassLoader loader = getClass().getClassLoader();
    private final PerceptionMcpController controller = new PerceptionMcpController(queue, queries);
    private final LuaToolContributions contributions = LuaToolContributions.load(loader);

    @Test public void catalogSharesMcpSkillSchemaAndObservationRelations() {
        var mcp = ConsoleMcpWiring.worldRegistry(null, loader,
                type -> type == PerceptionMcpController.class ? controller : null);
        var lua = contributions.catalogRegistry(type -> null);
        var entry = lua.luaEntries().stream().filter(it -> it.meta().name().equals("perception"))
                .findFirst().orElseThrow();
        assertEquals(PerceptionLuaController.class, entry.method().getDeclaringClass());
        assertEquals(ToolThread.TICK, entry.meta().thread());
        assertEquals(ToolGuard.COMPANION, entry.meta().guard());
        var definition = mcp.worldDefinitions().get("perception");
        assertEquals(definition.getDescription(), entry.meta().description());
        assertEquals(definition.getSkill(), lua.readLuaToolSkill("perception"));
        var original = mcp.find("perception");
        assertEquals(original.method().getAnnotation(InfoMethod.class), entry.method().getAnnotation(InfoMethod.class));
        assertArrayEquals(original.method().getParameterAnnotations(), entry.method().getParameterAnnotations());
        var schema = entry.schema().getAsJsonObject("inputSchema");
        assertEquals(original.schema().get("inputSchema"), schema);
        assertEquals(Set.of("sections", "radius", "direction", "x", "y", "z", "look_at"),
                schema.getAsJsonObject("properties").keySet());
        assertEquals(ModJson.toTree(List.of("sections")), schema.get("required"));
    }

    @Test public void bindsWorldPointAndObservationReferenceWithoutInventingATurn() throws Exception {
        var received = new java.util.ArrayList<LookAtParam>();
        var enabled = new PerceptionMcpController(queue, queries, new SceneReferenceResolver(), (param, sample) -> {
            received.add(param);
            return sample.apply(new LookAtResult(false, yaw, pitch));
        });
        var lua = contributions.worldRegistry(type -> type == PerceptionLuaController.class ? enabled : null,
                (entry, args) -> entry.invoke(args, ModJson.toMap(args)), type -> null);
        long tick = 10;
        for (var target : List.of(Map.of("x", 1, "y", 2, "z", 3), Map.of("reference_id", "obs_test"))) {
            var request = ModJson.toTree(Map.of("sections", List.of("visible"), "look_at", target)).getAsJsonObject();
            var future = (CompletableFuture<?>) lua.callLuaTool("perception", request);
            for (int i = 0; i < 10 && !future.isDone(); i++) queue.tick(tick++);
            var result = (PerceptionResult) future.get(1, SECONDS);
            assertFalse(result.getLookAt().isTurned());
            assertFalse(result.getSurroundings().isTurned());
            assertNull(result.getApplied().getX());
        }
        assertEquals(List.of(new LookAtParam(null, null, 1., 2., 3., null),
                new LookAtParam(null, null, null, null, null, "obs_test")), received);
    }

    @Test public void optionalEnvironmentAndEventsShareTheLuaQueue() throws Exception {
        var weather = new ClimateResult(TerrainStatus.LOADED, "minecraft:forest", .7f, true, 15, false, false, "none");
        try (var events = new PerceptionMemory(listener -> () -> {})) {
            var operations = new PerceptionQueries(posture, vision, this::query, entities, this, this::inspect, ray -> {
                assertEquals(16., ray.getMaxRange(), 0.);
                return new RaycastResult(RaycastHitKind.MISS, ray.getFrom(), 0, Optional.empty(), Optional.empty());
            }, at -> weather, events);
            var tools = new PerceptionMcpController(queue, operations);
            var lua = contributions.worldRegistry(type -> type == PerceptionLuaController.class ? tools : null,
                    (entry, args) -> entry.invoke(args, ModJson.toMap(args)), type -> null);
            var request = ModJson.toTree(Map.of("sections", List.of("environment", "events", "climate", "groups", "drops"),
                    "radius", 32)).getAsJsonObject();
            var future = (CompletableFuture<?>) lua.callLuaTool("perception", request);
            for (long tick = 10; tick < 100 && !future.isDone(); tick++) {
                queue.tick(tick);
                Thread.sleep(2);
            }
            var result = (PerceptionResult) future.get(1, SECONDS);
            assertEquals(weather, result.getClimate());
            assertEquals(weather, result.getEnvironment().getClimate());
            assertTrue(result.getEvents().getSounds().isEmpty());
            assertEquals(4, result.getGroups().getSampleTicks().size());
            assertEquals("minecraft:apple", result.getDrops().getItems().get(0).getItemId());
            assertTrue(result.getNearby().isEmpty());
            assertEquals(0, scans);
        }
    }

    @Test public void luaInvocationQueuesSurveyOnBoundController() throws Exception {
        var lua = contributions.worldRegistry(type -> type == PerceptionLuaController.class ? controller : null,
                (entry, args) -> entry.invoke(args, ModJson.toMap(args)), type -> null);
        var request = ModJson.toTree(Map.of("sections", List.of("body", "visible"))).getAsJsonObject();
        var future = (CompletableFuture<?>) lua.callLuaTool("perception", request);
        assertFalse(future.isDone());
        for (long tick = 10; tick < 60 && !future.isDone(); tick++) queue.tick(tick);
        var result = (PerceptionResult) future.get(1, SECONDS);
        assertNotNull(result.getBody());
        assertFalse(result.getVisibleEntities().isEmpty());
        assertNotNull(result.getVisibleEntities().get(0).getReferenceId());
        assertTrue(result.getNearby().isEmpty());
    }
}
