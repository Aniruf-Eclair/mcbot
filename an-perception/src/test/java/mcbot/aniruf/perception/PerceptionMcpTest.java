package mcbot.aniruf.perception;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Supplier;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.common.domain.VecCoords;
import mcbot.common.spatial.LookOrientation;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.common.tool.ToolGuard;
import mcbot.common.tool.ToolThread;
import mcbot.mcp.catalog.ToolSelection;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.mcp.exception.McpException;
import mcbot.mcp.wire.ModJson;
import mcbot.aniruf.perception.mcp.PerceptionMcpController;
import mcbot.aniruf.perception.look.LookControl;
import mcbot.aniruf.perception.look.domain.LookAtResult;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.survey.PerceptionSurvey;
import mcbot.aniruf.perception.survey.domain.PerceptionParam;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.mcp.registry.McpToolRegistry;
import mcbot.platform.console.ConsoleMcpWiring;
import org.junit.Test;

public class PerceptionMcpTest extends ObservationFixture {
    private static final String TOOL = "perception";
    private final LinkedBlockingQueue<Runnable> serverTasks = new LinkedBlockingQueue<>();
    private final McpToolDispatcher.Session session = new McpToolDispatcher.Session() {
        @Override public <T> CompletableFuture<T> submit(Supplier<T> operation) {
            return CompletableFuture.supplyAsync(operation, serverTasks::add);
        }
        @Override public Executor worker() { throw new AssertionError("Expected a tick submission"); }
    };

    private McpToolDispatcher dispatcher(AnirufQueryQueue requests) {
        return dispatcher(requests, null);
    }

    private McpToolDispatcher dispatcher(AnirufQueryQueue requests, LookControl<PerceptionResult> control) {
        var controller = new PerceptionMcpController(requests, queries, new SceneReferenceResolver(), control);
        var registry = ConsoleMcpWiring.worldRegistry(null, getClass().getClassLoader(),
                type -> type == PerceptionMcpController.class ? controller : null);
        var entry = registry.find(TOOL);
        assertNotNull(entry);
        assertNull(registry.find("observe_environment"));
        assertEquals(ToolGuard.COMPANION, entry.meta().guard());
        assertEquals(ToolThread.TICK, entry.meta().thread());
        var dispatcher = new McpToolDispatcher(registry, session);
        var catalog = dispatcher.snapshot();
        assertEquals(Group.SENSE, catalog.getTools().get(TOOL).getContributionGroup());
        assertEquals(Set.of(TOOL), catalog.getTools().keySet());
        return dispatcher;
    }

    @Test public void registersPerceptionSkillFromClasspath() {
        var registry = ConsoleMcpWiring.worldRegistry(null, getClass().getClassLoader(),
                type -> type == PerceptionMcpController.class ? new PerceptionMcpController(queue, queries) : null);
        assertSkill(registry, TOOL);
        var tool = registry.worldDefinitions().get(TOOL);
        assertTrue(tool.getSkill().contains("\"sections\""));
    }

    @Test public void modelCatalogHasRealNamesAndOnlyRequiresSections() throws Exception {
        try (var dispatcher = dispatcher(queue)) {
            var tool = dispatcher.snapshot().getTools().get(TOOL);
            var schema = ModJson.toTree(tool.getInputSchema()).getAsJsonObject();
            assertEquals(Set.of("sections", "radius", "direction", "x", "y", "z", "look_at"),
                    schema.getAsJsonObject("properties").keySet());
            assertEquals(ModJson.toTree(List.of("sections")), schema.get("required"));
            var target = schema.getAsJsonObject("properties").getAsJsonObject("look_at");
            assertEquals(Set.of("yaw", "pitch", "x", "y", "z", "reference_id"),
                    target.getAsJsonObject("properties").keySet());
            assertFalse(target.has("required"));
            var result = success(model(dispatcher, Map.of("sections", List.of("nearby"))));
            assertEquals(ModJson.toTree(List.of("nearby")), result.getAsJsonObject("applied").get("sections"));
            assertEquals(12, result.getAsJsonObject("applied").get("radius").getAsDouble(), 0);
            assertTrue(result.getAsJsonArray("issues").isEmpty());
            assertFalse(result.getAsJsonArray("nearby").isEmpty());
            assertFalse(result.has("body"));
        }
    }

