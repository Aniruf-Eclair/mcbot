package mcbot.forge.entity;

import mcbot.aniruf.perception.events.PerceptionMemory;
import mcbot.forge.server.perception.ForgePerceptionEvents;
import mcbot.forge.world.environment.ForgeWorldEnvironmentRead;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import mcbot.agent.integration.wake.AgentWakeGateway;
import mcbot.agent.runtime.port.EnvironmentQueryChannel;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.attention.wake.WakeRuntime;
import mcbot.attention.wake.WakeSink;
import mcbot.attention.wake.WakeSourceRegistry;
import mcbot.attention.wake.source.GazeWakeController;
import mcbot.attention.wake.domain.WakeProposal;
import mcbot.task.scheduler.SessionTaskCoordinator;
import mcbot.task.spec.TaskHandler;
import mcbot.agent.integration.mcp.AgentVision;
import mcbot.agent.integration.mcp.IdleVision;
import mcbot.aniruf.perception.survey.PassiveSenses;
import mcbot.platform.api.server.ServerIdleListener;
import java.util.concurrent.atomic.AtomicLong;
import mcbot.aniruf.embodiment.AnirufEmbodimentLifecycle;
import mcbot.aniruf.behavior.move.domain.MoveAccess;
import mcbot.aniruf.behavior.information.BehaviorWordPaths;
import mcbot.aniruf.behavior.look.LookBehavior;
import mcbot.aniruf.behavior.move.MoveBehavior;
import mcbot.aniruf.behavior.runtime.BehaviorRuntime;
import mcbot.aniruf.information.AnirufWordPaths;
import mcbot.aniruf.motion.scheduler.AnirufActionScheduler;
import mcbot.attention.algorithm.WordGraphRuntime;
import mcbot.attention.algorithm.domain.WordGraphOpenParam;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.block.ForgeBlockRead;
import mcbot.forge.aniruf.ForgeAnirufAccessPortSource;
import mcbot.forge.aniruf.ForgeAnirufActionCommit;
import mcbot.forge.aniruf.ForgeAnirufQueries;
import mcbot.forge.aniruf.ForgeAnirufSession;
import mcbot.forge.aniruf.ForgeAnirufSessionTickCommit;
import mcbot.forge.aniruf.ForgeAnirufViewChunks;
import mcbot.forge.aniruf.ForgeIdleGazeAttention;
import mcbot.forge.aniruf.activity.ForgeAnirufActivityEngine;
import mcbot.forge.aniruf.motion.ForgeAnirufMovementBridge;
import mcbot.forge.aniruf.ForgeAnirufTickBus;
import mcbot.forge.aniruf.ForgeAnirufTickScheduler;
import mcbot.forge.aniruf.attack.ForgeAnirufAttackAccess;
import mcbot.forge.aniruf.inventory.backpack.ForgeAnirufBackpackAccess;
import mcbot.forge.aniruf.inventory.equipment.ForgeAnirufEquipmentAccess;
import mcbot.forge.aniruf.inventory.mainhand.ForgeAnirufMainHandAccess;
import mcbot.forge.aniruf.inventory.offhand.ForgeAnirufOffhandAccess;
import mcbot.forge.aniruf.interact.ForgeAnirufInteractAccess;
import mcbot.forge.aniruf.embodiment.ForgeAnirufEmbodiment;
import mcbot.forge.aniruf.embodiment.ForgeAnirufEmbodimentOutput;
import mcbot.forge.aniruf.motion.ForgeAnirufMotionAccess;
import mcbot.forge.aniruf.status.ForgeAnirufStatusRead;
import mcbot.forge.entity.blockentity.ForgeBlockEntityRead;
import mcbot.forge.entity.detail.ForgeEntityDetailRead;
import mcbot.forge.entity.hostile.ForgeHostileEntityCatalog;
import mcbot.forge.entity.player.ForgePlayerRead;
import mcbot.forge.entity.simulate.ForgeEntitySimulation;
import mcbot.forge.entity.vision.ForgeVisionCapture;
import mcbot.forge.entity.vision.ForgeVisionRead;
import mcbot.forge.interact.ForgeEntityInteractAccess;
import mcbot.forge.interact.ForgeInteractEvents;
import mcbot.forge.server.ForgeServerEvents;
import mcbot.forge.console.ForgeConsoleCommands;
import mcbot.platform.console.Console;
import mcbot.forge.world.collision.ForgeWorldCollisionRead;
import mcbot.forge.world.entities.ForgeWorldEntitiesRead;
import mcbot.forge.world.raycast.ForgeWorldRaycastRead;
import mcbot.forge.world.terrain.ForgeWorldTerrainRead;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.platform.api.block.BlockRead;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.simulate.EntitySimulation;
import mcbot.platform.api.entity.blockentity.BlockEntityRead;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.hostile.HostileEntityCatalog;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.embodiment.AnirufEmbodiment;
import mcbot.platform.api.aniruf.embodiment.AnirufEmbodimentListener;
import mcbot.platform.api.aniruf.AnirufTickBus;
import mcbot.platform.api.aniruf.AnirufTickScheduler;
import mcbot.platform.api.aniruf.frame.AnirufAccessPortSource;
import mcbot.platform.api.aniruf.attack.AnirufAttackAccess;
import mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess;
import mcbot.platform.api.aniruf.inventory.equipment.AnirufEquipmentAccess;
import mcbot.platform.api.aniruf.inventory.mainhand.AnirufMainHandAccess;
import mcbot.platform.api.aniruf.inventory.offhand.AnirufOffhandAccess;
import mcbot.platform.api.aniruf.interact.AnirufInteractAccess;
import mcbot.platform.api.aniruf.motion.AnirufMotionAccess;
import mcbot.platform.api.aniruf.status.AnirufStatusRead;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.platform.api.entity.vision.VisionCapture;
import mcbot.platform.api.entity.vision.VisionRead;
import mcbot.platform.api.world.collision.WorldCollisionRead;
import mcbot.platform.api.world.entities.WorldEntitiesRead;
import mcbot.platform.api.interact.EntityInteractAccess;
import mcbot.platform.api.interact.InteractEvents;
import mcbot.platform.api.server.ServerEvents;
import mcbot.platform.api.world.raycast.WorldRaycastRead;
import mcbot.platform.api.world.terrain.WorldTerrainRead;
import net.minecraft.server.MinecraftServer;

