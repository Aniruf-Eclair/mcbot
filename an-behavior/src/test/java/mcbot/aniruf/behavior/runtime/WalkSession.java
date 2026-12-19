package mcbot.aniruf.behavior.runtime;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.aniruf.behavior.look.LookBehavior;
import mcbot.aniruf.behavior.move.MoveBehavior;
import mcbot.aniruf.behavior.move.domain.MoveAccess;
import mcbot.aniruf.behavior.move.domain.MoveParam;
import mcbot.aniruf.behavior.move.domain.MoveTicket;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.motion.scheduler.AnirufActionScheduler;
import mcbot.aniruf.motion.session.MotionSessionPulseEnrichment;
import mcbot.aniruf.navigation.route.domain.RouteParam;
import mcbot.aniruf.navigation.route.domain.RouteResult;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.activity.domain.AnirufUseActivityParam;
import mcbot.platform.api.aniruf.control.AnirufControlResolver;
import mcbot.platform.api.aniruf.control.AnirufControlState;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import mcbot.platform.api.aniruf.frame.AnirufAccessPorts;
import mcbot.platform.api.aniruf.motion.AnirufMotionAccess;
import mcbot.platform.api.aniruf.motion.domain.*;
import mcbot.platform.api.entity.*;

/** Session commit with the real resolver and pulse enrichment, plus optional ground physics. */
final class WalkSession implements AnirufSession, EntityRead, AnirufMotionAccess, AutoCloseable {
    static final String WORLD = "test:ground";
    final Thread server = Thread.currentThread();
    final EntityRef body = new EntityRef(UUID.randomUUID(), WORLD);
    final AnirufQueryQueue queries = new AnirufQueryQueue(this::bound);
    final AnirufActionScheduler actions = new AnirufActionScheduler();
    final MotionSessionPulseEnrichment posture = new MotionSessionPulseEnrichment();
    final SceneReferenceResolver references = new SceneReferenceResolver();
    final BehaviorRuntime behavior;
    final MoveBehavior moves;
    final LookBehavior looks;
    final Map<EntityRef, VecCoords> entityPositions = new HashMap<>();
    final List<String> diagnostics = new ArrayList<>();
    Consumer<String> log = diagnostics::add;
    boolean missingBody;
    boolean roundVelocity;
    private AnirufTickDriver driver = AnirufTickDrivers.noOp();
    private AnirufRef binding = new AnirufRef(body);
    AnirufControlState control = AnirufControlState.NEUTRAL;
    double x = .5, y = 64, z = .5, vx, vy, vz;
    int jumps;
    boolean jumpPulse;
    float pitch;
    List<AnirufUseActivityParam> uses = List.of();
    float yaw = -90;
    int turns, time;
    boolean grounded = true;
    Boolean horizontalCollision;
    int reads;

    WalkSession(AnirufQuery<RouteParam, RouteResult> route) {
        this(route, null);
    }

    WalkSession(AnirufQuery<RouteParam, RouteResult> route, MoveAccess access) {
        this(route, route, access);
    }

    WalkSession(AnirufQuery<RouteParam, RouteResult> planRoute,
            AnirufQuery<RouteParam, RouteResult> prefetchRoute, MoveAccess access) {
        behavior = new BehaviorRuntime(this, actions);
        moves = new MoveBehavior(behavior, this, queries, planRoute, prefetchRoute, access, references, () -> time,
                line -> log.accept(line));
        looks = new LookBehavior(behavior, this, access == null ? null : access.getBlocks(), references, () -> time);
    }

    MoveTicket move(double x) {
        return moves.move(new MoveParam(WORLD, new Vec3d(x, 64, .5)));
    }

    @Override public Optional<AnirufRef> bound() { return Optional.ofNullable(binding); }
    @Override public void bind(EntityRef ref) { binding = new AnirufRef(ref); }
    @Override public void clear() {
        binding = null;
        driver = AnirufTickDrivers.noOp();
    }
    @Override public AnirufTickDriver tickDriver() { return driver; }
    @Override public void setTickDriver(AnirufTickDriver value) { driver = value; }