    @Test public void explicitlyTurnsOnlyAfterObservationValidationAndSamplesTheNewPose() throws Exception {
        int[] calls = {0};
        try (var dispatcher = dispatcher(queue, (target, sample) -> {
            assertSame(server, Thread.currentThread());
            assertEquals(-90., target.getYaw(), 0);
            assertEquals(-15., target.getPitch(), 0);
            calls[0]++;
            yaw = -90f;
            pitch = -15f;
            return sample.apply(new LookAtResult(true, yaw, pitch));
        })) {
            var look = Map.of("yaw", -90, "pitch", -15);
            assertError(model(dispatcher, Map.of("sections", List.of("block"), "look_at", look)), McpException.INVALID_ARGUMENT);
            assertError(model(dispatcher, Map.of("sections", List.of("visible"), "radius", 33, "look_at", look)),
                    McpException.INVALID_ARGUMENT);
            assertEquals(0, calls[0]);
            var unchanged = success(model(dispatcher, Map.of("sections", List.of("visible"), "direction", "forward")));
            assertFalse(unchanged.has("look_at"));
            assertFalse(unchanged.getAsJsonObject("surroundings").get("turned").getAsBoolean());
            assertEquals(0, calls[0]);
            var changed = success(model(dispatcher, Map.of("sections", List.of("visible", "body"), "look_at", look,
                    "direction", "forward")));
            assertEquals(1, calls[0]);
            assertEquals(-90f, changed.getAsJsonObject("body").get("yaw").getAsFloat(), 0);
            assertEquals(-15f, changed.getAsJsonObject("body").get("pitch").getAsFloat(), 0);
            assertEquals(-90f, changed.getAsJsonObject("look_at").get("yaw").getAsFloat(), 0);
            assertEquals(-15f, changed.getAsJsonObject("look_at").get("pitch").getAsFloat(), 0);
            assertTrue(changed.getAsJsonObject("look_at").get("turned").getAsBoolean());
            assertTrue(changed.getAsJsonObject("surroundings").get("turned").getAsBoolean());
            assertFalse(changed.getAsJsonArray("visible_entities").isEmpty());
        }
        try (var dispatcher = dispatcher(queue)) {
            assertError(model(dispatcher, Map.of("sections", List.of("visible"), "look_at", Map.of("yaw", 30))),
                    McpException.INVALID_STATE);
        }
    }

    @Test public void observedEntitiesKeepOwnLookDistinctFromRelativePosition() throws Exception {
        positions.put(seen, VecCoords.of(0, 1, 4));
        try (var dispatcher = dispatcher(queue)) {
            var args = Map.<String, Object>of("sections", List.of("nearby", "visible"));
            fieldEntityHit = new VisionEntityHit(seen, 4, positions.get(seen), null,
                    LookOrientation.fromAngles(90, -30));
            var rows = success(model(dispatcher, args)).getAsJsonArray("visible_entities");
            var visible = rows.get(0).getAsJsonObject();
            assertEquals("VISIBLE", visible.get("visibility").getAsString());
            assertEquals("AHEAD", visible.get("direction").getAsString());
            var look = visible.getAsJsonObject("look");
            assertEquals(90, look.get("yaw").getAsFloat(), 0);
            assertEquals(-30, look.get("pitch").getAsFloat(), 0);
            var vector = look.getAsJsonObject("vector");
            double x = vector.get("x").getAsDouble();
            double y = vector.get("y").getAsDouble();
            double z = vector.get("z").getAsDouble();
            assertEquals(-Math.sqrt(3) / 2, x, 1e-12);
            assertEquals(0.5, y, 1e-12);
            assertEquals(0, z, 0);
            assertEquals(1, x * x + y * y + z * z, 1e-12);
            assertTrue(rows.size() > 1);
            var unseen = rows.get(1).getAsJsonObject();
            assertEquals("NOT_OBSERVED", unseen.get("visibility").getAsString());
            assertFalse(unseen.has("look"));

            fieldEntityHit = new VisionEntityHit(seen, 4, positions.get(seen));
            var legacy = success(model(dispatcher, args)).getAsJsonArray("visible_entities").get(0).getAsJsonObject();
            assertEquals("AHEAD", legacy.get("direction").getAsString());
            assertFalse(legacy.has("look"));
        }
    }