/** Live platform ports for one dedicated/integrated server instance. */
public final class ForgePlatformContext {
    private static volatile ForgePlatformContext active;

    private final Supplier<MinecraftServer> server;
    private final ForgeEntityRead entityRead;
    private final ForgeEntityDetailRead entityDetails;
    private final ForgePlayerRead playerRead;
    private final ForgeAnirufTickBus anirufTickBus;
    private final ForgeAnirufTickScheduler anirufTickScheduler;
    private final AtomicLong anirufLastDispatchWorldTime;
    private final ForgeAnirufAccessPortSource anirufAccessPortSource;
    private final ForgeAnirufActionCommit anirufActionCommit;
    private final ForgeAnirufMovementBridge anirufMovementBridge;
    private final ForgeAnirufActivityEngine anirufActivityEngine;
    private final ForgeAnirufSessionTickCommit anirufSessionTickCommit;
    private final ForgeAnirufSession anirufSession;
    private final SessionTaskCoordinator sessionTasks;
    private final ForgeAnirufQueries anirufQueries;
    private final PerceptionMemory perceptionEvents;
    private final ForgeIdleGazeAttention idleGaze;
    private final SceneReferenceResolver sceneReferences;
    private final BehaviorRuntime behavior;
    private final MoveBehavior moves;
    private final LookBehavior looks;
    private final ForgeAnirufViewChunks anirufViewChunks;
    private final ForgeAnirufStatusRead anirufStatus;
    private final ForgeAnirufEmbodiment anirufEmbodiment;
    private final AnirufEmbodimentListener anirufEmbodimentListener;
    private final ForgeBlockEntityRead blockEntityRead;
    private final ForgeBlockRead blockRead;
    private final ForgeHostileEntityCatalog hostileEntityCatalog;
    private final ForgeEntitySimulation entitySimulation;
    private final ForgeAnirufAttackAccess anirufAttack;
    private final ForgeAnirufInteractAccess anirufInteract;
    private final ForgeAnirufMotionAccess anirufMotion;
    private final ForgeAnirufBackpackAccess anirufBackpack;
    private final ForgeAnirufMainHandAccess anirufMainHand;
    private final ForgeAnirufOffhandAccess anirufOffhand;
    private final ForgeAnirufEquipmentAccess anirufEquipment;
    private final ForgeWorldRaycastRead worldRaycast;
    private final ForgeWorldEntitiesRead worldEntities;
    private final ForgeWorldTerrainRead worldTerrain;
    private final ForgeWorldCollisionRead worldCollision;
    private final ForgeVisionRead vision;
    private final ForgeVisionCapture visionCapture;
    private final IdleVision idleVision;
    private final AgentVision agentVision;
    private final ServerIdleListener idle;
    private final ForgeEntityInteractAccess entityInteract;
    private final ForgeInteractEvents interactEvents;
    private final ForgeServerEvents serverEvents;
    private final WordGraphRuntime wordGraph;
    private final WakeRuntime wakeRuntime;
    private AgentWakeGateway wakeGateway;
    private AnirufRef wakeBindingRef;
    private String wakeBindingDimension;
    private long wakeBindingGeneration;
    private volatile boolean anirufStopped;

