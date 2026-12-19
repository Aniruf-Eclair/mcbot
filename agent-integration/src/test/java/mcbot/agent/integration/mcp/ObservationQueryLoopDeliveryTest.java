package mcbot.agent.integration.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.aniruf.perception.survey.PassiveSenses;
import mcbot.aniruf.perception.survey.SightMemory;
import mcbot.common.domain.Coords;
import mcbot.platform.api.entity.EntityIdentity;
import mcbot.platform.api.entity.EntityKinematics;
import mcbot.platform.api.entity.EntityPlacement;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.agent.integration.lifecycle.AgentServerBootstrap;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.integration.memory.ObservationCues;
import mcbot.agent.integration.workspace.WorkspaceBindings;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.runtime.ObservationDeliveryRollback;
import mcbot.agent.runtime.QueryLoop;
import mcbot.agent.runtime.QueryOptions;
import mcbot.agent.runtime.StructuredObservationDelivery;
import mcbot.agent.tool.domain.ToolPolicyParam;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.aniruf.perception.survey.domain.PassiveFrame;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.observation.domain.ObservedContact;
import mcbot.attention.observation.domain.ObservedFrame;
import mcbot.common.domain.VecCoords;
import mcbot.common.spatial.Vec3d;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.platform.api.entity.player.PlayerRef;
import mcbot.platform.api.server.ServerChatOutput;
import mcbot.platform.api.server.ServerEventListener;
import mcbot.platform.api.server.ServerEvents;
import mcbot.platform.storage.Storage;
import mcbot.platform.api.entity.vision.VisionCapture;
import mcbot.platform.api.entity.vision.domain.VisionCaptureMark;
import mcbot.platform.api.entity.vision.domain.VisionCaptureResult;
import mcbot.platform.console.ConsoleMcpWiring;
import mcbot.platform.console.domain.ConsoleCommandResult;
import mcbot.platform.storage.StorageRoots;
import mcbot.workspace.session.WorkspaceSession;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ObservationQueryLoopDeliveryTest {

    private static final VecCoords ORIGIN = VecCoords.of(0, 0, 0);

    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void lateServerIntentBeforeSendUsesProductionMethod() {
        var executor = AgentToolExecutor.forVisionTests(new AgentVision(Runnable::run, null, null, () -> 0L,
                param -> new CompletableFuture<>(), new IdleVision()), ObservationDeliveryRollback.NONE);
        var mob = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
        var mark = new VisionCaptureMark(1, mob, "minecraft:husk", 1, 1, ORIGIN);
        mark.setThreat(Boolean.TRUE);
        var frame = frameWithIntent(88L, List.of(mark));
        executor.requestVision().noteCaptureCompleted(frame);
        executor.applyLateServerIntentBeforeSend();
        var pack = executor.structuredObservationPack();
        assertTrue(pack.structuredFirst());
        assertTrue(pack.getThreats().stream().anyMatch(row -> "LATE_SERVER_INTENT_RECHECK".equals(row.getMode())
                && Long.valueOf(88L).equals(row.getIntentServerTick())));
    }

    @Test
    public void passiveThreatCancelsInFlightOrdinaryCapture() throws Exception {
        var body = new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));
        var sheep = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
        var husk = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
        var idle = new IdleVision();
        idle.accept(sheepFrame(body, sheep, 0L, 100L, ORIGIN));
        idle.accept(sheepFrame(body, sheep, 4L, 104L, VecCoords.of(2, 0, 0)));
        var captures = new AtomicInteger();
        var gate = new CompletableFuture<VisionCaptureResult>();
        var vision = new AgentVision(Runnable::run, boundSession(body), ref -> living(ref, 108L), () -> 4L, param -> {
            captures.incrementAndGet();
            return gate;
        }, idle);
        var executor = (AgentToolExecutor) AgentToolExecutor.forVisionTests(vision, ObservationDeliveryRollback.NONE, idle)
                .withImageInput();
        executor.judgeAt(104L);
        var senses = new PassiveSenses(boundSession(body), ref -> living(ref, 108L), param ->
                new VisionQueryResult(ORIGIN, 0f, 0f, Optional.empty(),
                        List.of(new VisionEntityHit(husk, 2d, ORIGIN, Boolean.TRUE))),
                new SightMemory(), idle::accept);
        var failure = new AtomicReference<Throwable>();
        var image = new AtomicReference<ModelImage>();
        var waiter = new Thread(() -> {
            try {
                image.set(executor.initialImage(UUID.randomUUID()));
            } catch (Throwable error) {
                failure.set(error);
            }
        }, "ordinary-capture");
        waiter.setDaemon(true);
        waiter.start();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (executor.requestVision().preUpgradeCaptures() == 0 && System.nanoTime() < deadline) {
            if (!waiter.isAlive()) break;
            Thread.sleep(5);
        }
        if (failure.get() != null) throw new AssertionError(failure.get());
        assertEquals(1, executor.requestVision().preUpgradeCaptures());
        assertEquals(1, captures.get());
        long cancelAt = System.nanoTime();
        senses.onIdle(new mcbot.platform.api.server.ServerIdleWindow() {
            @Override public long tick() { return 8L; }
            @Override public boolean hasTime() { return true; }
        });
        waiter.join(TimeUnit.SECONDS.toMillis(1));
        assertFalse(waiter.isAlive());
        if (failure.get() != null) throw new AssertionError(failure.get());
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - cancelAt) < 400L);
        assertTrue(gate.isCancelled());
        assertFalse(gate.isDone() && !gate.isCancelled());
        assertNull(image.get());
        assertEquals(1, captures.get());
        assertEquals(0, executor.requestVision().postUpgradeCaptures());
        assertEquals(0, executor.requestVision().postUpgradeWaits());
    }

    @Test
    public void upgradeDuringOrdinaryCaptureSkipsBlockingWait() {
        var captures = new AtomicInteger();
        VisionCapture capture = param -> {
            captures.incrementAndGet();
            return new CompletableFuture<>();
        };
        var association = new ObservationRequestVision();
        var pending = new CompletableFuture<VisionCaptureResult>();
        association.noteOrdinaryCaptureStarted(pending, false);
        long start = System.nanoTime();
        association.onStructuredFirstUpgrade();
        var frame = association.awaitOrdinaryCapture(pending, true);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        assertTrue(elapsedMs < 200L);
        assertTrue(pending.isCancelled());
        assertEquals(0, captures.get());
        assertTrue(frame == null);
        assertEquals(0, association.postUpgradeWaits());
    }

    @Test
    public void firstTurnStructuredFirstNeverWaitsOnScreenshotFuture() throws Exception {
        var captures = new AtomicInteger();
        var idle = new IdleVision();
        var binding = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
        idle.accept(new PassiveFrame(new AnirufRef(binding), 4L, 40L, ORIGIN,
                List.of(new PassiveFrame.Contact(binding, "minecraft:husk", ORIGIN,
                        true, null, null, ThreatObservationMode.CURRENT_CONFIRMED))));
        var vision = new AgentVision(Runnable::run, null, null, () -> 40L, param -> {
            captures.incrementAndGet();
            return new CompletableFuture<>();
        }, idle);
        var executor = AgentToolExecutor.forVisionTests(vision, ObservationDeliveryRollback.NONE);
        executor.judgeAt(40L);
        var modelCalls = new AtomicInteger();
        QueryModelClient model = new QueryModelClient() {
            @Override public boolean supportsImageInput() { return false; }

            @Override public ModelTurn complete(String system, List<ChatMessage> conversation) {
                if (modelCalls.incrementAndGet() == 1) {
                    assertTrue(conversation.get(0).getContent().contains("CURRENT_CONFIRMED"));
                    var turn = new ModelTurn();
                    turn.setText("ok");
                    return turn;
                }
                throw new AssertionError("extra call");
            }
        };
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty()).transcript(root.transcript())
                    .userText("look").toolExecutor(executor).modelClient(model).maxTurns(2).build());
        }
        assertEquals(0, captures.get());
        assertEquals(1, modelCalls.get());
    }

    @Test
    public void preparePassiveHuskProducesThreatFacts() {
        var idle = new IdleVision();
        var mob = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
        idle.accept(new PassiveFrame(new AnirufRef(mob), 8L, 108L, ORIGIN,
                List.of(new PassiveFrame.Contact(mob, "minecraft:husk", ORIGIN, true, null, null,
                        ThreatObservationMode.CURRENT_CONFIRMED))));
        var executor = AgentToolExecutor.withoutVision(idle);
        executor.judgeAt(108L);
        executor.prepareAuthorizedPassiveObservation(UUID.randomUUID());
        var pack = executor.structuredObservationPack();
        assertNotNull(pack);
        assertFalse(pack.isEmpty());
        assertEquals("CURRENT_CONFIRMED", pack.getThreats().get(0).getMode());
    }

    @Test
    public void queryLoopProviderBodyIncludesThreatPredictionAndSelfItems() throws Exception {
        var idle = new IdleVision();
        var mob = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
        var binding = new AnirufRef(mob);
        var subject = new SubjectKey(mob.dimensionKey(), mob.uuid(), null);
        idle.history.publish(new ObservedFrame(binding, 0L, 100L, Vec3d.ZERO,
                Map.of(subject, trackedHusk(Vec3d.of(6, 0, 0)))));
        idle.history.publish(new ObservedFrame(binding, 4L, 104L, Vec3d.ZERO,
                Map.of(subject, trackedHusk(Vec3d.of(5.6, 0, 0)))));
        idle.accept(new PassiveFrame(binding, 8L, 108L, ORIGIN,
                List.of(new PassiveFrame.Contact(mob, "minecraft:husk", ORIGIN, true, null, null,
                        ThreatObservationMode.CURRENT_CONFIRMED))));
        var executor = AgentToolExecutor.withoutVision(idle);
        executor.judgeAt(108L);
        var modelCalls = new AtomicInteger();
        QueryModelClient model = new QueryModelClient() {
            @Override public boolean supportsImageInput() { return false; }

            @Override public ModelTurn complete(String system, List<ChatMessage> conversation) {
                if (modelCalls.incrementAndGet() == 1) {
                    var wire = StructuredObservationDelivery.wireCopy(conversation);
                    String body = wire.stream().map(ChatMessage::getContent).filter(c -> c != null && !c.isBlank())
                            .reduce("", (left, right) -> left + "\n" + right);
                    assertTrue(body.contains("structured_observation"));
                    assertTrue(body.contains("CURRENT_CONFIRMED"));
                    assertTrue(body.contains("\"self_items\""));
                    assertTrue(body.contains("\"status\":\"not_sampled\""));
                    assertTrue(body.contains("\"prediction\""));
                    assertTrue(body.contains("\"subjects\""));
                    assertTrue(body.contains("minecraft:husk"));
                    var turn = new ModelTurn();
                    turn.setText("ok");
                    return turn;
                }
                throw new AssertionError("extra call");
            }
        };
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty()).transcript(root.transcript())
                    .userText("look").toolExecutor(executor).modelClient(model).maxTurns(2).build());
        }
        assertEquals(1, modelCalls.get());
        assertTrue(executor.structuredFirstDelivery());
    }

    @Test
    public void visibleSheepOnlyDoesNotSetStructuredFirst() throws Exception {
        var idle = new IdleVision();
        var sheep = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
        var binding = new AnirufRef(sheep);
        idle.accept(new PassiveFrame(binding, 4L, 40L, ORIGIN,
                List.of(new PassiveFrame.Contact(sheep, "minecraft:sheep", ORIGIN, false, null, null, null))));
        var executor = AgentToolExecutor.withoutVision(idle);
        executor.judgeAt(40L);
        var modelCalls = new AtomicInteger();
        QueryModelClient model = new QueryModelClient() {
            @Override public boolean supportsImageInput() { return false; }

            @Override public ModelTurn complete(String system, List<ChatMessage> conversation) {
                if (modelCalls.incrementAndGet() == 1) {
                    assertFalse(executor.structuredFirstDelivery());
                    var turn = new ModelTurn();
                    turn.setText("ok");
                    return turn;
                }
                throw new AssertionError("extra call");
            }
        };
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty()).transcript(root.transcript())
                    .userText("look").toolExecutor(executor).modelClient(model).maxTurns(2).build());
        }
        assertEquals(1, modelCalls.get());
        assertFalse(executor.structuredFirstDelivery());
    }

    @Test
    public void dedicatedInstallReadsTheIdleVisionPassiveSensesWrites() throws Exception {
        var shared = new IdleVision();
        Consumer<PassiveFrame> passiveListener = shared::accept;
        var mob = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
        var frame = new PassiveFrame(new AnirufRef(mob), 8L, 108L, ORIGIN,
                List.of(new PassiveFrame.Contact(mob, "minecraft:husk", ORIGIN, true, null, null,
                        ThreatObservationMode.CURRENT_CONFIRMED)));
        var instance = temporary.newFolder().toPath();
        Storage.install(new StorageRoots(() -> instance, () -> instance.resolve("world")));
        var bootstrap = new AgentServerBootstrap();
        try {
            var tools = new AgentToolSource(directSession(), type -> null,
                    param -> ConsoleCommandResult.ok(List.of(), true));
            EntityRead entities = entity -> null;
            var workspace = bootstrap.installCurrent(silentEvents(), Runnable::run, silentOutput(), tools,
                    unboundSession(), entities, offlinePlayers(), null, shared);
            var installed = (AgentToolExecutor) workspace.queryTools(new ToolPolicyParam(false, true, false)).getExecutor();
            passiveListener.accept(frame);
            installed.judgeAt(108L);
            installed.prepareAuthorizedPassiveObservation(UUID.randomUUID());
            assertEquals("CURRENT_CONFIRMED", installed.structuredObservationPack().getThreats().get(0).getMode());
            assertEquals("minecraft:husk", installed.structuredFacts().getRows().get(0).getTypeKey());

            var otherSight = new IdleVision();
            var roots = new StorageRoots(() -> instance, () -> instance.resolve("other"));
            var session = directSession();
            try (var otherWorkspace = WorkspaceSession.open(roots)) {
                var registry = ConsoleMcpWiring.agentRegistry(param -> ConsoleCommandResult.ok(List.of(), true),
                        getClass().getClassLoader(), new WorkspaceBindings(otherWorkspace)::modelTool);
                try (var dispatcher = new McpToolDispatcher(registry, session)) {
                    var other = (AgentToolExecutor) AgentToolExecutor.bind(dispatcher, new ToolPolicyParam(false, true, false),
                            null, new ObservationCues(), otherSight).getExecutor();
                    other.judgeAt(108L);
                    other.prepareAuthorizedPassiveObservation(UUID.randomUUID());
                    assertTrue(other.structuredFacts() == null || other.structuredFacts().isEmpty());
                    assertTrue(other.structuredObservationPack() == null);
                }
            }
        } finally {
            bootstrap.close();
            Storage.clear();
        }
    }

    @Test
    public void agentWorkspaceQueryToolsPassesObservationDeliveryRollback() throws Exception {
        var instance = temporary.newFolder().toPath();
        var roots = new StorageRoots(() -> instance, () -> instance.resolve("world"));
        var session = new McpToolDispatcher.Session() {
            @Override public <T> CompletableFuture<T> submit(Supplier<T> operation) {
                return CompletableFuture.supplyAsync(operation, Runnable::run);
            }

            @Override public Executor worker() { return Runnable::run; }
        };
        try (var workspace = WorkspaceSession.open(roots)) {
            var registry = ConsoleMcpWiring.agentRegistry(ignored -> ConsoleCommandResult.ok(List.of(), true),
                    getClass().getClassLoader(), new WorkspaceBindings(workspace)::modelTool);
            try (var dispatcher = new McpToolDispatcher(registry, session)) {
                var policy = new ToolPolicyParam(false, true, false);
                policy.setObservationDeliveryRollback(ObservationDeliveryRollback.ORDINARY_IMAGES);
                var bound = AgentToolExecutor.bind(dispatcher, policy, null, new ObservationCues());
                assertFalse(bound.getExecutor().observationDeliveryRollback().observationImagesEnabled());
                assertTrue(bound.getExecutor().observationDeliveryRollback().structuredWireEnabled());
            }
        }
    }

    @Test
    public void movingPlayerWithoutEnemiesReachesProviderWithForecast() throws Exception {
        var idle = new IdleVision();
        var body = new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));
        var player = new SubjectKey("minecraft:overworld", UUID.randomUUID(), null);
        idle.history.publish(new ObservedFrame(body, 0L, 100L, Vec3d.ZERO,
                Map.of(player, movingPlayer(Vec3d.of(6, 0, 0)))));
        idle.history.publish(new ObservedFrame(body, 4L, 104L, Vec3d.ZERO,
                Map.of(player, movingPlayer(Vec3d.of(5.6, 0, 0)))));
        idle.history.publish(new ObservedFrame(body, 8L, 108L, Vec3d.ZERO,
                Map.of(player, movingPlayer(Vec3d.of(5.2, 0, 0)))));
        var executor = AgentToolExecutor.withoutVision(idle);
        executor.judgeAt(108L);
        var modelCalls = new AtomicInteger();
        QueryModelClient model = new QueryModelClient() {
            @Override public boolean supportsImageInput() { return false; }

            @Override public ModelTurn complete(String system, List<ChatMessage> conversation) {
                if (modelCalls.incrementAndGet() == 1) {
                    String body = conversation.stream().map(ChatMessage::getContent)
                            .filter(content -> content != null && !content.isBlank())
                            .reduce("", (left, right) -> left + "\n" + right);
                    var sent = StructuredObservationDelivery.parseFromWireContent(body);
                    assertNotNull(sent);
                    assertNotNull(sent.getThreats());
                    assertTrue(sent.getThreats().isEmpty());
                    assertEquals(1, sent.getPrediction().getSubjects().size());
                    var forecast = sent.getPrediction().getSubjects().get(0);
                    assertEquals("minecraft:player", forecast.getTypeKey());
                    assertEquals("available", forecast.getStatus());
                    assertEquals(Integer.valueOf(4), forecast.getHorizonTicks());
                    assertFalse(executor.structuredFirstDelivery());
                    var turn = new ModelTurn();
                    turn.setText("ok");
                    return turn;
                }
                throw new AssertionError("extra call");
            }
        };
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty()).transcript(root.transcript())
                    .userText("look").toolExecutor(executor).modelClient(model).maxTurns(2).build());
        }
        assertEquals(1, modelCalls.get());
        assertFalse(executor.structuredFirstDelivery());
        assertTrue(executor.structuredObservationPack().getThreats().isEmpty());
    }

    private static McpToolDispatcher.Session directSession() {
        return new McpToolDispatcher.Session() {
            @Override public <T> CompletableFuture<T> submit(Supplier<T> operation) {
                return CompletableFuture.supplyAsync(operation, Runnable::run);
            }

            @Override public Executor worker() { return Runnable::run; }
        };
    }

    private static ServerEvents silentEvents() {
        return new ServerEvents() {
            @Override public void add(ServerEventListener listener) {}
            @Override public void remove(ServerEventListener listener) {}
        };
    }

    private static ServerChatOutput silentOutput() {
        return new ServerChatOutput() {
            @Override public void companion(String text) {}
            @Override public void system(String text) {}
        };
    }

    private static AnirufSession unboundSession() {
        return new AnirufSession() {
            @Override public Optional<AnirufRef> bound() { return Optional.empty(); }
            @Override public void bind(EntityRef controlledBody) {}
            @Override public void clear() {}
            @Override public void tick() {}
            @Override public void setTickDriver(AnirufTickDriver driver) {}
            @Override public AnirufTickDriver tickDriver() { return AnirufTickDrivers.noOp(); }
        };
    }

    private static PlayerRead offlinePlayers() {
        return new PlayerRead() {
            @Override public EntitySnapshot read(PlayerRef player) { return null; }
            @Override public boolean online(PlayerRef player) { return false; }
        };
    }

    private static ObservedContact trackedHusk(Vec3d position) {
        return new ObservedContact("minecraft:husk", position, true, true, null, null, null, null,
                ThreatObservationMode.CURRENT_CONFIRMED.name());
    }

    private static ObservedContact movingPlayer(Vec3d position) {
        return new ObservedContact("minecraft:player", position, false);
    }

    private static PassiveFrame sheepFrame(AnirufRef body, EntityRef sheep, long tick, long world, VecCoords position) {
        return new PassiveFrame(body, tick, world, ORIGIN,
                List.of(new PassiveFrame.Contact(sheep, "minecraft:sheep", position, false, null, null, null)));
    }

    private static AnirufSession boundSession(AnirufRef body) {
        return new AnirufSession() {
            @Override public Optional<AnirufRef> bound() { return Optional.of(body); }
            @Override public void bind(EntityRef controlledBody) {}
            @Override public void clear() {}
            @Override public void tick() {}
            @Override public void setTickDriver(AnirufTickDriver driver) {}
            @Override public AnirufTickDriver tickDriver() { return AnirufTickDrivers.noOp(); }
        };
    }

    private static mcbot.platform.api.entity.EntitySnapshot living(EntityRef ref, long worldTick) {
        return new mcbot.platform.api.entity.EntitySnapshot(ref, true,
                new EntityPlacement(ORIGIN, new Coords(0, 0, 0), worldTick, 1),
                new EntityIdentity(ref.uuid(), "", "minecraft:husk"),
                new EntityKinematics(ORIGIN, true, false, false),
                Optional.empty(), Optional.empty());
    }

    private static VisionCaptureResult frameWithIntent(long threatGameTime, List<VisionCaptureMark> marks) {
        var observer = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
        var frame = new VisionCaptureResult(observer, 40L, null, 0f, 0f, 512, 288, new byte[0], marks, false);
        frame.setThreatGameTime(threatGameTime);
        return frame;
    }
}