    @Test public void missingAndEmptySectionsActuallySampleTheDefaultsAndReportWhy() throws Exception {
        try (var dispatcher = dispatcher(queue)) {
            for (var missing : List.of(true, false)) {
                var result = success(model(dispatcher, missing ? Map.of() : Map.of("sections", List.of())));
                assertEquals(ModJson.toTree(List.of("body", "nearby", "visible")),
                        result.getAsJsonObject("applied").get("sections"));
                assertEquals(12, result.getAsJsonObject("applied").get("radius").getAsDouble(), 0);
                assertIssue(result, "sections", missing ? "MISSING" : "EMPTY");
                assertTrue(result.has("body"));
                assertFalse(result.getAsJsonArray("nearby").isEmpty());
                assertFalse(result.getAsJsonArray("visible_entities").isEmpty());
                assertFalse(result.has("block"));
            }
        }
    }

    @Test public void preservesCommonCorrectionsAndReportsThemWithoutEchoingInputs() throws Exception {
        try (var dispatcher = dispatcher(queue)) {
            var result = success(model(dispatcher, Map.of("sectons", List.of("neaby"), "radius", "8")));
            var applied = result.getAsJsonObject("applied");
            assertEquals(ModJson.toTree(List.of("nearby")), applied.get("sections"));
            assertEquals(8, applied.get("radius").getAsDouble(), 0);
            assertIssue(result, "sections", "CORRECTED");
            assertIssue(result, "radius", "CORRECTED");
            assertFalse(result.toString().contains("neaby"));
        }
    }

    @Test public void acceptsStructuredSectionsAndBoundsRepeatedIssues() throws Exception {
        try (var dispatcher = dispatcher(queue)) {
            var request = new com.google.gson.JsonArray();
            request.add("body");
            for (int i = 0; i < 100; i++) request.add("wrong");
            var result = success(model(dispatcher, Map.of("sections", request.toString())));
            assertEquals(ModJson.toTree(List.of("body")), result.getAsJsonObject("applied").get("sections"));
            assertIssue(result, "sections", "CORRECTED");
            assertIssue(result, "sections", "UNKNOWN_SECTION");
            assertEquals(2, result.getAsJsonArray("issues").size());
            assertTrue(result.has("body"));
        }
    }

    @Test public void keepsSampledResultsWhenOtherSectionsCannotRun() throws Exception {
        try (var dispatcher = dispatcher(queue)) {
            var args = Map.of("sections", List.of("not_a_section", "nearby", "block", "nearby"),
                    "x", 2, "z", 5, "direction", "forward");
            var result = success(model(dispatcher, args));
            assertEquals(ModJson.toTree(List.of("nearby")), result.getAsJsonObject("applied").get("sections"));
            assertEquals(Set.of("sections", "radius"), result.getAsJsonObject("applied").keySet());
            assertIssue(result, "sections", "UNKNOWN_SECTION");
            assertIssue(result, "sections", "DUPLICATE");
            assertIssue(result, "direction", "IGNORED");
            assertIssue(result, "block", "INCOMPLETE_COORDINATES");
            assertFalse(result.toString().contains("not_a_section"));
            assertFalse(result.getAsJsonArray("nearby").isEmpty());
            assertFalse(result.has("block"));
            assertEquals(0, inspections);
        }
    }

    @Test public void rejectsUnrecoverableArgumentsWithoutSampling() throws Exception {
        try (var dispatcher = dispatcher(queue)) {
            for (var args : List.of(Map.of("sections", List.of("unknown", "invalid")),
                    Map.of("sections", List.of("block")), Map.of("sections", List.of("block", "invalid"), "x", 3),
                    Map.of("sections", List.of("body"), "radius", "invalid"),
                    Map.of("sections", List.of("body"), "radius", 0),
                    Map.of("sections", List.of("body"), "radius", 33), Map.of("unrelated", true))) {
                assertError(model(dispatcher, args), McpException.INVALID_ARGUMENT);
            }
            assertEquals(0, bodyReads + inspections + scans);
        }
    }

