package mcbot.aniruf.motion.scheduler;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import mcbot.common.domain.Coords;
import mcbot.aniruf.motion.actuate.MotionActuation;
import mcbot.aniruf.motion.actuate.domain.MotionLocomotionIntent;
import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.aniruf.motion.locomotion.IdentityMotionLocomotionShaper;
import mcbot.aniruf.motion.scheduler.domain.ActionOffer;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.activity.domain.AnirufDigActivityParam;
import mcbot.platform.api.aniruf.attack.AnirufAttackAccess;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityResult;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockResult;
import mcbot.platform.api.aniruf.control.AnirufControlResolver;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import mcbot.platform.api.aniruf.frame.AnirufAccessPorts;
import mcbot.platform.api.aniruf.interact.AnirufInteractAccess;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseResult;
import mcbot.platform.api.aniruf.motion.AnirufMotionAccess;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufJumpParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufJumpResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionResult;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookResult;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import org.junit.Test;

/** Multi-lane scheduler: motion vs attack, incumbent, withdraw, combined sink. */
public class AnirufSchedulerLaneFlowTest {

    private static final String DIMENSION = "minecraft:overworld";
    private static final AnirufRef SELF = new AnirufRef(new EntityRef(UUID.randomUUID(), DIMENSION));
    private static final BlockRef BLOCK = new BlockRef(DIMENSION, new Coords(0, 0, 0));

    private final AnirufActionScheduler scheduler = new AnirufActionScheduler();
    private final AnirufTickDriver driver = new AnirufSchedulerTickDriver(scheduler);
    private final RecordingPorts ports = new RecordingPorts();
    private long worldTime;

    @Test
    public void lookLane_incumbentBeatsEqualPriorityUntilWithdraw() {
        scheduler.submit(lookOffer(1, 10, 5f));
        assertEquals(5f, commitLookYaw(), 0f);

        scheduler.submit(lookOffer(2, 10, 99f));
        scheduler.submit(lookOffer(1, 10, 6f));
        assertEquals(6f, commitLookYaw(), 0f);

        scheduler.withdraw(1);
        scheduler.submit(lookOffer(2, 10, 88f));
        scheduler.submit(lookOffer(1, 10, 7f));
        assertEquals(7f, commitLookYaw(), 0f);
    }

    @Test
    public void withdrawMovementOwner_attackLaneKeepsCompetingWithoutDig() {
        scheduler.submit(movement(1, 1.0));
        scheduler.submit(dig(1, 5));
        scheduler.submit(movement(2, 0.25));

        scheduler.withdraw(1);

        AnirufTickSinkCollector sink = tickSink();
        assertEquals(0.25, AnirufControlResolver.resolve(worldTime, sink.controlOffers()).forward(), 0.0);
        assertTrue(sink.digs().isEmpty());
    }

    @Test
    public void singleTick_twoOwners_motionWalkingAndAttackDigOnSink() {
        scheduler.submit(movement(10, 0.9));
        scheduler.submit(dig(20, 5));

        AnirufTickSinkCollector sink = tickSink();
        assertEquals(0.9, AnirufControlResolver.resolve(worldTime, sink.controlOffers()).forward(), 0.0);
        assertEquals(1, sink.digs().size());
        assertEquals(20L, sink.digs().get(0).getRequestId());
    }

    private float commitLookYaw() {
        AnirufTickSinkCollector sink = tickSink();
        ports.calls.clear();
        sink.pulses().commitPulses(ports.access());
        assertEquals(List.of("look"), ports.calls);
        return ports.lastLook.getYaw();
    }

    private AnirufTickSinkCollector tickSink() {
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        driver.tick(SELF, ++worldTime, sink);
        return sink;
    }

    private static ActionOffer movement(long owner, double forward) {
        MotionLocomotionIntent intent = new MotionLocomotionIntent();
        intent.setForward(forward);
        return new ActionOffer(
                owner,
                ActionLane.MOVEMENT,
                10,
                s -> MotionActuation.applyLocomotion(
                        s, "owner-" + owner, 10, intent, IdentityMotionLocomotionShaper.INSTANCE));
    }

    private static ActionOffer dig(long owner, int priority) {
        return new ActionOffer(owner, ActionLane.ATTACK, priority, sink -> {
            AnirufDigActivityParam param = new AnirufDigActivityParam();
            param.setRequestId(owner);
            param.setBlock(BLOCK);
            sink.activity().dig(param);
        });
    }

    private static ActionOffer lookOffer(long owner, int priority, float yaw) {
        MotionLookIntent intent = new MotionLookIntent();
        intent.setYaw(yaw);
        return new ActionOffer(owner, ActionLane.LOOK, priority, sink -> MotionActuation.applyLook(sink, intent));
    }

    private static final class RecordingPorts implements AnirufMotionAccess, AnirufAttackAccess {
        final List<String> calls = new ArrayList<>();
        AnirufLookParam lastLook = new AnirufLookParam();

        AnirufAccessPorts access() {
            return new AnirufAccessPorts(SELF, this, this, stubInteract());
        }

        @Override
        public AnirufLocomotionResult applyLocomotion(AnirufRef self, AnirufLocomotionParam param) {
            throw new AssertionError("Unexpected locomotion pulse");
        }

        @Override
        public AnirufJumpResult jump(AnirufRef self, AnirufJumpParam param) {
            throw new AssertionError("Unexpected jump");
        }

        @Override
        public AnirufLookResult look(AnirufRef self, AnirufLookParam param) {
            calls.add("look");
            lastLook = param;
            return new AnirufLookResult();
        }

        @Override
        public AnirufBodyTurnResult turnBody(AnirufRef self, AnirufBodyTurnParam param) {
            throw new AssertionError("Unexpected body turn");
        }

        @Override
        public AnirufAttackEntityResult attackEntity(AnirufRef self, AnirufAttackEntityParam param) {
            throw new AssertionError("Unexpected attack");
        }

        @Override
        public AnirufBreakBlockResult breakBlock(AnirufRef self, AnirufBreakBlockParam param) {
            throw new AssertionError("Unexpected break");
        }
    }

    private static AnirufInteractAccess stubInteract() {
        return (self, param) -> new AnirufUseResult();
    }
}