    private ForgePlatformContext(MinecraftServer server) {
        this.server = () -> server;
        this.wakeRuntime = new WakeRuntime(WakeSourceRegistry.scan(GazeWakeController.class));
        this.entityRead = new ForgeEntityRead(this.server);
        this.entityDetails = new ForgeEntityDetailRead(this.server);
        this.blockEntityRead = new ForgeBlockEntityRead(this.server);
        this.blockRead = new ForgeBlockRead(this.server);
        this.hostileEntityCatalog = new ForgeHostileEntityCatalog(this.server);
        this.anirufTickBus = new ForgeAnirufTickBus();
        this.anirufLastDispatchWorldTime = new AtomicLong(0L);
        this.anirufTickScheduler = new ForgeAnirufTickScheduler(this.server, anirufLastDispatchWorldTime);
        this.anirufAccessPortSource = new ForgeAnirufAccessPortSource();
        this.anirufActionCommit = new ForgeAnirufActionCommit(anirufAccessPortSource);
        this.anirufMovementBridge = new ForgeAnirufMovementBridge();
        this.anirufEmbodiment = new ForgeAnirufEmbodiment(this.server);
        this.anirufSession = new ForgeAnirufSession(this.server, anirufTickScheduler, anirufLastDispatchWorldTime);
        this.anirufEmbodimentListener = new AnirufEmbodimentLifecycle(
                anirufEmbodiment, anirufSession, new ForgeAnirufEmbodimentOutput(server));
        this.anirufStatus = new ForgeAnirufStatusRead(this.server, anirufSession);
        this.anirufAttack = new ForgeAnirufAttackAccess(this.server, anirufSession);
        this.anirufInteract = new ForgeAnirufInteractAccess(this.server, anirufSession);
        this.anirufActivityEngine =
                new ForgeAnirufActivityEngine(this.server, anirufSession, anirufAttack, anirufInteract);
        this.playerRead = new ForgePlayerRead(entityRead, this.server, () -> anirufSession.bound().map(a -> a.uuid()));
        this.entitySimulation = new ForgeEntitySimulation(this.server, entityRead);
        this.entitySimulation.applyServerConfig(server);
        this.anirufMotion = new ForgeAnirufMotionAccess(this.server, anirufSession);
        this.anirufBackpack = new ForgeAnirufBackpackAccess(this.server, anirufSession);
        this.anirufMainHand = new ForgeAnirufMainHandAccess(this.server, anirufSession);
        this.anirufOffhand = new ForgeAnirufOffhandAccess(this.server, anirufSession);
        this.anirufEquipment = new ForgeAnirufEquipmentAccess(this.server, anirufSession);
        this.anirufAccessPortSource.wire(anirufMotion, anirufAttack, anirufInteract);
        this.worldRaycast = new ForgeWorldRaycastRead(this.server);
        this.anirufViewChunks = new ForgeAnirufViewChunks(worldRaycast);
        this.worldEntities = new ForgeWorldEntitiesRead(this.server);
        this.worldTerrain = new ForgeWorldTerrainRead(this.server);
        this.worldCollision = new ForgeWorldCollisionRead(this.server);
        this.visionCapture = new ForgeVisionCapture(!server.isDedicatedServer());
        this.vision = new ForgeVisionRead(this.server, entityRead, worldRaycast, worldEntities);
        this.perceptionEvents = new PerceptionMemory(new ForgePerceptionEvents(server, anirufSession));
        this.idleGaze = new ForgeIdleGazeAttention(() -> anirufSession.bound().orElse(null), perceptionEvents,
                wakeRuntime);
        this.anirufSessionTickCommit = new ForgeAnirufSessionTickCommit(
                anirufAccessPortSource, entityRead, anirufMovementBridge, anirufActivityEngine, idleGaze);
        this.anirufSession.wire(anirufSessionTickCommit, anirufEmbodimentListener);
        var behaviorHost = new AtomicReference<BehaviorRuntime>();
        var taskHandlers = new ArrayList<TaskHandler<?>>();
        taskHandlers.addAll(AnirufQueryQueue.taskHandlers());
        taskHandlers.addAll(BehaviorRuntime.taskHandlers(behaviorHost));
        this.sessionTasks = new SessionTaskCoordinator(taskHandlers);
        this.anirufQueries = new ForgeAnirufQueries(anirufSession::bound, anirufStatus, entityRead, entityDetails,
                vision, worldEntities, blockRead, worldTerrain, worldCollision, worldRaycast,
                new ForgeWorldEnvironmentRead(this.server), perceptionEvents, anirufBackpack, anirufMainHand,
                anirufOffhand, anirufEquipment, sessionTasks);
        this.idleVision = new IdleVision();
        var passive = new PassiveSenses(anirufSession, entityRead, vision, anirufQueries.getPerception().getMemory(),
                idleVision::accept, idleGaze::observe);
        this.agentVision = server.isDedicatedServer() ? null
                : new AgentVision(server::execute, anirufSession, entityRead, server::getTickCount, visionCapture,
                        idleVision);
        this.idle = window -> {
            if (anirufStopped) return;
            anirufQueries.getQueue().onIdle(window);
            passive.onIdle(window);
        };
        this.sceneReferences = new SceneReferenceResolver();
        var behaviorActions = new AnirufActionScheduler();
        this.behavior = new BehaviorRuntime(anirufSession, behaviorActions, sessionTasks);
        behaviorHost.set(behavior);
        var moveAccess = new MoveAccess(entityDetails, blockRead, worldCollision, anirufBackpack, playerRead);
        this.moves = new MoveBehavior(behavior, entityRead, anirufQueries.getQueue(), anirufQueries.getRoute(),
                moveAccess, sceneReferences, server::getTickCount);
        this.looks = new LookBehavior(behavior, entityRead, blockRead, sceneReferences, server::getTickCount);
        this.entityInteract = new ForgeEntityInteractAccess(this.server);
        this.interactEvents = new ForgeInteractEvents();
        this.serverEvents = new ForgeServerEvents();
        this.wordGraph = openWordGraph();
    }