    @Test public void externalMcpRecoversWithoutChangingSuppliedArguments() throws Exception {
        try (var dispatcher = dispatcher(queue)) {
            var raw = ModJson.toTree(Map.of("arguments", Map.of("sections", List.of("block", "unknown"),
                    "x", 0, "y", 0, "z", 0))).getAsJsonObject();
            var original = raw.deepCopy();
            var result = success(run(() -> dispatcher.call(raw, TOOL, null).result()));
            assertEquals(original, raw);
            assertIssue(result, "sections", "UNKNOWN_SECTION");
            assertTrue(result.has("block"));
            assertEquals(ModJson.toTree(List.of("block")), result.getAsJsonObject("applied").get("sections"));
        }
    }

    @Test public void returnsReferenceIdsFromNearbyAndVisible() throws Exception {
        var param = PerceptionSurvey.validate(new PerceptionParam(
                List.of(PerceptionSection.nearby, PerceptionSection.visible), null, null, null, null, null));
        var future = queue.submit(queries.survey(new mcbot.aniruf.perception.scene.SceneReferenceResolver()), param);
        for (long tick = 10; !future.isDone(); tick++) queue.tick(tick);
        var result = future.join();
        assertFalse(result.getNearby().isEmpty());
        assertTrue(result.getNearby().get(0).getReferenceId().matches("obs_[A-Za-z0-9_-]{16}"));
    }

    @Test public void missingCompanionProducesAnError() throws Exception {
        var binding = new java.util.concurrent.atomic.AtomicReference<AnirufRef>();
        try (var requests = new AnirufQueryQueue(() -> Optional.ofNullable(binding.get()));
             var dispatcher = dispatcher(requests)) {
            assertError(model(dispatcher, Map.of("sections", List.of("body"))), "aniruf.invalid_state");
        }
    }

    private long frame = 10;

    private JsonObject model(McpToolDispatcher dispatcher, Map<String, ?> args) throws Exception {
        var selected = new ToolSelection(dispatcher.snapshot(), tool -> tool.getContributionGroup() == Group.SENSE);
        return run(() -> dispatcher.callModel(selected, TOOL, args).result());
    }

    private JsonObject run(Supplier<JsonObject> operation) throws Exception {
        var pending = CompletableFuture.supplyAsync(operation);
        long deadline = System.nanoTime() + SECONDS.toNanos(3);
        while (!pending.isDone() && System.nanoTime() < deadline) {
            var task = serverTasks.poll(1, MILLISECONDS);
            if (task != null) task.run();
            queue.tick(frame++);
        }
        return pending.get(1, SECONDS);
    }

    private static JsonObject success(JsonObject result) {
        assertFalse(result.toString(), result.has("isError"));
        return ModJson.parseObject(content(result));
    }

    private static void assertIssue(JsonObject result, String field, String reason) {
        assertTrue(result.toString(), result.getAsJsonArray("issues")
                .contains(ModJson.toTree(Map.of("field", field, "reason", reason))));
    }

    private static void assertError(JsonObject result, String code) {
        assertTrue(result.toString(), result.has("isError") && result.get("isError").getAsBoolean());
        assertEquals(code, result.getAsJsonObject("_meta").getAsJsonObject("mcbot/error").get("code").getAsString());
    }

    private static String content(JsonObject result) {
        return result.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString();
    }

    private static void assertSkill(McpToolRegistry registry, String name) {
        var definition = registry.worldDefinitions().get(name);
        assertNotNull(definition.getSkill());
        var meta = registry.find(name).schema().getAsJsonObject("_meta");
        assertEquals(definition.getSkill(), meta.get("mcbot/skill").getAsString());
        String summary = definition.getSkill().lines().filter(line -> !line.isBlank()).findFirst().orElseThrow().strip();
        assertEquals(summary, definition.getDescription());
    }
}