    void frame() {
        time++;
        behavior.beforeTick();
        tick();
        queries.tick(time);
    }

    @Override public void tick() {
        control = AnirufControlState.NEUTRAL;
        jumpPulse = false;
        uses = List.of();
        if (binding == null) return;
        var sink = AnirufTickSinkCollector.create();
        driver.tick(binding, time, sink);
        control = AnirufControlResolver.resolve(time, sink.controlOffers());
        posture.enrich(binding, time, sink, control, view(), activities());
        sink.pulses().commitPulses(new AnirufAccessPorts(binding, this, null, null));
        uses = sink.uses();
    }

    void travel() {
        // Default walking acceleration and ground drag on an ordinary block.
        travel(.098, .546);
    }

    void travel(double acceleration, double drag) {
        var axes = control.forViewYaw(yaw);
        double sin = Math.sin(Math.toRadians(yaw));
        double cos = Math.cos(Math.toRadians(yaw));
        vx += (cos * axes.strafe() - sin * axes.forward()) * acceleration;
        vz += (cos * axes.forward() + sin * axes.strafe()) * acceleration;
        x += vx;
        z += vz;
        vx *= drag;
        vz *= drag;
    }

    private EntityView view() {
        return new EntityView(yaw, pitch, VecCoords.of(x, y + 1.62, z), Optional.empty(), Optional.empty());
    }

    @Override public EntitySnapshot read(EntityRef entity) {
        assertSame(server, Thread.currentThread());
        if (!binding.entity().equals(entity)) {
            var point = entityPositions.get(entity);
            if (point == null) throw new IllegalStateException("Entity no longer present");
            var placement = new EntityPlacement(point, new Coords((int) point.x(), (int) point.y(), (int) point.z()),
                    time, time);
            return new EntitySnapshot(entity, true, placement, new EntityIdentity(entity.uuid(), "Sheep", "minecraft:sheep"),
                    new EntityKinematics(VecCoords.of(0, 0, 0), true, false, false), Optional.empty(), Optional.empty());
        }
        reads++;
        if (missingBody) return null;
        var pos = new EntityPlacement(VecCoords.of(x, y, z), new Coords((int) Math.floor(x), (int) Math.floor(y),
                (int) Math.floor(z)), time, time);
        var identity = new EntityIdentity(entity.uuid(), "Companion", "minecraft:player");
        var velocity = roundVelocity ? VecCoords.of(Math.round(vx * 10) / 10., Math.round(vy * 10) / 10.,
                Math.round(vz * 10) / 10.) : VecCoords.of(vx, vy, vz);
        var speed = new EntityKinematics(velocity, grounded, false, false, horizontalCollision);
        return new EntitySnapshot(entity, true, pos, identity, speed, Optional.of(view()), Optional.empty());
    }

    @Override public AnirufLookResult look(AnirufRef self, AnirufLookParam param) {
        assertSame(binding, self);
        yaw = param.getYaw();
        pitch = param.getPitch();
        turns++;
        return new AnirufLookResult();
    }

    @Override public AnirufBodyTurnResult turnBody(AnirufRef self, AnirufBodyTurnParam param) {
        return new AnirufBodyTurnResult();
    }

    @Override public AnirufLocomotionResult applyLocomotion(AnirufRef self, AnirufLocomotionParam param) {
        throw new AssertionError("Expected a control offer");
    }
    @Override public AnirufJumpResult jump(AnirufRef self, AnirufJumpParam param) {
        assertTrue(grounded);
        assertFalse(control.neutral());
        jumpPulse = true;
        jumps++;
        return new AnirufJumpResult();
    }

    @Override public void close() {
        behavior.close();
        queries.close();
    }
}