    static WordGraphRuntime openWordGraph() {
        return WordGraphRuntime.openCurrent(new WordGraphOpenParam(List.of(new AnirufWordPaths(), new BehaviorWordPaths())));
    }

    public WordGraphRuntime wordGraph() { return wordGraph; }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.STATE})
    public WakeRuntime wakeRuntime() { return wakeRuntime; }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.STATE})
    public WakeSink wakeSink() { return wakeRuntime; }

    /** Server-thread assembly point: replaces any previous gateway and applies the current binding scope. */
    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.STATE})
    public synchronized void attachAgentWake(EnvironmentQueryChannel channel) {
        if (wakeGateway != null) {
            wakeGateway.close();
            wakeGateway = null;
        }
        if (channel == null) return;
        wakeGateway = new AgentWakeGateway(channel, () -> server.get().getTickCount());
        if (wakeRuntime.isBound()) {
            wakeGateway.updateScope(wakeRuntime.dimensionKey(), wakeRuntime.bindingGeneration());
        }
    }

    /** Server-thread tick: tracks the bound body scope, then drains and offers wake proposals to the gateway. */
    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.EVENT})
    public synchronized void tickWake(long serverTick) {
        AnirufRef ref = anirufSession.bound().orElse(null);
        if (ref == null) {
            if (wakeRuntime.isBound()) wakeRuntime.unbind();
            if (wakeGateway != null && wakeGateway.isBound()) wakeGateway.unbind();
            wakeBindingRef = null;
            wakeBindingDimension = null;
            return;
        }
        String dimension = ref.dimensionKey();
        if (wakeBindingRef != ref || !Objects.equals(wakeBindingDimension, dimension)) {
            wakeBindingGeneration++;
            wakeBindingRef = ref;
            wakeBindingDimension = dimension;
            wakeRuntime.setScope(dimension, wakeBindingGeneration);
            if (wakeGateway != null) wakeGateway.updateScope(dimension, wakeBindingGeneration);
        }
        if (wakeGateway == null) return;
        for (WakeProposal proposal : wakeRuntime.tick(serverTick)) {
            wakeGateway.offer(proposal);
        }
        wakeGateway.tick(serverTick);
    }

    public AgentVision agentVision() { return agentVision; }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public IdleVision idleVision() { return idleVision; }

    public ServerIdleListener idle() { return idle; }

    public static void install(MinecraftServer server) {
        if (active != null) active.stopAniruf();
        active = new ForgePlatformContext(server);
        Console.install(new ForgeConsoleCommands(active.server));
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static void shutdown() {
        ForgePlatformContext ctx = active;
        if (ctx != null) {
            ctx.stopAniruf();
            ctx.anirufEmbodiment.release();
            ctx.anirufSession.clear();
        }
        Console.clear();
        active = null;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static ForgePlatformContext get() {
        ForgePlatformContext ctx = active;
        if (ctx == null) throw new IllegalStateException("No active ForgePlatformContext");
        return ctx;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static ForgePlatformContext getOrNull() {
        return active;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public boolean isActiveFor(MinecraftServer source) {
        return belongsTo(source) && source.isRunning();
    }

    /** Stopping events still belong to this server after isRunning() becomes false. */
    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.STATE})
    public boolean belongsTo(@InfoParam(ParamTag.SOURCE) MinecraftServer source) {
        return active == this && server.get() == source;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public EntityRead entities() {
        return entityRead;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public EntityDetailRead entityDetails() {
        return entityDetails;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public PlayerRead players() {
        return playerRead;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public AnirufSession anirufSession() {
        return anirufSession;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public ForgeAnirufQueries anirufQueries() {
        return anirufQueries;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public SceneReferenceResolver sceneReferences() {
        return sceneReferences;
    }

    /** Submit and cancel moves on the server thread. */
    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public BehaviorRuntime behavior() {
        return behavior;
    }

    /** Shared by behavior jobs and companion queries; {@link #stopAniruf()} closes dependents first. */
    public SessionTaskCoordinator tasks() {
        return sessionTasks;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public MoveBehavior moves() {
        return moves;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public LookBehavior looks() {
        return looks;
    }

    /** Cancel task-owned routes before closing the queue shared with other world queries. */
    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public void stopAniruf() {
        anirufStopped = true;
        wordGraph.close();
        anirufSessionTickCommit.stopIdleGaze();
        perceptionEvents.close();
        behavior.close();
        anirufQueries.getQueue().close();
        anirufViewChunks.close();
        visionCapture.close();
        if (wakeGateway != null) {
            wakeGateway.close();
            wakeGateway = null;
        }
        wakeBindingRef = null;
        wakeBindingDimension = null;
        wakeRuntime.close();
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public ForgeAnirufViewChunks anirufViewChunks() {
        return anirufViewChunks;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public AnirufStatusRead anirufStatus() {
        return anirufStatus;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public AnirufEmbodiment anirufEmbodiment() {
        return anirufEmbodiment;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public AnirufEmbodimentListener anirufEmbodimentListener() {
        return anirufEmbodimentListener;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public AnirufTickBus anirufTickBus() {
        return anirufTickBus;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public AnirufTickScheduler anirufTickScheduler() {
        return anirufTickScheduler;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public BlockEntityRead blockEntities() {
        return blockEntityRead;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public BlockRead blocks() {
        return blockRead;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public HostileEntityCatalog hostileEntities() {
        return hostileEntityCatalog;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public EntitySimulation entitySimulation() {
        return entitySimulation;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public AnirufAttackAccess anirufAttack() {
        return anirufAttack;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public AnirufInteractAccess anirufInteract() {
        return anirufInteract;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public AnirufMotionAccess anirufMotion() {
        return anirufMotion;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public AnirufBackpackAccess anirufBackpack() {
        return anirufBackpack;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public AnirufMainHandAccess anirufMainHand() {
        return anirufMainHand;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public AnirufOffhandAccess anirufOffhand() {
        return anirufOffhand;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public AnirufEquipmentAccess anirufEquipment() {
        return anirufEquipment;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public ForgeAnirufMovementBridge anirufMovementBridge() {
        return anirufMovementBridge;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public AnirufAccessPortSource anirufAccessPorts() {
        return anirufAccessPortSource;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public WorldRaycastRead worldRaycast() {
        return worldRaycast;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public WorldEntitiesRead worldEntities() {
        return worldEntities;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public WorldTerrainRead worldTerrain() {
        return worldTerrain;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public WorldCollisionRead worldCollision() {
        return worldCollision;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public VisionCapture visionCapture() {
        return visionCapture;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public VisionRead vision() {
        return vision;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public EntityInteractAccess entityInteract() {
        return entityInteract;
    }

    public InteractEvents interactEvents() {
        return interactEvents;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public ServerEvents serverEvents() {
        return serverEvents;
    }
}
