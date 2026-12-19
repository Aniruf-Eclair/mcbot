package mcbot.aniruf.behavior.runtime;

import mcbot.aniruf.perception.survey.SelfSurvey;
import mcbot.aniruf.status.StatusQuery;
import mcbot.platform.api.aniruf.status.domain.AnirufStatusResult;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import mcbot.platform.api.aniruf.inventory.equipment.domain.AnirufReadEquipmentResult;
import mcbot.platform.api.aniruf.inventory.mainhand.domain.AnirufReadMainHandResult;
import mcbot.platform.api.aniruf.inventory.offhand.domain.AnirufReadOffhandResult;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.detail.domain.EntityEffectView;
import mcbot.platform.api.entity.detail.domain.EntityEquipmentView;
import mcbot.platform.api.entity.detail.domain.EntityGeometryView;
import mcbot.aniruf.perception.events.PerceptionMemory;
import mcbot.platform.api.server.perception.PerceptionEvents;
import mcbot.platform.api.server.perception.domain.PerceptionFact;
import mcbot.platform.api.world.environment.domain.ClimateResult;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.Assert.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.util.Base64;
import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.catalog.mapper.AgentCatalogMapper;
import mcbot.agent.integration.chat.AgentChat;
import mcbot.agent.integration.mcp.AgentVision;
import mcbot.agent.integration.mcp.IdleVision;
import mcbot.aniruf.perception.survey.PassiveSenses;
import mcbot.agent.integration.lua.QueuedPublicChatLua;
import mcbot.agent.integration.workspace.AgentWorkspace;
import mcbot.agent.provider.CatalogQueryModelClient;
import mcbot.agent.runtime.QueryLoop;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.agent.runtime.QueryOptions;
import mcbot.agent.runtime.port.QueryToolExecutor;
import mcbot.agent.tool.ToolCatalog;
import mcbot.agent.tool.domain.ToolPolicyParam;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.aniruf.behavior.move.enums.MoveOutcome;
import mcbot.aniruf.behavior.move.mcp.MoveMcpController;
import mcbot.aniruf.perception.common.PerceptionQueries;
import mcbot.aniruf.perception.mcp.PerceptionMcpController;
import mcbot.aniruf.perception.scene.domain.SceneReferenceParam;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.vision.VisionQuery;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.spatial.LookOrientation;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.mcp.wire.ModJson;
import mcbot.platform.api.block.BlockRead;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.block.domain.BlockDetailView;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.player.PlayerRef;
import mcbot.platform.api.server.ServerIdleWindow;
import mcbot.platform.api.entity.vision.VisionCapture;
import mcbot.platform.api.entity.vision.VisionRead;
import mcbot.platform.api.entity.vision.domain.VisionCaptureMark;
import mcbot.platform.api.entity.vision.domain.VisionCaptureResult;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionContact;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.server.ServerChatOutput;
import mcbot.platform.api.server.event.PlayerJoined;
import mcbot.platform.api.server.event.PlayerPublicChat;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryResult;
import mcbot.platform.api.world.entities.domain.WorldEntityRefEntry;
import mcbot.platform.api.world.raycast.WorldRaycastRead;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import mcbot.platform.console.ConsoleMcpWiring;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** A loopback provider, real tick dispatch, shared observation references and the movement physics fixture. */
public class LuaAgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private final MoveWorld world = new MoveWorld();
    private final WalkSession body = world.body;
    private final EntityRef sheep = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
    private Supplier<List<VisionEntityHit>> hits;
    private List<VisionContact> observations = List.of();
    private List<VisionBlockHit> blocks = List.of();
    private BlockRead cells = world;
    private WorldRaycastRead rays = ray -> new RaycastResult(RaycastHitKind.MISS, ray.getFrom(), 0,
            Optional.empty(), Optional.empty());
    private final PlayerRef player = new PlayerRef(new EntityRef(UUID.randomUUID(), WalkSession.WORLD));
    private final LinkedBlockingQueue<Runnable> server = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<HttpExchange> inbox = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<String> screen = new LinkedBlockingQueue<>();
    private AgentWorkspace workspace;
    private AgentChat chat;
    private McpToolDispatcher dispatcher;
    private CompletableFuture<?> pending = CompletableFuture.completedFuture(null);
    private HttpServer provider;
    private HttpExchange request;
    private Path root;
    private JsonArray messages;
    private String system;
    private PassiveSenses idle;
    private final Map<EntityRef, AnirufItemStackView> drops = new java.util.HashMap<>();
    private final EntityDetailRead details = new EntityDetailRead() {
        @Override public EntityGeometryView geometry(EntityRef ref) { return world.geometry(ref); }
        @Override public Optional<List<EntityEffectView>> effects(EntityRef ref) {
            return Optional.of(List.of(new EntityEffectView("minecraft:speed", 1, 25, false, true, true)));
        }
        @Override public Optional<EntityEquipmentView> equipment(EntityRef ref) { throw new AssertionError(); }
        @Override public Optional<AnirufItemStackView> droppedItem(EntityRef ref) {
            return Optional.ofNullable(drops.get(ref));
        }
    };

    private static AnirufItemStackView stack(String id) {
        var stack = new AnirufItemStackView();
        stack.setItemId(id);
        stack.setCount(1);
        stack.setTagged(true);
        return stack;
    }

    private SelfSurvey selfSurvey() {
        var status = new StatusQuery(self -> {
            var result = new AnirufStatusResult();
            result.setHealth(12f);
            result.setMaxHealth(20f);
            result.setArmorValue(7);
            result.setFoodLevel(6);
            result.setSaturationLevel(.4f);
            result.setAirSupply(270);
            result.setMaxAirSupply(300);
            return result;
        }, details);
        return new SelfSurvey(status, world, self -> {
            var hand = new AnirufReadMainHandResult();
            hand.setStack(stack("minecraft:torch"));
            return hand;
        }, self -> {
            var hand = new AnirufReadOffhandResult();
            hand.setStack(stack("minecraft:bread"));
            return hand;
        }, self -> {
            var worn = new AnirufReadEquipmentResult();
            worn.setFeet(stack("minecraft:iron_boots"));
            return worn;
        });
    }
    private PerceptionEvents.Listener eventListener;
    private final PerceptionMemory eventMemory = new PerceptionMemory(listener -> {
        eventListener = listener;
        return () -> eventListener = null;
    });
    private VisionCapture renderer = param -> { throw new AssertionError("Image input must be explicitly enabled"); };
    private volatile boolean holdImageVerification;

    @Before public void open() throws Exception {
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/v1/chat/completions", inbox::add);
        provider.start();
        var catalog = temporary.newFolder("catalog").toPath();
        root = temporary.newFolder("world").toPath();
        var url = "http://127.0.0.1:" + provider.getAddress().getPort();
        var slot = AgentCatalogDocuments.slot("test-only", url, "qwen-test", false, false);
        new AgentCatalogMapper(catalog).save(AgentCatalogDocuments.of(
                AgentProvider.BAILIAN.id(), Map.of(AgentProvider.BAILIAN, slot), false, true, 0L));

        var point = VecCoords.of(4.5, 64, .5);
        body.entityPositions.put(sheep, point);
        hits = () -> List.of(new VisionEntityHit(sheep, 4., point));
        VisionRead sensor = param -> {
            if (param.getBlockTarget() != null) {
                return new VisionQueryResult(VecCoords.of(body.x, 65.62, body.z), body.yaw, body.pitch,
                        Optional.empty(), List.of(), blocks.stream()
                        .filter(row -> row.getBlock().equals(param.getBlockTarget())).toList());
            }
            var sample = new VisionQueryResult(VecCoords.of(body.x, 65.62, body.z),
                    body.yaw, body.pitch, Optional.empty(), hits.get(), blocks.stream()
                    .limit(param.getMaxBlockHits() == null ? 0 : param.getMaxBlockHits()).toList());
            if (param.getMargin() != null) {
                sample.supplement().setContacts(observations);
                sample.supplement().setObserverVelocity(VecCoords.of(0, 0, 0));
            }
            return sample;
        };
        var vision = new VisionQuery(sensor);
        var adapter = new IdleVision();
        var queries = new PerceptionQueries(new PostureQuery(body, world), vision, param ->
                new WorldEntitiesQueryResult(body.entityPositions.entrySet().stream()
                        .map(row -> new WorldEntityRefEntry(row.getKey(), Optional.of(row.getValue()))).toList()),
                body, details, ref -> cells.inspect(ref), ray -> rays.cast(ray),
                at -> new ClimateResult(TerrainStatus.LOADED, "minecraft:plains", .8f, true, 12, true, false, "rain"),
                eventMemory, selfSurvey());
        idle = new PassiveSenses(body, body, sensor, queries.getMemory(), adapter::accept);
        var controllers = Map.of(PerceptionMcpController.class, new PerceptionMcpController(
                body.queries, queries, body.references), MoveMcpController.class,
                new MoveMcpController(body.behavior, server::add));
        var registry = ConsoleMcpWiring.agentRegistry(command -> { throw new AssertionError(); },
                getClass().getClassLoader(), controllers::get);
        dispatcher = new McpToolDispatcher(registry, new McpToolDispatcher.Session() {
            @Override public <T> CompletableFuture<T> submit(Supplier<T> operation) {
                return CompletableFuture.supplyAsync(() -> {
                    var result = operation.get();
                    if (result instanceof CompletableFuture<?> ticket) pending = ticket;
                    return result;
                }, server::add);
            }
            @Override public Executor worker() { throw new AssertionError("Expected tick dispatch"); }
        });
        assertEquals(Set.of("perception", "move_to", "walk", "run_command"), dispatcher.snapshot().getTools().keySet());
        workspace = AgentWorkspace.openWorld(catalog, root, dispatcher,
                new AgentVision(task -> {
                    if (!holdImageVerification) server.add(task);
                }, body, body, () -> body.time, param -> renderer.capture(param), adapter));
        chat = new AgentChat(workspace, server::add, new ServerChatOutput() {
            @Override public void companion(String text) { screen.add(text); }
            @Override public void system(String text) { screen.add(text); }
        }, null, null, new QueuedPublicChatLua());
        chat.accept(new PlayerJoined(player));
    }

    @After public void close() {
        if (request != null) request.close();
        eventMemory.close();
        if (chat != null) chat.close();
        if (workspace != null) workspace.close();
        if (provider != null) provider.stop(0);
        world.close();
    }

    private JsonObject say(String text) throws Exception {
        chat.accept(new PlayerPublicChat(player, "Alice", text));
        return next();
    }

    private JsonObject next() throws Exception {
        long until = System.nanoTime() + SECONDS.toNanos(5);
        while (inbox.isEmpty() && System.nanoTime() < until) {
            var task = server.poll(1, MILLISECONDS);
            if (task != null) task.run();
            // HTTP scheduling delays must not age a completed observation.
            else if (pending.isDone()) continue;
            body.frame();
            body.travel();
            assertTrue(screen.toString(), screen.isEmpty());
        }
        request = inbox.remove();
        var payload = ModJson.parseObject(new String(request.getRequestBody().readAllBytes(), UTF_8));
        messages = payload.getAsJsonArray("messages");
        system = messages.get(0).getAsJsonObject().get("content").getAsString();
        return payload;
    }

    private void respond(Map<String, ?> message) throws Exception {
        byte[] data = ModJson.stringify(Map.of("choices", List.of(Map.of("message", message)))).getBytes(UTF_8);
        request.sendResponseHeaders(200, data.length);
        request.getResponseBody().write(data);
        request.close();
    }

    private JsonObject tool(String name, Map<String, ?> arguments) throws Exception {
        respond(Map.of("tool_calls", List.of(Map.of("id", "test-call",
                "function", Map.of("name", name, "arguments", arguments)))));
        next();
        var receipt = messages.get(messages.size() - 1).getAsJsonObject();
        assertEquals("tool", receipt.get("role").getAsString());
        assertEquals("test-call", receipt.get("tool_call_id").getAsString());
        assertEquals(name, receipt.get("name").getAsString());
        assertEquals("assistant", messages.get(messages.size() - 2).getAsJsonObject().get("role").getAsString());
        String text = receipt.get("content").getAsString();
        return ModJson.parseObject(text.replaceFirst("^\\[tool_error] ", ""));
    }

    private JsonObject script(String source) throws Exception {
        return tool("lua_execute", Map.of("source", source));
    }

    private String reply(String message) throws Exception {
        respond(Map.of("content", message));
        var task = server.poll(5, SECONDS);
        assertNotNull(task);
        task.run();
        return screen.remove();
    }

    private JsonArray nearby() throws Exception {
        return observe(List.of("nearby")).getAsJsonArray("nearby");
    }

    private String verifySheep(JsonArray rows, int index, EntityRef expected) {
        var row = rows.get(index).getAsJsonObject();
        assertEquals(Set.of("type_key", "distance", "direction", "reference_id"), row.keySet());
        assertEquals("minecraft:sheep", row.get("type_key").getAsString());
        return verifyReference(row, expected);
    }

    private String verifyReference(JsonObject row, EntityRef expected) {
        var id = row.get("reference_id").getAsString();
        var resolved = body.references.resolve(new SceneReferenceParam(id, body.bound().orElseThrow(), (long) body.time));
        assertEquals(expected, resolved.getEntity());
        return id;
    }

    private static List<Double> distances(JsonArray rows) {
        return rows.asList().stream().map(row -> row.getAsJsonObject().get("distance").getAsDouble()).toList();
    }

    private VisionEntityHit hit(EntityRef entity, Boolean hostile) {
        var point = body.entityPositions.get(entity);
        var eye = VecCoords.of(body.x, 65.62, body.z);
        return new VisionEntityHit(entity, point.x() - eye.x(), VecCoords.of(point.x(), eye.y(), point.z()), hostile);
    }

    private JsonObject observe(List<String> sections) throws Exception {
        return observe(sections, null, false);
    }

    private JsonObject observe(List<String> sections, Integer radius, boolean truncated) throws Exception {
        var result = tool("perception", radius == null ? Map.of("sections", sections)
                : Map.of("sections", sections, "radius", radius));
        var fields = new HashSet<>(Set.of("applied", "issues", "truncated", "nearby", "visible_entities", "visible_blocks"));
        if (sections.contains("body")) fields.add("body");
        if (sections.contains("visible")) {
            fields.add("surroundings");
            var view = result.getAsJsonObject("surroundings");
            assertEquals(Set.of("sample_only", "turned", "front_horizontal_degrees", "front_vertical_degrees",
                    "unknown_rays", "sight_distance", "landmarks"), view.keySet());
            assertTrue(view.get("sample_only").getAsBoolean());
            assertFalse(view.get("turned").getAsBoolean());
            assertEquals(120, view.get("front_horizontal_degrees").getAsInt());
            assertEquals(90, view.get("front_vertical_degrees").getAsInt());
        }
        if (result.has("append")) {
            var summary = result.getAsJsonObject("append");
            assertTrue(summary.size() > 0);
            assertTrue(Set.of("proximity", "vision_entities", "vision_blocks").containsAll(summary.keySet()));
            fields.add("append");
        }
        assertEquals(fields, result.keySet());
        assertEquals(truncated, result.get("truncated").getAsBoolean());
        for (var row : result.getAsJsonArray("nearby")) {
            assertEquals(Set.of("type_key", "distance", "direction", "reference_id"), row.getAsJsonObject().keySet());
        }
        for (var row : result.getAsJsonArray("visible_entities")) {
            // A deferred proximity sample cannot supply a type for an earlier sighting.
            var visibleFields = row.getAsJsonObject().get("visibility").getAsString().equals("NOT_OBSERVED")
                    ? Set.of("type_key", "distance", "direction", "visibility")
                    : Set.of("distance", "direction", "visibility", "reference_id");
            if (row.getAsJsonObject().has("reference_id")) {
                var token = row.getAsJsonObject().get("reference_id").getAsString();
                var subject = body.references.resolve(new SceneReferenceParam(token,
                        body.bound().orElseThrow(), (long) body.time)).getEntity();
                if (hits.get().stream().anyMatch(h -> h.entity().equals(subject)
                        && Boolean.TRUE.equals(h.hostileToObserver()))) {
                    visibleFields = Set.of("distance", "direction", "visibility", "reference_id", "risk");
                    int score = row.getAsJsonObject().get("risk").getAsInt();
                    assertTrue(score > 0 && score <= 100);
                }
            }
            assertEquals(visibleFields, row.getAsJsonObject().keySet());
        }
        for (var row : result.getAsJsonArray("visible_blocks")) {
            assertEquals(Set.of("type_key", "distance", "direction", "reference_id"), row.getAsJsonObject().keySet());
        }
        return result;
    }

    private void rejectedObservation(String section) throws Exception {
        respond(Map.of("tool_calls", List.of(Map.of("id", "bad-radius", "function", Map.of(
                "name", "perception", "arguments", Map.of("sections", List.of(section), "radius", "oops"))))));
        next();
        assertTrue(system, system.endsWith("-1 perception failed"));
        assertTrue(messages.get(messages.size() - 1).getAsJsonObject().get("content").getAsString()
                .contains("工具调用的参数不符合要求"));
    }

    @Test public void switchingObservationDoesNotResolveAnEarlierRejection() throws Exception {
        say("看看前面和背包");
        rejectedObservation("block");
        tool("perception", Map.of("sections", List.of("inventory"), "radius", 16));
        assertTrue(system, system.endsWith("-2 perception success"));
        String notice = reply("<message>我都看过了。</message>");
        assertTrue(notice, notice.contains("工具调用的参数不符合要求"));
        assertFalse(notice.contains("我都看过了"));
    }

    @Test public void correctedObservationAllowsSpeechAndKeepsBothReceipts() throws Exception {
        say("观察一下周围");
        rejectedObservation("nearby");
        var result = tool("perception", Map.of("sections", List.of("nearby"), "radius", 16));
        assertEquals(16, result.getAsJsonObject("applied").get("radius").getAsInt());
        assertTrue(system, system.endsWith("-2 perception success"));
        assertEquals("我看过附近了。", reply("<message>我看过附近了。</message>"));
        say("刚才做了什么");
        var history = ModJson.parseObject(messages.get(1).getAsJsonObject().get("content").getAsString());
        var actions = history.getAsJsonArray("actions");
        assertEquals(2, actions.size());
        assertEquals("INVALID_ARGUMENTS", actions.get(0).getAsJsonObject().get("issue").getAsString());
        assertEquals("SUCCESS", actions.get(1).getAsJsonObject().get("status").getAsString());
        assertFalse(history.toString().contains("oops"));
    }

    @Test public void joinedObservationArgumentsProduceOneCorrectedToolReceipt() throws Exception {
        say("看看周围十六格");
        var result = tool("perception", Map.of("sections",
                "[\"nearby\", \"visible\", \"threats\"]\n<parameter name=\"radius\">16"));
        var applied = result.getAsJsonObject("applied");
        assertNotNull(result.toString(), applied);
        assertEquals(ModJson.toTree(List.of("nearby", "visible", "threats")), applied.get("sections"));
        assertEquals(16, applied.get("radius").getAsInt());
        var issues = result.getAsJsonArray("issues");
        assertEquals(2, issues.size());
        for (String field : List.of("sections", "radius"))
            assertTrue(issues.contains(ModJson.toTree(Map.of("field", field, "reason", "CORRECTED"))));
        assertFalse(result.toString().contains("<parameter"));
    }

    @Test public void crowdedGroundLeavesTreeEvidenceAndRearSightLinesInTheModelReceipt() throws Exception {
        var front = new ArrayList<VisionBlockHit>();
        for (int x = 2; x <= 6; x++) {
            for (int z = -2; z <= 2; z++) {
                boolean petals = (x + z) % 2 == 0;
                var ref = new BlockRef(WalkSession.WORLD, new Coords(x, petals ? 64 : 63, z));
                world.edits.put(ref.block(), petals ? "minecraft:pink_petals" : "minecraft:grass_block");
                double y = petals ? 64.1 : 64;
                front.add(new VisionBlockHit(ref, Math.hypot(Math.hypot(x, z), 65.62 - y),
                        Map.of(InteractBlockFace.UP, VecCoords.of(x + .5, y, z + .5))));
            }
        }
        var log = new BlockRef(WalkSession.WORLD, new Coords(14, 65, 0));
        var leaf = new BlockRef(WalkSession.WORLD, new Coords(14, 68, 0));
        front.add(new VisionBlockHit(log, 13.5, Map.of(InteractBlockFace.WEST, VecCoords.of(14, 65.62, .5))));
        front.add(new VisionBlockHit(leaf, Math.hypot(13.5, 3), Map.of(InteractBlockFace.WEST, VecCoords.of(14, 68.62, .5))));
        blocks = front.stream().sorted(Comparator.comparingDouble(VisionBlockHit::getDistance)).toList();
        var rear = new BlockRef(WalkSession.WORLD, new Coords(-5, 65, 0));
        world.edits.put(rear.block(), MoveWorld.STONE);
        cells = ref -> {
            if (!ref.equals(log) && !ref.equals(leaf)) return world.read(ref);
            boolean trunk = ref.equals(log);
            var details = new BlockDetailView(trunk ? Map.of("axis", "y") : Map.of(),
                    List.of(trunk ? "minecraft:logs" : "minecraft:leaves"), null, 1f, 11, 4);
            return new BlockSnapshot(ref, false, trunk ? "minecraft:cherry_log" : "minecraft:cherry_leaves",
                    world.status(ref), details);
        };
        var clear = rays;
        rays = ray -> {
            double x = ray.getDirection().x();
            if (Math.abs(x) < .99) return clear.cast(ray);
            return new RaycastResult(RaycastHitKind.BLOCK, VecCoords.of(x > 0 ? 14 : -4, 65.62, .5),
                    x > 0 ? 13.5 : 4.5, Optional.of(x > 0 ? log : rear), Optional.empty());
        };
        say("观察一下周围，能看到树吗？");
        for (int radius : List.of(24, 32)) {
            var sections = radius == 24 ? List.of("body", "nearby", "visible") : List.of("nearby", "visible");
            var result = observe(sections, radius, true);
            assertEquals(radius, result.getAsJsonObject("applied").get("radius").getAsInt());
            var survey = result.getAsJsonObject("surroundings");
            var lines = survey.getAsJsonObject("sight_distance");
            assertEquals(8, lines.size());
            assertEquals(0, survey.get("unknown_rays").getAsInt());
            assertEquals(13.5, lines.getAsJsonObject("AHEAD").get("level").getAsDouble(), 0);
            assertEquals(4.5, lines.getAsJsonObject("BEHIND").get("level").getAsDouble(), 0);
            var groups = survey.getAsJsonArray("landmarks");
            var tree = groups.get(0).getAsJsonObject();
            assertEquals(Set.of("type_key", "direction", "distance", "sampled_blocks", "kind", "leaves_above"), tree.keySet());
            assertEquals("likely_tree", tree.get("kind").getAsString());
            assertEquals("minecraft:cherry_log", tree.get("type_key").getAsString());
            assertEquals("minecraft:cherry_leaves", tree.get("leaves_above").getAsString());
            assertEquals("AHEAD", tree.get("direction").getAsString());
            assertEquals(13.5, tree.get("distance").getAsDouble(), 0);
            assertTrue(groups.asList().stream().map(row -> row.getAsJsonObject()).anyMatch(row ->
                    row.get("direction").getAsString().equals("BEHIND")
                            && row.get("type_key").getAsString().equals(MoveWorld.STONE)));
            var visible = result.getAsJsonArray("visible_blocks");
            assertTrue(visible.asList().stream().noneMatch(row ->
                    row.getAsJsonObject().get("type_key").getAsString().equals(MoveWorld.STONE)));
            var id = visible.get(0).getAsJsonObject().get("reference_id").getAsString();
            var ref = new SceneReferenceParam(id, body.bound().orElseThrow(), (long) body.time);
            assertEquals(log, body.references.resolve(ref).getBlock());
            int chars = messages.get(messages.size() - 1).getAsJsonObject().get("content").getAsString().length();
            System.out.println("attention_http surroundings radius=" + radius + " chars=" + chars
                    + " tree=" + tree + " behind=" + lines.get("BEHIND") + " turned=" + survey.get("turned"));
        }
    }

    private byte[] enableVision() throws Exception {
        var url = "http://127.0.0.1:" + provider.getAddress().getPort();
        var slot = AgentCatalogDocuments.slot("test-only", url, "qwen-test", false, false, true);
        new AgentCatalogMapper(workspace.host().catalogDirectory()).save(AgentCatalogDocuments.of(
                AgentProvider.BAILIAN.id(), Map.of(AgentProvider.BAILIAN, slot), false, true, 0L));
        var pixels = new BufferedImage(512, 288, BufferedImage.TYPE_INT_RGB);
        pixels.setRGB(120, 63, 0xffffff);
        var out = new ByteArrayOutputStream();
        ImageIO.write(pixels, "png", out);
        return out.toByteArray();
    }

    private VisionCaptureResult frame(byte[] png, List<VisionCaptureMark> marks) {
        var frame = new VisionCaptureResult(body.body, (long) body.time, VecCoords.of(body.x, 65.62, body.z),
                body.yaw, body.pitch, 512, 288, png, marks, false);
        frame.setThreatGameTime((long) body.time);
        return frame;
    }

    private static VisionCaptureMark mark(int number, EntityRef entity, Boolean threat) {
        var mark = new VisionCaptureMark(number, entity, "minecraft:sheep", 113 + number, 63, VecCoords.of(0, 0, 0));
        mark.setThreat(threat);
        mark.setVisiblePixels(300);
        return mark;
    }

    private JsonObject visualReceipt(byte[] png) throws Exception {
        respond(Map.of("tool_calls", List.of(Map.of("id", "look",
                "function", Map.of("name", "perception", "arguments", Map.of("sections", List.of("visible")))))));
        next();
        var user = messages.get(messages.size() - 1).getAsJsonObject();
        assertEquals(user.toString(), "user", user.get("role").getAsString());
        var blocks = user.getAsJsonArray("content");
        if (png != null) assertEquals("data:image/png;base64," + Base64.getEncoder().encodeToString(png),
                blocks.get(1).getAsJsonObject().getAsJsonObject("image_url").get("url").getAsString());
        var tool = messages.get(messages.size() - 2).getAsJsonObject();
        assertEquals("look", tool.get("tool_call_id").getAsString());
        return ModJson.parseObject(tool.get("content").getAsString());
    }

    private void passiveSheep(double z) {
        for (int i = 0; i < 4; i++) {
            body.frame();
            body.travel();
        }
        body.entityPositions.put(sheep, VecCoords.of(4.5, 64, z));
        idle.onIdle(new ServerIdleWindow() {
            @Override public long tick() { return body.time; }
            @Override public boolean hasTime() { return true; }
        });
    }

    private void camera(byte[] png, double speed) {
        renderer = param -> {
            var mark = new VisionCaptureMark(7, sheep, "minecraft:sheep", 256, 180, VecCoords.of(0, 0, speed));
            mark.setThreat(false);
            mark.setVisiblePixels(500);
            mark.setRenderedOrigin(VecCoords.of(4.5, 64, .5));
            mark.setRenderedCenter(VecCoords.of(4.5, 64.6, .5));
            var shot = frame(png, List.of(mark));
            // Looking east: clip x=z, y=y, z=0, w=x.
            shot.setWorldToClip(new float[]{0,0,0,1, 0,1,0,0, 1,0,0,0, 0,0,0,0});
            return CompletableFuture.completedFuture(shot);
        };
    }

    @Test public void passiveHistoryDuringModelThinkTimePredictsOnThisFrameOnly() throws Exception {
        var png = enableVision();
        hits = () -> List.of(hit(sheep, false));
        say("看看羊的方向");
        passiveSheep(-.3);
        passiveSheep(.1);
        passiveSheep(.5);
        camera(png, .1);
        visualReceipt(null);
        var blocks = messages.get(messages.size() - 1).getAsJsonObject().getAsJsonArray("content");
        var legend = blocks.get(0).getAsJsonObject().get("text").getAsString();
        assertTrue(legend, legend.contains("青色虚线圈为编号7") && legend.contains("4 刻后"));
        assertFalse(legend.contains(sheep.uuid().toString()));
        String uri = blocks.get(1).getAsJsonObject().getAsJsonObject("image_url").get("url").getAsString();
        var image = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(uri.substring(uri.indexOf(',') + 1))));
        int cyan = 0;
        for (int y = 172; y <= 188; y++) for (int x = 274; x <= 290; x++)
            if (image.getRGB(x, y) == 0xff00ffff) cyan++;
        assertTrue("projected endpoint", cyan > 15);
        for (int i = 0; i < 6; i++) body.frame();
        visualReceipt(png);
        assertFalse(messages.toString().contains("青色虚线圈"));
    }

    @Test public void stoppingAddsMeasuredChangeWithoutForecastOrReduction() throws Exception {
        var png = enableVision();
        hits = () -> List.of(hit(sheep, false));
        say("羊停下了吗");
        passiveSheep(.1);
        passiveSheep(.5);
        passiveSheep(.5);
        camera(png, 0);
        var result = visualReceipt(png);
        verifyReference(result.getAsJsonArray("visible_entities").get(0).getAsJsonObject(), sheep);
        var blocks = messages.get(messages.size() - 1).getAsJsonObject().getAsJsonArray("content");
        var legend = blocks.get(0).getAsJsonObject().get("text").getAsString();
        assertTrue(legend, legend.contains("实测变化") && legend.contains("7停下"));
        assertFalse(legend.contains("推测"));
        visualReceipt(png);
        assertFalse(messages.toString().contains("7停下"));
    }

    @Test public void freshPassiveThreatSuppliesOneInitialImageWithoutAToolOrReference() throws Exception {
        var png = enableVision();
        hits = () -> List.of(hit(sheep, true));
        passiveSheep(.5);
        var captures = new java.util.concurrent.atomic.AtomicInteger();
        renderer = param -> {
            assertEquals(body.body, param.getObserver());
            captures.incrementAndGet();
            return CompletableFuture.completedFuture(frame(png, List.of(mark(7, sheep, true))));
        };
        say("你好");
        var last = messages.get(messages.size() - 1).getAsJsonObject();
        assertEquals("user", last.get("role").getAsString());
        var content = last.getAsJsonArray("content");
        assertTrue(content.toString().contains("image_url"));
        assertTrue(content.toString().contains("当前确认的直接威胁"));
        assertTrue(content.toString().contains("没有操作引用"));
        assertFalse(content.toString().contains("obs_"));
        assertFalse(messages.toString().contains("tool_call_id"));
        assertFalse(messages.toString().contains(sheep.uuid().toString()));
        assertEquals("在呢。", reply("<message>在呢。</message>"));

        passiveSheep(.5);
        say("又见面了");
        assertTrue(system.contains("本次未附图"));
        assertFalse(messages.toString().contains("image_url"));
        assertEquals(1, captures.get());
        assertEquals("又见面了。", reply("<message>又见面了。</message>"));
        try (var saved = WorkspaceRoot.open(root)) {
            assertFalse(saved.transcript().load().toString().contains("image_url"));
        }
    }

    @Test public void failedImageRequestDoesNotConsumeThePassiveFocus() throws Exception {
        var png = enableVision();
        hits = () -> List.of(hit(sheep, true));
        passiveSheep(.5);
        var captures = new java.util.concurrent.atomic.AtomicInteger();
        renderer = param -> {
            captures.incrementAndGet();
            return CompletableFuture.completedFuture(frame(png, List.of(mark(7, sheep, true))));
        };
        say("你好");
        assertTrue(messages.toString().contains("image_url"));
        request.sendResponseHeaders(500, -1);
        request.close();
        var notice = server.poll(5, SECONDS);
        assertNotNull(notice);
        notice.run();
        assertFalse(screen.remove().isBlank());

        passiveSheep(.5);
        say("还在吗？");
        assertTrue(messages.toString().contains("image_url"));
        assertEquals(2, captures.get());
        assertEquals("在呢。", reply("<message>在呢。</message>"));
    }

    @Test public void passiveImageWithUnverifiedFrameKeepsInitialTextWithoutAnImage() throws Exception {
        var png = enableVision();
        hits = () -> List.of(hit(sheep, true));
        passiveSheep(.5);
        renderer = param -> {
            holdImageVerification = true;
            return CompletableFuture.completedFuture(frame(png, List.of(mark(7, sheep, true))));
        };
        say("你现在看到了什么？");
        assertTrue(holdImageVerification);
        assertTrue(system.contains("本次未附图"));
        assertFalse(messages.toString().contains("image_url"));
        assertTrue(messages.toString().contains("你现在看到了什么"));
    }

    @Test public void freshPassiveFocusDoesNotStartCaptureForATextOnlyProvider() throws Exception {
        hits = () -> List.of(hit(sheep, true));
        passiveSheep(.5);
        say("你好");
        assertTrue(system.contains("没有截图通道"));
        assertFalse(messages.toString().contains("image_url"));
    }

    @Test public void passiveCaptureTimeoutAndStaleEvidenceKeepInitialTextWithoutImage() throws Exception {
        enableVision();
        hits = () -> List.of(hit(sheep, true));
        passiveSheep(.5);
        var wait = new CompletableFuture<VisionCaptureResult>();
        renderer = param -> wait;
        say("周围如何？");
        assertTrue(wait.isCancelled());
        assertTrue(system.contains("本次未附图"));
        assertFalse(messages.toString().contains("image_url"));
        assertTrue(messages.toString().contains("周围如何"));
        assertEquals("暂时没有新画面。", reply("<message>暂时没有新画面。</message>"));

        for (int i = 0; i < 8; i++) body.frame();
        renderer = param -> { throw new AssertionError("Old passive frames cannot request a screenshot"); };
        say("现在呢？");
        assertTrue(system.contains("本次未附图"));
        assertFalse(messages.toString().contains("image_url"));
    }

    @Test public void directVisibleReceiptCarriesOneFrameWithOnlyItsOwnReferences() throws Exception {
        var png = enableVision();
        hits = () -> List.of(hit(sheep, true));
        var outside = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
        renderer = param -> {
            assertEquals(body.body, param.getObserver());
            assertEquals(512, param.getWidth().intValue());
            assertEquals(288, param.getHeight().intValue());
            return CompletableFuture.completedFuture(frame(png, List.of(mark(7, sheep, true), mark(1, outside, false))));
        };
        say("看看你前面有什么");
        var receipt = visualReceipt(png);
        var system = messages.get(0).getAsJsonObject().get("content").getAsString();
        assertTrue(system.contains("伙伴自己视角的截图"));
        assertTrue(system.contains("公屏不接收玩家图片"));
        var id = verifyReference(receipt.getAsJsonArray("visible_entities").get(0).getAsJsonObject(), sheep);
        var legend = messages.get(messages.size() - 1).getAsJsonObject().getAsJsonArray("content")
                .get(0).getAsJsonObject().get("text").getAsString();
        assertTrue(legend, legend.contains("7=" + id));
        assertFalse(legend.contains("1=obs_"));
        assertFalse(messages.toString().contains(body.body.uuid().toString()));
        assertFalse(messages.toString().contains(sheep.uuid().toString()));
        renderer = param -> { throw new AssertionError("No nested or nonvisual capture"); };
        script("return perception({sections={'visible'}}).visible_entities");
        assertFalse(messages.toString().contains("image_url"));
        assertFalse(messages.toString().contains(legend));
        nearby();
        assertFalse(messages.toString().contains("image_url"));
    }

    @Test public void visualReductionOnlyAffectsTheCoveredOrdinaryRowOfTheOutgoingRequest() throws Exception {
        var png = enableVision();
        var threat = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
        var occluded = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
        var unknown = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
        body.entityPositions.put(threat, VecCoords.of(5.5, 64, .5));
        body.entityPositions.put(occluded, VecCoords.of(6.5, 64, .5));
        body.entityPositions.put(unknown, VecCoords.of(7.5, 64, .5));
        var ordinary = hit(sheep, false);
        var oriented = new VisionEntityHit(ordinary.entity(), ordinary.distance(), ordinary.hitPos(), false,
                LookOrientation.fromAngles(90, -30));
        hits = () -> List.of(oriented, hit(threat, true), hit(occluded, false), hit(unknown, false));
        var approximate = mark(6, occluded, false);
        approximate.setVisiblePixels(null);
        renderer = p -> {
            var partial = new VisionCaptureResult(body.body, (long) body.time,
                    VecCoords.of(body.x, 65.62, body.z), body.yaw, body.pitch, 512, 288, png,
                    List.of(mark(1, threat, true), mark(7, sheep, false), approximate, mark(9, unknown, null)), true);
            partial.setThreatGameTime((long) body.time);
            return CompletableFuture.completedFuture(partial);
        };
        say("看看前面有什么");
        var compact = visualReceipt(png);
        var rows = compact.getAsJsonArray("visible_entities");
        assertEquals(4, rows.size());
        verifyReference(rows.get(0).getAsJsonObject(), threat);
        var covered = rows.get(1).getAsJsonObject();
        assertEquals(covered.toString(), Set.of("distance", "look", "mark"), covered.keySet());
        assertEquals(90f, covered.getAsJsonObject("look").get("yaw").getAsFloat(), 0);
        assertEquals(7, covered.get("mark").getAsInt());
        assertEquals(4., covered.get("distance").getAsDouble(), 0);
        verifyReference(rows.get(2).getAsJsonObject(), occluded);
        verifyReference(rows.get(3).getAsJsonObject(), unknown);
        var caption = messages.get(messages.size() - 1).getAsJsonObject().getAsJsonArray("content")
                .get(0).getAsJsonObject().get("text").getAsString();
        assertFalse(caption.contains("6=obs_"));
        var prior = messages.size() - 2;
        nearby();
        var original = ModJson.parseObject(messages.get(prior).getAsJsonObject().get("content").getAsString());
        var originalRows = original.getAsJsonArray("visible_entities");
        var ref = verifyReference(originalRows.get(1).getAsJsonObject(), sheep);
        assertTrue(caption.contains("7=" + ref));
        assertTrue(caption.contains("标记不全"));
        assertEquals(originalRows.get(1).getAsJsonObject().get("look"), covered.get("look"));
        assertFalse(messages.toString().contains("image_url"));
        assertEquals(original.get("append"), compact.get("append"));
        assertEquals(original.get("surroundings"), compact.get("surroundings"));
        System.out.println("attention_image_http total=" + original.toString().length() + "->" + compact.toString().length()
                + " ordinary=" + originalRows.get(1).toString().length() + "->" + covered.toString().length()
                + " legend=" + caption.length());
    }

    @Test public void allFourConfirmedSheepKeepDistancesAndRecoverFullHistory() throws Exception {
        var png = enableVision();
        List<EntityRef> refs = new ArrayList<>();
        refs.add(sheep);
        for (int i = 1; i <= 3; i++) {
            var ref = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
            body.entityPositions.put(ref, VecCoords.of(i + .5, 64, .5));
            refs.add(ref);
        }
        hits = () -> refs.stream().map(ref -> hit(ref, false)).toList();
        renderer = p -> CompletableFuture.completedFuture(frame(png, IntStream.range(0, refs.size())
                .mapToObj(i -> mark(i + 1, refs.get(i), false)).toList()));
        say("看看羊");
        var compact = visualReceipt(png);
        var rows = compact.getAsJsonArray("visible_entities");
        assertEquals(4, rows.size());
        assertTrue(rows.asList().stream().allMatch(r -> r.getAsJsonObject().has("mark")));
        int index = messages.size() - 2;
        int legend = messages.get(index + 1).getAsJsonObject().getAsJsonArray("content")
                .get(0).getAsJsonObject().get("text").getAsString().length();
        nearby();
        var original = ModJson.parseObject(messages.get(index).getAsJsonObject().get("content").getAsString());
        var all = original.getAsJsonArray("visible_entities");
        assertEquals(distances(all), distances(rows));
        assertTrue(all.asList().stream().allMatch(r -> r.getAsJsonObject().has("reference_id")));
        System.out.println("attention_image_http sheep=4 total=" + original.toString().length() + "->"
                + compact.toString().length() + " rows=" + all.toString().length() + "->" + rows.toString().length()
                + " legend=" + legend);
    }

    @Test public void tinyPixelCountAndUnknownIntentAndStaleThreatTimeVetoReduction() throws Exception {
        var png = enableVision();
        hits = () -> List.of(hit(sheep, false));
        var tiny = mark(7, sheep, false);
        tiny.setVisiblePixels(3);
        say("看看前面的羊");
        renderer = p -> CompletableFuture.completedFuture(frame(png, List.of(tiny)));
        verifyReference(visualReceipt(png).getAsJsonArray("visible_entities").get(0).getAsJsonObject(), sheep);
        renderer = p -> {
            var frame = frame(png, List.of(mark(7, sheep, false)));
            frame.setThreatGameTime((long) body.time + 30);
            return CompletableFuture.completedFuture(frame);
        };
        verifyReference(visualReceipt(png).getAsJsonArray("visible_entities").get(0).getAsJsonObject(), sheep);
        renderer = p -> CompletableFuture.completedFuture(frame(png, List.of(mark(7, sheep, false))));
        hits = () -> List.of(hit(sheep, null));
        verifyReference(visualReceipt(png).getAsJsonArray("visible_entities").get(0).getAsJsonObject(), sheep);
    }

    @Test public void unlabelledPixelEvidenceKeepsText() throws Exception {
        var png = enableVision();
        hits = () -> List.of(hit(sheep, false));
        renderer = p -> {
            assertNotNull(p.getPainter());
            var shot = frame(png, List.of(mark(7, sheep, false)));
            shot.setLabelBounds(java.util.Map.of());
            return CompletableFuture.completedFuture(shot);
        };
        say("再看一眼");
        verifyReference(visualReceipt(png).getAsJsonArray("visible_entities").get(0).getAsJsonObject(), sheep);
    }

    @Test public void newAndChangedRowsKeepTheirFactsEvenWithMatchingPixels() throws Exception {
        var png = enableVision();
        hits = () -> List.of(hit(sheep, false));
        renderer = p -> CompletableFuture.completedFuture(frame(png, List.of(mark(7, sheep, false))));
        say("再看一眼");
        assertTrue(visualReceipt(png).getAsJsonArray("visible_entities").get(0).getAsJsonObject().has("mark"));
        var fresh = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
        body.entityPositions.put(fresh, VecCoords.of(5.5, 64, .5));
        body.entityPositions.put(sheep, VecCoords.of(2.5, 64, .5));
        hits = () -> List.of(hit(sheep, false), hit(fresh, false));
        renderer = p -> CompletableFuture.completedFuture(frame(png, List.of(mark(7, sheep, false), mark(4, fresh, false))));
        var next = visualReceipt(png);
        var rows = next.getAsJsonArray("visible_entities");
        verifyReference(rows.get(0).getAsJsonObject(), fresh);
        verifyReference(rows.get(1).getAsJsonObject(), sheep);
        assertTrue(next.getAsJsonObject("append").getAsJsonObject("vision_entities").has("first_seen"));
    }

    @Test public void optionalContactsShareObservationsAndKeepRawHandlesOffTheWire() throws Exception {
        for (int index = 0; index < 5; index++) {
            body.entityPositions.put(new EntityRef(UUID.randomUUID(), WalkSession.WORLD),
                    VecCoords.of(4.5 + index * .2, 64, .5));
        }
        var item = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
        body.entityPositions.put(item, VecCoords.of(2.5, 64, .5));
        drops.put(item, stack("minecraft:apple"));
        var center = new VisionContact(sheep, body.entityPositions.get(sheep), false, false, true);
        center.setType("minecraft:sheep");
        center.setTargetingObserver(true);
        observations = List.of(center);
        hits = () -> List.of(hit(sheep, true), hit(item, null));
        say("观察物品和生物群");
        var result = tool("perception", Map.of("sections", List.of("groups", "drops", "threats")));
        var groups = result.getAsJsonObject("groups");
        assertEquals(4, groups.getAsJsonArray("sample_ticks").size());
        assertTrue(groups.getAsJsonArray("clusters").size() > 0);
        var drop = result.getAsJsonObject("drops").getAsJsonArray("items").get(0).getAsJsonObject();
        assertEquals("minecraft:apple", drop.get("item_id").getAsString());
        assertFalse(drop.has("reference_id"));
        for (var ref : body.entityPositions.keySet()) assertFalse(result.toString().contains(ref.uuid().toString()));
        var threats = result.getAsJsonObject("threats");
        assertEquals(1, threats.get("unknown").getAsInt());
        assertEquals(1, threats.getAsJsonArray("observed").size());
        var target = threats.getAsJsonArray("observed").get(0).getAsJsonObject();
        assertTrue(target.get("targeting_observer").getAsBoolean());
        verifyReference(target, sheep);
        var combined = tool("perception", Map.of("sections", List.of("threats", "visible")));
        var row = combined.getAsJsonObject("threats").getAsJsonArray("observed").get(0).getAsJsonObject();
        assertEquals(row.get("reference_id"), combined.getAsJsonArray("visible_entities")
                .get(0).getAsJsonObject().get("reference_id"));
    }

    @Test public void explicitBlockDetailsOnlyClaimFacesHitByTheProbe() throws Exception {
        var target = new BlockRef(WalkSession.WORLD, new Coords(2, 65, 0));
        var details = new BlockDetailView(Map.of("facing", "north"), List.of("minecraft:doors"), null, 3f, 9, 4);
        cells = ref -> new BlockSnapshot(ref, false, "minecraft:oak_door", world.status(ref), details);
        blocks = List.of(new VisionBlockHit(target, 1.5, Map.of(InteractBlockFace.WEST, VecCoords.of(2, 65.6, .5))));
        say("观察门的朝向");
        var args = Map.of("sections", List.of("block"), "x", 2, "y", 65, "z", 0);
        var block = tool("perception", args).getAsJsonObject("block");
        assertEquals("north", block.getAsJsonObject("details").getAsJsonObject("properties").get("facing").getAsString());
        assertEquals(Set.of("WEST"), block.getAsJsonObject("faces").keySet());
        blocks = List.of();
        var hidden = tool("perception", args).getAsJsonObject("block");
        assertEquals("NOT_OBSERVED", hidden.get("visibility").getAsString());
        assertFalse(hidden.has("faces"));
    }

    @Test public void bodyAndExplicitLoadoutUseProjectedGameFacts() throws Exception {
        world.stock.setCapacity(36);
        for (int i = 0; i < 36; i++) world.put(i, "minecraft:cobblestone", 64);
        say("检查身体和背包");
        var result = tool("perception", Map.of("sections", List.of("body")));
        var subject = result.getAsJsonObject("body");
        var status = subject.getAsJsonObject("status");
        assertEquals("standing", subject.get("pose").getAsString());
        assertTrue(subject.has("motion"));
        assertEquals(12, status.get("health").getAsInt());
        assertEquals(6, status.get("food_level").getAsInt());
        assertEquals(270, status.get("air_supply").getAsInt());
        assertEquals(7, status.get("armor_value").getAsInt());
        assertEquals(1, status.getAsJsonArray("effects").size());
        assertFalse(result.has("inventory"));
        assertFalse(result.has("equipment"));
        var gear = tool("perception", Map.of("sections", List.of("inventory", "equipment")));
        assertEquals(36, gear.getAsJsonObject("inventory").getAsJsonArray("occupied").size());
        var worn = gear.getAsJsonObject("equipment");
        assertEquals("minecraft:bread", worn.getAsJsonObject("offhand").get("item_id").getAsString());
        assertEquals("minecraft:torch", worn.getAsJsonObject("main_hand").get("item_id").getAsString());
        assertEquals("minecraft:iron_boots", worn.getAsJsonObject("feet").get("item_id").getAsString());
        assertFalse(gear.toString().contains("tagged"));
        assertFalse(gear.toString().contains(body.body.uuid().toString()));
    }

    @Test public void climateTerrainAndEventHistoryUseTheSameToolWithoutCreatingReferences() throws Exception {
        var pose = new PerceptionFact.Pose(body.bound().orElseThrow(), (long) body.time,
                VecCoords.of(body.x, 65.6, body.z), body.yaw, body.pitch);
        eventListener.sound(new PerceptionFact.Sound(pose, "minecraft:block.grass.step", sheep,
                VecCoords.of(body.x + 3, 65.6, body.z), 12., true, "player"));
        eventListener.damage(new PerceptionFact.Damage(pose, "fall", 2f));
        say("刚才听到了什么，地形如何");
        var result = tool("perception", Map.of("sections", List.of("environment", "events"), "radius", 32));
        var environment = result.getAsJsonObject("environment");
        assertTrue(environment.get("sample_only").getAsBoolean());
        assertEquals("rain", environment.getAsJsonObject("climate").get("precipitation").getAsString());
        assertTrue(result.getAsJsonArray("issues").toString().contains("RADIUS_LIMIT_16"));
        var history = result.getAsJsonObject("events");
        assertEquals(1, history.getAsJsonArray("sounds").size());
        assertEquals(1, history.getAsJsonArray("damage").size());
        assertFalse(result.toString().contains("reference_id"));
        assertFalse(result.toString().contains(sheep.uuid().toString()));
        var climate = tool("perception", Map.of("sections", List.of("climate")));
        assertEquals(environment.get("climate"), climate.get("climate"));
        assertFalse(climate.has("events"));
    }

    @Test public void silentApproachAndStopSurviveZeroReportedVelocityAndIdlePublication() throws Exception {
        boolean sawApproach = false;
        hits = List::of;
        var silent = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
        say("背后有动静吗");
        for (double d : List.of(5., 4., 4.)) {
            var contact = new VisionContact(silent, VecCoords.of(body.x - d, 65.62, body.z), false, false, false);
            contact.setVelocity(VecCoords.of(0, 0, 0));
            observations = List.of(contact);
            passiveSheep(.5);
            if (d == 5.) continue;
            var result = tool("perception", Map.of("sections", List.of("recent")));
            var impressions = result.getAsJsonObject("recent").getAsJsonObject("last_impressions");
            var feeling = impressions.getAsJsonArray("intuition").get(0).getAsJsonObject();
            assertFalse(impressions.toString().contains(silent.uuid().toString()));
            assertEquals(Set.of("direction", "range", "strength", "approaching"), feeling.keySet());
            assertEquals("BEHIND", feeling.get("direction").getAsString());
            assertEquals(!sawApproach, feeling.get("approaching").getAsBoolean());
            sawApproach = true;
        }
    }

    @Test public void idleSightingIsReadableWithoutAnEarlierToolCall() throws Exception {
        passiveSheep(.5);
        hits = List::of;
        say("刚才有什么");
        var result = tool("perception", Map.of("sections", List.of("recent")));
        var past = result.getAsJsonObject("recent");
        assertTrue(result.getAsJsonArray("visible_entities").isEmpty());
        assertEquals(1, past.getAsJsonArray("sightings").size());
        assertFalse(past.toString().contains("reference_id"));
    }

    @Test public void crowdedSpatialReceiptFitsOneAgentToolReply() throws Exception {
        var samples = new ArrayList<VisionContact>();
        var entities = new ArrayList<EntityRef>();
        body.entityPositions.clear();
        for (int i = 1; i <= 8; i++) {
            var ref = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
            var point = VecCoords.of(i + .5, 64, .5);
            body.entityPositions.put(ref, point);
            entities.add(ref);
            var center = new VisionContact(ref, point, false, false, true);
            center.setType("minecraft:sheep");
            center.setVelocity(new VecCoords(.056, .04, -.236));
            samples.add(center);
            var side = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
            samples.add(new VisionContact(side, VecCoords.of(body.x, 65.62, body.z - 3), false, false, false));
        }
        observations = samples;
        hits = () -> entities.stream().map(ref -> hit(ref, false)).toList();
        say("周围有多少羊");
        var result = tool("perception", Map.of("sections", List.of("body", "nearby", "visible")));
        assertEquals(8, result.getAsJsonArray("visible_entities").size());
        assertEquals(8, result.getAsJsonObject("senses").getAsJsonArray("motion").size());
        assertEquals(8, result.getAsJsonObject("senses").getAsJsonArray("intuition").size());
        System.out.println("spatial_receipt chars=" + result.toString().length());
    }

    @Test public void visualReceiptSeparatesCentralReferencesFromAnonymousContactAndPastEvidence() throws Exception {
        var rear = new EntityRef(UUID.randomUUID(), sheep.dimensionKey());
        var contact = new VisionContact(rear, VecCoords.of(body.x, 65.62, body.z - 3), true, false, false);
        contact.setVelocity(VecCoords.of(0, 0, .2));
        var center = new VisionContact(sheep, body.entityPositions.get(sheep), false, false, true);
        center.setType("minecraft:sheep");
        center.setVelocity(VecCoords.of(0, 0, .1));
        observations = List.of(center, contact);
        say("观察一下周围");
        var result = tool("perception", Map.of("sections", List.of("visible")));
        var visible = result.getAsJsonArray("visible_entities");
        assertEquals(1, visible.size());
        var seen = visible.get(0).getAsJsonObject();
        assertEquals("minecraft:sheep", seen.get("type_key").getAsString());
        var senses = result.getAsJsonObject("senses");
        assertEquals(seen.get("reference_id"), senses.getAsJsonArray("motion").get(0).getAsJsonObject().get("reference_id"));
        var feeling = senses.getAsJsonArray("intuition").get(0).getAsJsonObject();
        assertEquals(Set.of("direction", "range", "strength", "approaching"), feeling.keySet());
        assertTrue(feeling.get("approaching").getAsBoolean());
        assertEquals("weak", feeling.get("strength").getAsString());
        assertFalse(result.toString().contains(rear.uuid().toString()));
        var recent = tool("perception", Map.of("sections", List.of("recent"))).getAsJsonObject("recent");
        assertFalse(recent.toString().contains("reference_id"));
        assertEquals(1, recent.getAsJsonArray("sightings").size());
    }

    @Test public void captureTimeoutAndBindingReplacementCannotTakeTextAway() throws Exception {
        var png = enableVision();
        hits = () -> List.of(hit(sheep, false));
        say("面前有什么");
        var waiting = new CompletableFuture<VisionCaptureResult>();
        renderer = p -> waiting;
        var original = observe(List.of("visible"));
        assertTrue(waiting.isCancelled());
        assertTrue(system.contains("本次未附图"));
        verifyReference(original.getAsJsonArray("visible_entities").get(0).getAsJsonObject(), sheep);
        renderer = p -> {
            server.add(() -> body.bind(body.body));
            return CompletableFuture.completedFuture(frame(png, List.of(mark(7, sheep, false))));
        };
        observe(List.of("visible"));
        assertFalse(messages.toString().contains("image_url"));
    }

    @Test public void staleCameraAndFailedRendererKeepText() throws Exception {
        var png = enableVision();
        say("前面呢");
        renderer = p -> CompletableFuture.completedFuture(new VisionCaptureResult(body.body, (long) body.time,
                VecCoords.of(body.x, 65.62, body.z), body.yaw + 90, body.pitch, 512, 288, png, List.of(), false));
        observe(List.of("visible"));
        renderer = p -> CompletableFuture.failedFuture(new IllegalStateException("no client"));
        observe(List.of("visible"));
        renderer = p -> CompletableFuture.completedFuture(new VisionCaptureResult(body.body, 100000L,
                VecCoords.of(body.x, 65.62, body.z), body.yaw, body.pitch, 512, 288, png, List.of(), false));
        observe(List.of("visible"));
        assertFalse(messages.toString().contains("image_url"));
    }

    @Test public void repeatedSheepShrinkForTheModelOnlyAndMovingRowsReturn() throws Exception {
        var sections = List.of("nearby");
        var others = IntStream.range(1, 4).mapToObj(i -> {
            var ref = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
            body.entityPositions.put(ref, VecCoords.of(i + .5, 64, .5));
            return ref;
        }).toList();
        say("看看这群羊有什么变化");
        var before = observe(sections);
        assertFalse(before.has("append"));
        var full = List.of(1., 2., 3., 4.);
        assertEquals(full, distances(before.getAsJsonArray("nearby")));
        var nested = script("return perception({sections={'nearby'}})").getAsJsonObject("result");
        assertEquals(full, distances(nested.getAsJsonArray("nearby")));
        assertFalse(nested.has("append"));
        var second = observe(sections);
        assertEquals(full, distances(second.getAsJsonArray("nearby")));
        assertFalse(second.has("append"));
        var reduced = observe(sections);
        assertEquals(List.of(1., 2.), distances(reduced.getAsJsonArray("nearby")));
        verifySheep(reduced.getAsJsonArray("nearby"), 0, others.get(0));
        verifySheep(reduced.getAsJsonArray("nearby"), 1, others.get(1));
        assertEquals(ModJson.toTree(Map.of("proximity", Map.of("hidden_repeats", 2))), reduced.get("append"));
        assertTrue(reduced.toString().length() < before.toString().length());
        var lua = script("return perception({sections={'nearby'}})").getAsJsonObject("result");
        assertEquals(full, distances(lua.getAsJsonArray("nearby")));
        assertFalse(lua.has("append"));
        body.entityPositions.replaceAll((entity, point) -> VecCoords.of(point.x() - .5, point.y(), point.z()));
        var restored = observe(sections);
        assertEquals(List.of(.5, 1.5, 2.5, 3.5), distances(restored.getAsJsonArray("nearby")));
        assertFalse(restored.getAsJsonObject("append").getAsJsonObject("proximity").has("hidden_repeats"));
        System.out.println("attention_http repeats rows=" + List.of(before, second, reduced, restored).stream()
                .map(r -> r.getAsJsonArray("nearby").size()).toList()
                + " lua=" + lua.getAsJsonArray("nearby").size() + " chars=" + before.toString().length()
                + "->" + reduced.toString().length() + " append=" + reduced.get("append"));
    }

    @Test public void luaSeeingAnEntityFirstDoesNotConsumeItsDiscoveryForTheModel() throws Exception {
        var closest = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
        var far = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
        body.entityPositions.put(closest, VecCoords.of(1.5, 64, .5));
        hits = () -> List.of(hit(closest, false), hit(sheep, false));
        say("转过弯再看看前面有什么");
        var before = observe(List.of("visible")).getAsJsonArray("visible_entities");
        assertEquals(List.of(1., 4.), distances(before));
        body.entityPositions.put(far, VecCoords.of(6.5, 64, .5));
        hits = () -> List.of(hit(closest, false), hit(sheep, false), hit(far, false));
        var nested = script("return perception({sections={'visible'}}).visible_entities").getAsJsonArray("result");
        assertEquals(List.of(1., 4., 6.), distances(nested));
        var first = observe(List.of("visible"));
        var seen = first.getAsJsonArray("visible_entities");
        assertEquals(List.of(6., 1., 4.), distances(seen));
        assertEquals(ModJson.toTree(Map.of("vision_entities", Map.of("first_seen", List.of(1)))), first.get("append"));
        var id = verifyReference(seen.get(0).getAsJsonObject(), far);
        var next = observe(List.of("visible"));
        var repeat = next.getAsJsonArray("visible_entities");
        assertEquals(List.of(1., 6.), distances(repeat));
        assertEquals(ModJson.toTree(Map.of("vision_entities", Map.of("hidden_repeats", 1))), next.get("append"));
        assertNotEquals(id, verifyReference(repeat.get(1).getAsJsonObject(), far));
        System.out.println("attention_http visual baseline=" + distances(before) + " lua=" + distances(nested)
                + " first_seen=" + distances(seen) + " repeat=" + distances(repeat) + " append=" + first.get("append"));
    }

    @Test public void stationaryThreatBeatsCornerDiscoveryAndTheCurrentWalkStillArrives() throws Exception {
        var closest = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
        var far = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
        body.entityPositions.put(closest, VecCoords.of(2.5, 64, .5));
        body.entityPositions.put(far, VecCoords.of(6.5, 64, .5));
        hits = () -> List.of(hit(closest, false), hit(sheep, false));
        var sections = List.of("nearby", "visible");
        say("边走边看，拐角有什么变化");
        var before = observe(sections);
        var initial = before.getAsJsonArray("visible_entities");
        assertEquals(List.of(2., 4., 6.), distances(initial));
        assertEquals("NOT_OBSERVED", initial.get(2).getAsJsonObject().get("visibility").getAsString());
        verifySheep(before.getAsJsonArray("nearby"), 2, far);

        var walk = body.move(8.5).getCompletion().toCompletableFuture();
        for (int i = 0; i < 200 && body.control.neutral() && !walk.isDone(); i++) {
            body.frame();
            body.travel();
            if (body.control.neutral()) Thread.sleep(1);
        }
        assertFalse(body.control.neutral());
        double start = body.x;
        hits = () -> List.of(hit(closest, false), hit(sheep, true), hit(far, false));
        var encounter = observe(sections);
        var visible = encounter.getAsJsonArray("visible_entities");
        assertEquals(ModJson.toTree(Map.of("vision_entities", Map.of("threat", List.of(1), "first_seen", List.of(2)))),
                encounter.get("append"));
        // This survey reads proximity one tick later. Its rows must not inherit the visual priority.
        var nearby = encounter.getAsJsonArray("nearby");
        verifySheep(nearby, 0, closest);
        verifySheep(nearby, 1, sheep);
        verifySheep(nearby, 2, far);
        verifyReference(visible.get(0).getAsJsonObject(), sheep);
        verifyReference(visible.get(1).getAsJsonObject(), far);
        verifyReference(visible.get(2).getAsJsonObject(), closest);
        assertEquals("VISIBLE", visible.get(1).getAsJsonObject().get("visibility").getAsString());
        assertTrue(body.x > start);
        assertFalse(walk.isDone());

        hits = () -> List.of(hit(closest, false), hit(sheep, null), hit(far, false));
        var cleared = observe(sections);
        assertFalse(cleared.has("append"));
        var clear = cleared.getAsJsonArray("visible_entities");
        // A prior threat may lead the ordinary rows without becoming a new threat claim.
        verifyReference(clear.get(0).getAsJsonObject(), sheep);
        assertFalse(clear.get(0).getAsJsonObject().has("risk"));
        assertFalse(clear.get(0).getAsJsonObject().has("vigilance"));
        verifyReference(clear.get(1).getAsJsonObject(), closest);
        verifyReference(clear.get(2).getAsJsonObject(), far);
        for (int i = 0; i < 200 && !walk.isDone(); i++) {
            body.frame();
            body.travel();
            if (body.control.neutral()) Thread.sleep(1);
        }
        var outcome = walk.get(1, SECONDS).getOutcome();
        assertEquals(MoveOutcome.ARRIVED, outcome);
        System.out.println("attention_http visual walking before=" + distances(initial) + " threat_and_discovery="
                + distances(visible) + " later_nearby=" + distances(nearby)
                + " unknown=" + distances(clear) + " original_walk=" + outcome + " append=" + encounter.get("append"));
    }

    @Test public void changingTheTypeOfAFamiliarCellReordersOnlyThatSample() throws Exception {
        var near = new BlockRef(WalkSession.WORLD, new Coords(2, 65, 0));
        var far = new BlockRef(WalkSession.WORLD, new Coords(5, 65, 6));
        world.edits.put(near.block(), MoveWorld.STONE);
        world.edits.put(far.block(), MoveWorld.STONE);
        hits = List::of;
        blocks = List.of(new VisionBlockHit(near, 1.5, Map.of(InteractBlockFace.WEST, VecCoords.of(2, 65.62, .5))),
                new VisionBlockHit(far, 7.5, Map.of(InteractBlockFace.WEST, VecCoords.of(5, 65.62, 6.5))));
        say("再看看路边的方块");
        var before = observe(List.of("visible")).getAsJsonArray("visible_blocks");
        var original = distances(before);
        assertEquals(2, original.size());
        assertTrue(original.get(0) < original.get(1));
        world.edits.put(far.block(), MoveWorld.DIRT);
        var change = observe(List.of("visible"));
        assertEquals(ModJson.toTree(Map.of("vision_blocks", Map.of("block_change", List.of(1)))), change.get("append"));
        var changed = change.getAsJsonArray("visible_blocks");
        assertEquals(List.of(original.get(1), original.get(0)), distances(changed));
        assertEquals(MoveWorld.DIRT, changed.get(0).getAsJsonObject().get("type_key").getAsString());
        var repeat = observe(List.of("visible")).getAsJsonArray("visible_blocks");
        assertEquals(original, distances(repeat));
        System.out.println("attention_http visual blocks before=" + original + " changed=" + distances(changed)
                + " repeat=" + distances(repeat) + " append=" + change.get("append"));
    }

    private JsonArray directNearby(QueryToolExecutor executor) throws Exception {
        var reply = CompletableFuture.supplyAsync(() -> executor.execute("perception", Map.of("sections", List.of("nearby"))));
        var task = server.poll(5, SECONDS);
        assertNotNull(task);
        task.run();
        body.frame();
        return ModJson.parseObject(reply.get(5, SECONDS)).getAsJsonArray("nearby");
    }

    @Test public void directToolsKeepFocusWithinOneQuestion() throws Exception {
        var policy = new ToolPolicyParam(false, true, false);
        var first = workspace.queryTools(policy).getExecutor();
        body.entityPositions.put(new EntityRef(UUID.randomUUID(), WalkSession.WORLD), VecCoords.of(1.5, 64, .5));
        assertEquals(List.of(1., 4.), distances(directNearby(first)));
        body.entityPositions.put(sheep, VecCoords.of(3.5, 64, .5));
        assertEquals(List.of(3., 1.), distances(directNearby(first)));
        body.entityPositions.put(sheep, VecCoords.of(2.5, 64, .5));
        assertEquals(List.of(1., 2.), distances(directNearby(workspace.queryTools(policy).getExecutor())));
    }

    @Test public void directWalkRecallsOnlyTheLastConfirmedThreatOnce() throws Exception {
        // Public chat does not expose walk. Use the authorized, non-chat model loop on the same HTTP provider.
        workspace.host().activate();
        var catalog = workspace.host().catalog().load();
        var bound = workspace.queryTools(new ToolPolicyParam(false, true, false));
        var query = new FutureTask<>(() -> QueryLoop.run(QueryOptions.builder()
                .catalog(catalog).modelClient(new CatalogQueryModelClient(catalog))
                .transcript(workspace.host().workspace().transcript()).userText("先观察，再走一格")
                .modelTools(bound.getSelection().getTools()).toolExecutor(bound.getExecutor()).build()));
        CompletableFuture.runAsync(query);
        try {
            next();
            var walk = Map.<String, Object>of("angle", 0, "distance", 1);
            hits = () -> List.of(hit(sheep, true));
            var sight = observe(List.of("visible"));
            var row = sight.getAsJsonArray("visible_entities").get(0).getAsJsonObject();
            var ref = verifyReference(row, sheep);
            var sampled = body.references.resolve(new SceneReferenceParam(ref, body.bound().orElseThrow(),
                    (long) body.time)).getFrame().getSampleTick();
            var moved = tool("walk", walk);
            assertTrue(moved.get("success").getAsBoolean());
            assertEquals("COMPLETED", moved.get("outcome").getAsString());
            assertFalse(moved.toString().contains(ref));
            var prior = moved.getAsJsonObject("append").getAsJsonObject("previous_observation");
            assertEquals(Set.of("subject", "channel", "age_ticks", "distance", "direction", "was_threat"), prior.keySet());
            assertEquals("threat", prior.get("subject").getAsString());
            assertEquals("vision_entity", prior.get("channel").getAsString());
            assertTrue(prior.get("was_threat").getAsBoolean());
            assertEquals(body.time - sampled, prior.get("age_ticks").getAsLong());
            assertTrue(body.time > sampled);
            assertEquals(4., prior.get("distance").getAsDouble(), 0.);
            var repeat = tool("walk", walk);
            assertTrue(repeat.get("success").getAsBoolean());
            assertFalse(repeat.has("append"));
            hits = () -> List.of(hit(sheep, false));
            assertFalse(observe(List.of("visible")).has("append"));
            var safe = tool("walk", walk);
            assertTrue(safe.get("success").getAsBoolean());
            assertFalse(safe.has("append"));
            respond(Map.of("content", "走完了"));
            query.get(5, SECONDS);
            System.out.println("attention_http walk outcome=" + moved.get("outcome") + " previous_observation="
                    + prior + " repeated_append=" + repeat.has("append") + " clear_append=" + safe.has("append"));
        } finally {
            query.cancel(true);
        }
    }

    @Test public void approachingSheepMovesUpForModelOnlyAndLuaDoesNotConsumeTheChange() throws Exception {
        var closest = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
        body.entityPositions.put(closest, VecCoords.of(1.5, 64, .5));
        say("看看两只羊有没有动");
        var before = nearby();
        assertEquals(List.of(1., 4.), distances(before));
        var original = verifySheep(before, 1, sheep);
        body.entityPositions.put(sheep, VecCoords.of(3.5, 64, .5));
        var nested = script("return perception({sections={'nearby'}}).nearby").getAsJsonArray("result");
        assertEquals(List.of(1., 3.), distances(nested));
        verifySheep(nested, 0, closest);
        var changed = observe(List.of("nearby"));
        assertEquals(ModJson.toTree(Map.of("proximity", Map.of("approach", List.of(1)))), changed.get("append"));
        var after = changed.getAsJsonArray("nearby");
        assertEquals(List.of(3., 1.), distances(after));
        assertNotEquals(original, verifySheep(after, 0, sheep));
        verifySheep(after, 1, closest);
        System.out.println("attention_http approach before=" + distances(before)
                + " lua=" + distances(nested) + " model=" + distances(after));
    }

    @Test public void publicMoveBindsOnlyThisSenderAndReplaysApproachWithoutPlayerIdentity() throws Exception {
        var other = new PlayerRef(new EntityRef(UUID.randomUUID(), WalkSession.WORLD));
        chat.accept(new PlayerJoined(other));
        world.players.put(player.entity(), new VecCoords(8.5, 64.5, .5));
        world.players.put(other.entity(), new VecCoords(.5, 64, .5));
        var first = say("你跟过来");
        var tools = first.getAsJsonArray("tools").toString();
        assertTrue(tools.contains("move_to") && tools.contains("reference_id") && tools.contains("sender"));
        assertTrue(system.contains("\"reference_id\":\"sender\""));
        assertTrue(system.contains("没有截图通道"));
        assertFalse(first.toString().contains(player.uuid().toString()) || tools.contains("player_uuid"));
        var follow = Map.of("reference_id", "sender");
        var result = tool("move_to", follow);
        assertEquals(result.toString(), "APPROACHED", result.get("outcome").getAsString());
        assertTrue(result.get("success").getAsBoolean() && result.get("started").getAsBoolean());
        assertTrue(system.endsWith("-1 move_to success"));
        assertTrue(body.x > 7 && body.x < 8.5);
        assertFalse(messages.toString().contains(player.uuid().toString()));
        assertEquals("已接近。", reply("<message ref=\"1\" on=\"success\">已接近。</message>"));

        // Same name and a successful historical action, but a different authenticated speaker.
        enableVision();
        chat.accept(new PlayerPublicChat(other, "Alice", "你跟过来"));
        var second = next();
        assertTrue(system.contains("伙伴自己视角的截图") && system.contains("\"reference_id\":\"sender\""));
        assertFalse(second.toString().contains(player.uuid().toString()) || second.toString().contains(other.uuid().toString()));
        var history = ModJson.parseObject(messages.get(1).getAsJsonObject().get("content").getAsString());
        var action = history.getAsJsonArray("actions").get(0).getAsJsonObject();
        assertEquals("SUCCESS", action.get("status").getAsString());
        assertEquals("APPROACHED", action.getAsJsonObject("movement").get("outcome").getAsString());
        assertFalse(history.toString().contains("reference_id"));
        var returned = tool("move_to", follow);
        assertEquals("APPROACHED", returned.get("outcome").getAsString());
        assertTrue(returned.get("started").getAsBoolean());
        assertTrue(body.x < 2);
    }

    @Test public void externalMetadataNestedScriptsAndModelArgumentsCannotBindAPlayer() throws Exception {
        world.players.put(player.entity(), new VecCoords(1.5, 64, .5));
        var args = Map.<String, Object>of("reference_id", "sender");
        var params = ModJson.toTree(Map.of("arguments", args, "player_uuid", player.uuid().toString())).getAsJsonObject();
        var rpc = CompletableFuture.supplyAsync(() -> dispatcher.call(params, "move_to", null));
        var task = server.poll(5, SECONDS);
        assertNotNull(task);
        task.run();
        var wire = rpc.get(5, SECONDS).result().toString();
        assertTrue(wire, wire.contains("REFERENCE_INVALID"));
        assertFalse(wire.contains(player.uuid().toString()));
        var denied = workspace.queryTools(ToolCatalog.PUBLIC_OBSERVATION).getExecutor().withPublicPlayer(player.uuid());
        assertEquals(PublicToolIssue.UNAVAILABLE, denied.executePublic("move_to", args).getIssue());
        var granted = workspace.queryTools(ToolCatalog.PUBLIC_CHAT).getExecutor().withPublicPlayer(player.uuid());
        var forged = Map.<String, Object>of("reference_id", "sender", "player_uuid", UUID.randomUUID().toString());
        assertEquals(PublicToolIssue.INVALID_ARGUMENTS, granted.executePublic("move_to", forged).getIssue());
        say("你跟过来");
        var lua = script("return move_to({reference_id='sender'})");
        assertEquals("REFERENCE_INVALID", lua.getAsJsonObject("result").get("outcome").getAsString());
        assertTrue(system.endsWith("-1 move_to failed"));
        assertEquals(0, world.playerReads);
        assertTrue(world.plans.isEmpty());
    }

    @Test public void suspendedGoalShowsTheStopToTheModelAndReplaysProgressWithoutPositions() throws Exception {
        say("往前面的高处走，能靠近多少就走多少");
        var target = Map.of("x", 5.5, "y", 68., "z", .5);
        var partial = tool("move_to", target);
        assertTrue(system.endsWith("-1 move_to failed"));
        assertFalse(partial.get("success").getAsBoolean());
        assertEquals("PARTIAL", partial.get("outcome").getAsString());
        assertEquals("NO_PROGRESS", partial.get("stop_reason").getAsString());
        assertTrue(partial.get("started").getAsBoolean());
        assertEquals(ModJson.toTree(target), partial.get("original_target"));
        assertEquals(64., partial.getAsJsonObject("final_feet").get("y").getAsDouble(), 0.);
        assertEquals(4., partial.get("remaining_distance").getAsDouble(), .01);
        assertFalse(partial.has("append"));
        String notice = reply("<message ref=\"1\" on=\"success\">已经到了。</message>");
        assertTrue(notice, notice.contains("已停下") && notice.contains("直线距离") && notice.contains("实际位移"));
        assertFalse(notice.contains("已到达") || notice.contains("已经到了") || notice.contains("未起步"));

        say("刚才走到哪了");
        var history = ModJson.parseObject(messages.get(1).getAsJsonObject().get("content").getAsString());
        var action = history.getAsJsonArray("actions").get(0).getAsJsonObject();
        assertEquals("FAILED", action.get("status").getAsString());
        var saved = action.getAsJsonObject("movement");
        for (var key : List.of("outcome", "stage", "stop_reason", "actual_displacement", "remaining_distance")) {
            assertEquals(key, partial.get(key), saved.get(key));
        }
        assertFalse(saved.has("original_target") || saved.has("origin") || saved.has("final_feet"));
    }

    @Test public void modelTargetMovesFirstWithAFreshReferenceAfterMovement() throws Exception {
        var closest = new EntityRef(UUID.randomUUID(), WalkSession.WORLD);
        body.entityPositions.put(closest, VecCoords.of(3.5, 64, .5));
        say("走到远处那只羊旁边再看看");
        var before = nearby();
        assertEquals(List.of(3., 4.), distances(before));
        var target = verifySheep(before, 1, sheep);
        long sampled = body.references.resolve(new SceneReferenceParam(target, body.bound().orElseThrow(),
                (long) body.time)).getFrame().getSampleTick();
        var moved = tool("move_to", Map.of("reference_id", target, "radius", 1));
        assertTrue(moved.get("success").getAsBoolean());
        assertEquals("ARRIVED", moved.get("outcome").getAsString());
        assertTrue(moved.has("origin") && moved.has("final_feet") && moved.has("selected_target"));
        assertTrue(moved.get("actual_displacement").getAsDouble() > 0);
        assertFalse(moved.toString().contains(target));
        var prior = moved.getAsJsonObject("append").getAsJsonObject("previous_observation");
        assertEquals(Set.of("subject", "channel", "age_ticks", "type", "distance", "direction"), prior.keySet());
        assertEquals("target", prior.get("subject").getAsString());
        assertEquals("proximity", prior.get("channel").getAsString());
        assertEquals(4., prior.get("distance").getAsDouble(), 0.);
        assertEquals("minecraft:sheep", prior.get("type").getAsString());
        assertEquals(body.time - sampled, prior.get("age_ticks").getAsLong());
        assertTrue(body.time > sampled);
        System.out.println("attention_http move_to outcome=" + moved.get("outcome") + " previous_observation=" + prior);
        var nested = script("return perception({sections={'nearby'}}).nearby").getAsJsonArray("result");
        verifySheep(nested, 0, closest);
        verifySheep(nested, 1, sheep);
        var selected = observe(List.of("nearby"));
        assertEquals(ModJson.toTree(Map.of("proximity", Map.of("intent", List.of(1)))), selected.get("append"));
        var after = selected.getAsJsonArray("nearby");
        var original = distances(nested);
        assertTrue(original.get(0) < original.get(1));
        assertEquals(List.of(original.get(1), original.get(0)), distances(after));
        assertNotEquals(target, verifySheep(after, 0, sheep));
        verifySheep(after, 1, closest);
        System.out.println("attention_http intent before=" + distances(before)
                + " lua=" + distances(nested) + " model=" + distances(after));
    }

    @Test public void catalogAndSourceUseTheRealSurveyReferenceAndArrival() throws Exception {
        var tools = say("看看那只羊，走到它附近").getAsJsonArray("tools").toString();
        assertTrue(tools.contains("minecraft_lua_api") && tools.contains("lua_execute") && tools.contains("activate_skill"));
        assertFalse(tools.contains("walk") || tools.contains("run_command") || tools.contains("file_read"));
        var menu = tool("minecraft_lua_api", Map.of()).getAsJsonArray("methods");
        assertEquals(2, menu.size());
        for (String name : List.of("perception", "move_to")) {
            assertTrue(menu.contains(ModJson.toTree(name)));
            var detail = tool("minecraft_lua_api", Map.of("name", name));
            var definition = dispatcher.snapshot().getTools().get(name);
            assertEquals(definition.getSkill(), detail.get("skill").getAsString());
            assertEquals(ModJson.toTree(definition.getInputSchema()), detail.get("inputSchema"));
            assertTrue(detail.get("convention").getAsString().contains(name + "({"));
            assertFalse(system.contains("\naction_results") || system.contains(definition.getSkill()));
        }
        var receipt = script("""
                local obs = perception({sections={'body','visible'}})
                local id = obs.visible_entities[1].reference_id
                local moved = move_to({reference_id=id,radius=1})
                return {target=id,before=obs.body.feet.x,move=moved}
                """);
        assertEquals(receipt.toString(), "completed", receipt.get("status").getAsString());
        var result = receipt.getAsJsonObject("result");
        assertTrue(result.get("target").getAsString().startsWith("obs_"));
        assertEquals(.5, result.get("before").getAsDouble(), 0.);
        var movement = result.getAsJsonObject("move");
        assertTrue(movement.toString(), movement.get("success").getAsBoolean());
        assertEquals("ARRIVED", movement.get("outcome").getAsString());
        assertEquals(3.5, movement.getAsJsonObject("selected_target").get("x").getAsDouble(), 0.);
        assertEquals(body.x, movement.getAsJsonObject("final_feet").get("x").getAsDouble(), .2);
        assertTrue(body.x > 3);
        assertTrue(system.contains("-1 perception success\n") && system.endsWith("-2 move_to success"));
        assertFalse(system.contains("lua_execute success"));
        assertEquals("我到羊旁边了。", reply("<message ref=\"2\" on=\"success\">我到羊旁边了。</message>"));
        String journal = Files.readString(root.resolve("context/transcript.jsonl"));
        assertFalse(journal.contains("local obs") || journal.contains("obs_") || journal.contains("lua_execute"));
        say("刚才做了什么");
        var history = ModJson.parseObject(messages.get(1).getAsJsonObject().get("content").getAsString());
        var actions = history.getAsJsonArray("actions");
        assertEquals(2, actions.size());
        assertEquals("perception", actions.get(0).getAsJsonObject().get("tool").getAsString());
        assertEquals("ARRIVED", actions.get(1).getAsJsonObject().getAsJsonObject("movement").get("outcome").getAsString());
    }

    @Test public void directScriptRecoversEmptySectionsAndActivatesBothSkills() throws Exception {
        say("先观察两次，再探索附近");
        var receipt = script("""
                local a=perception({})
                local b=perception({sections={}})
                return {missing=a.issues,empty=b.issues,move=move_to({explore=true})}
                """);
        assertEquals(receipt.toString(), "completed", receipt.get("status").getAsString());
        var result = receipt.getAsJsonObject("result");
        assertTrue(result.toString(), result.get("missing").toString().contains("MISSING"));
        assertTrue(result.toString(), result.get("empty").toString().contains("EMPTY"));
        assertTrue(result.toString(), result.getAsJsonObject("move").get("success").getAsBoolean());
        assertTrue(system.contains("-1 perception success") && system.contains("-2 perception success")
                && system.endsWith("-3 move_to success"));
        for (String name : List.of("perception", "move_to")) {
            assertTrue(system.contains(dispatcher.snapshot().getTools().get(name).getSkill()));
        }
        assertEquals("走到了。", reply("<message ref=\"3\" on=\"success\">走到了。</message>"));
        var active = JsonParser.parseString(Files.readString(root.resolve("context/public-skills.json"))).getAsJsonArray();
        assertEquals(2, active.size());
        assertTrue(active.contains(ModJson.toTree("perception")) && active.contains(ModJson.toTree("move_to")));
    }


    @Test public void punctuationCanObserveButCannotIssueAnyOtherMethod() throws Exception {
        var tools = say("？").getAsJsonArray("tools").toString();
        assertFalse(tools.contains("walk") || tools.contains("run_command"));
        var names = tool("minecraft_lua_api", Map.of()).getAsJsonArray("methods");
        assertEquals(ModJson.toTree(List.of("perception")), names);
        for (String denied : List.of("move_to", "walk", "file_read", "run_command", "lua_execute")) {
            var deniedReply = tool("minecraft_lua_api", Map.of("name", denied));
            assertTrue(deniedReply.has("error"));
            assertFalse(deniedReply.has("skill"));
        }
        var failed = script("return move_to({explore=true})");
        assertEquals("failed", failed.get("status").getAsString());
        assertFalse(system.contains("\naction_results"));
        var observation = script("""
                assert(file_read==nil and file_write==nil and workspace_shell==nil and run_command==nil)
                assert(walk==nil and move_to==nil and lua_execute==nil and require==nil and dofile==nil)
                return perception({sections={'visible'}}).visible_entities[1].reference_id
                """);
        assertTrue(observation.toString(), observation.get("result").getAsString().startsWith("obs_"));
        assertTrue(system.endsWith("-1 perception success"));
        assertEquals(.5, body.x, 0.);
    }

    @Test public void syntheticSuccessCannotCreateAPublicReceipt() throws Exception {
        say("算一下");
        assertEquals(42, script("return 6*7").get("result").getAsInt());
        assertTrue(script("return nil").get("result").isJsonNull());
        assertFalse(script("return false").get("result").getAsBoolean());
        assertTrue(script("return {success=true,outcome='ARRIVED'}").getAsJsonObject("result").get("success").getAsBoolean());
        assertFalse(system.contains("\naction_results"));
        assertEquals(PublicToolIssue.INVALID_RECEIPT.getNotice(),
                reply("<message ref=\"1\" on=\"success\">走到了。</message>"));
        assertEquals(.5, body.x, 0.);
    }

    @Test public void actionBudgetSurvivesScriptFailureWithoutAnInventedFifthCall() throws Exception {
        say("观察附近");
        var receipt = script("for i=1,5 do perception({sections={'body'}}) end");
        assertTrue(receipt.toString(), receipt.get("error").getAsString().contains("host call limit"));
        assertTrue(system.endsWith("-4 perception success"));
        assertEquals(4, system.split(" perception success", -1).length - 1);
        assertFalse(system.contains("lua_execute failed"));
    }

    @Test public void documentationAndInvalidCallShareOneSkillAndRestoreItAfterwards() throws Exception {
        say("观察附近");
        respond(Map.of("tool_calls", List.of(
                Map.of("id", "read", "function", Map.of("name", "minecraft_lua_api",
                        "arguments", Map.of("name", "perception"))),
                Map.of("id", "script", "function", Map.of("name", "lua_execute",
                        "arguments", Map.of("source", "return perception({sections={'unknown'}})"))))));
        next();
        String skill = dispatcher.snapshot().getTools().get("perception").getSkill();
        assertFalse(system.contains(skill));
        assertTrue(system.endsWith("-1 perception failed"));
        assertEquals(skill, ModJson.parseObject(messages.get(3).getAsJsonObject().get("content").getAsString())
                .get("skill").getAsString());
        assertTrue(messages.get(4).getAsJsonObject().get("content").getAsString().contains("INVALID_ARGUMENTS"));
        assertEquals("参数不对。", reply("<message ref=\"1\" on=\"failed\">参数不对。</message>"));
        say("知道了");
        assertTrue(system.contains(skill));
        assertEquals(system.indexOf(skill), system.lastIndexOf(skill));
        assertFalse(system.contains(dispatcher.snapshot().getTools().get("move_to").getSkill()));
    }

    @Test public void truncatedDetailsDoNotActivateASkill() throws Exception {
        say("查下用法");
        var reads = IntStream.range(0, 16).mapToObj(i -> Map.of("id", "read-" + i, "function",
                Map.of("name", "minecraft_lua_api", "arguments", Map.of("name", "perception")))).toList();
        respond(Map.of("tool_calls", reads));
        next();
        assertEquals(19, messages.size());
        for (int i = 3; i < messages.size(); i++) {
            var row = messages.get(i).getAsJsonObject();
            assertTrue(row.get("content").getAsString().contains("truncated"));
        }
        assertFalse(system.contains("\naction_results"));
        assertEquals("这次没读全。", reply("<message>这次没读全。</message>"));
        assertFalse(Files.exists(root.resolve("context/public-skills.json")));
    }

    @Test public void sourceAndRawPayloadAreBlockedFromSpeech() throws Exception {
        say("帮忙算一下");
        String source = "return {n=6*7}";
        var receipt = script(source);
        assertEquals(42, receipt.getAsJsonObject("result").get("n").getAsInt());
        assertFalse(reply("<message>" + source + "</message>").contains(source));
        say("再算一次");
        String payload = script(source).toString();
        assertFalse(reply("<message>" + payload + "</message>").contains(payload));
    }

    @Test public void noFileRequestsOrCopiedPlayerPrograms() throws Exception {
        String supplied = "return move_to({explore=true})";
        say("运行一下 " + supplied);
        assertTrue(tool("lua_execute", Map.of("file", "/lua/scripts/test.lua")).has("error"));
        assertTrue(script(supplied).has("error"));
        assertFalse(system.contains("\naction_results"));
        assertEquals(.5, body.x, 0.);
    }
}
