package mcbot.aniruf.motion.scheduler;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
import mcbot.platform.api.aniruf.activity.domain.AnirufMeleePressActivityParam;
import mcbot.platform.api.aniruf.attack.AnirufAttackAccess;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityResult;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockResult;
import mcbot.platform.api.aniruf.control.AnirufControlResolver;
import mcbot.platform.api.aniruf.control.AnirufControlState;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import mcbot.platform.api.aniruf.frame.AnirufAccessPorts;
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

public class AnirufActionSchedulerTest {
    private static final String DIMENSION = "minecraft:overworld";
    private static final AnirufRef SELF = new AnirufRef(new EntityRef(UUID.randomUUID(), DIMENSION));
    private static final EntityRef TARGET = new EntityRef(UUID.randomUUID(), DIMENSION);
    private static final BlockRef BLOCK = new BlockRef(DIMENSION, new Coords(0, 0, 0));

    private final AnirufActionScheduler scheduler = new AnirufActionScheduler();
    private final AnirufTickDriver driver = new AnirufSchedulerTickDriver(scheduler);
    private long worldTime;

    @Test
    public void coupledJumpRequiresEveryLaneAndReleasesPartialWins() {
        var granted = new ArrayList<Long>();
        var jump = new ActionOffer(2, ActionLane.MOVEMENT, 20, sink -> granted.add(2L));
        scheduler.submitTogether(jump, ActionLane.JUMP);
        scheduler.submit(new ActionOffer(1, ActionLane.JUMP, 30, sink -> granted.add(1L)));
        scheduler.submitTogether(new ActionOffer(3, ActionLane.MOVEMENT, 10, sink -> granted.add(3L)), ActionLane.LOOK);
        tickSink();
        assertEquals(List.of(3L, 1L), granted);
        scheduler.submitTogether(jump, ActionLane.JUMP);
        tickSink();
        assertEquals(List.of(3L, 1L, 2L), granted);
    }

    @Test
    public void movementAndDigFromDifferentOwnersShareTheTickSink() {
        scheduler.submit(dig(2, 10));
        scheduler.submit(movement(1));

        AnirufTickSinkCollector sink = tickSink();
        assertFalse(sink.controlOffers().isEmpty());
        assertEquals(1, sink.digs().size());
    }

    @Test
    public void higherPriorityDigBeatsMeleePress() {
        scheduler.submit(dig(2, 20));
        scheduler.submit(meleePress(1, 10));

        AnirufTickSinkCollector sink = tickSink();
        assertEquals(1, sink.digs().size());
        assertTrue(sink.meleePresses().isEmpty());
    }

    @Test
    public void higherPriorityMeleePreemptsIncumbentOnNextTick() {
        scheduler.submit(dig(1, 10));
        assertEquals(1, tickSink().digs().size());

        scheduler.submit(meleePress(2, 20));
        scheduler.submit(dig(1, 10));
        assertEquals(1, tickSink().meleePresses().size());

        assertTrue(tickSink().digs().isEmpty());
    }

    @Test
    public void withdrawRemovesEveryOfferFromTheOwner() {
        scheduler.submit(movement(1));
        scheduler.submit(dig(1, 20));
        scheduler.submit(meleePress(2, 10));

        scheduler.withdraw(1);

        AnirufTickSinkCollector sink = tickSink();
        assertTrue(sink.controlOffers().isEmpty());
        assertEquals(1, sink.meleePresses().size());
    }

    @Test
    public void equalPriorityFavorsIncumbentUntilAnEmptyTick() {
        scheduler.submit(dig(1, 10));
        assertEquals(1, tickSink().digs().size());

        scheduler.submit(meleePress(0, 10));
        scheduler.submit(dig(1, 10));
        assertEquals(1, tickSink().digs().size());

        tickSink();

        scheduler.submit(dig(1, 10));
        scheduler.submit(meleePress(0, 10));
        assertEquals(1, tickSink().meleePresses().size());
    }

    @Test
    public void withdrawClearsTheOwnersTiePreference() {
        scheduler.submit(dig(1, 10));
        assertEquals(1, tickSink().digs().size());

        scheduler.withdraw(1);
        scheduler.submit(meleePress(0, 10));
        scheduler.submit(dig(1, 10));

        assertEquals(1, tickSink().meleePresses().size());
    }

    @Test
    public void latestOfferWinsIfOwnerLaneAndPriorityMatch() {
        scheduler.submit(dig(1, 10));
        scheduler.submit(meleePress(1, 10));

        assertEquals(1, tickSink().meleePresses().size());
    }

    @Test
    public void driverFillsPulseFrameForLaterCommit() {
        MotionLookIntent look = new MotionLookIntent();
        look.setYaw(35f);
        scheduler.submit(new ActionOffer(1, ActionLane.LOOK, 10, frame -> MotionActuation.applyLook(frame, look)));
        RecordingPorts ports = new RecordingPorts();
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();

        driver.tick(SELF, ++worldTime, sink);

        assertTrue(ports.calls.isEmpty());
        sink.pulses().commitPulses(ports.access());
        assertEquals(List.of("look"), ports.calls);
        assertEquals(35f, ports.look.getYaw(), 0f);
    }

    @Test
    public void movementOfferResolvesToControlState() {
        scheduler.submit(movement(1));
        AnirufTickSinkCollector sink = tickSink();
        AnirufControlState control = AnirufControlResolver.resolve(worldTime, sink.controlOffers());
        assertFalse(control.neutral());
        assertEquals(1.0, control.forward(), 0.0);
    }

    private AnirufTickSinkCollector tickSink() {
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        driver.tick(SELF, ++worldTime, sink);
        return sink;
    }

    private static ActionOffer movement(long owner) {
        MotionLocomotionIntent intent = new MotionLocomotionIntent();
        intent.setForward(1.0);
        return new ActionOffer(
                owner,
                ActionLane.MOVEMENT,
                10,
                sink -> MotionActuation.applyLocomotion(
                        sink, "owner-" + owner, 10, intent, IdentityMotionLocomotionShaper.INSTANCE));
    }

    private static ActionOffer dig(long owner, int priority) {
        return new ActionOffer(owner, ActionLane.ATTACK, priority, sink -> {
            AnirufDigActivityParam param = new AnirufDigActivityParam();
            param.setRequestId(owner);
            param.setBlock(BLOCK);
            sink.activity().dig(param);
        });
    }

    private static ActionOffer meleePress(long owner, int priority) {
        return new ActionOffer(owner, ActionLane.ATTACK, priority, sink -> {
            AnirufMeleePressActivityParam param = new AnirufMeleePressActivityParam();
            param.setRequestId(owner);
            param.setTarget(TARGET);
            param.setMinAttackStrength(0.9);
            sink.activity().meleePress(param);
        });
    }

    private static final class RecordingPorts implements AnirufMotionAccess, AnirufAttackAccess {
        private final List<String> calls = new ArrayList<>();
        private AnirufLookParam look;

        AnirufAccessPorts access() {
            return new AnirufAccessPorts(SELF, this, this, null);
        }

        void applyControl(AnirufControlState control) {
            calls.add("control");
            AnirufLocomotionParam param = new AnirufLocomotionParam();
            param.setForward(control.forward());
            param.setStrafe(control.strafe());
            param.setSprint(control.sprint());
            param.setSneak(control.sneak());
            applyLocomotion(SELF, param);
        }

        @Override
        public AnirufLocomotionResult applyLocomotion(AnirufRef self, AnirufLocomotionParam param) {
            calls.add("locomotion");
            return new AnirufLocomotionResult();
        }

        @Override
        public AnirufLookResult look(AnirufRef self, AnirufLookParam param) {
            calls.add("look");
            look = param;
            return new AnirufLookResult();
        }

        @Override
        public AnirufJumpResult jump(AnirufRef self, AnirufJumpParam param) {
            throw new AssertionError("Unexpected jump");
        }

        @Override
        public AnirufBodyTurnResult turnBody(AnirufRef self, AnirufBodyTurnParam param) {
            throw new AssertionError("Unexpected body turn");
        }

        @Override
        public AnirufBreakBlockResult breakBlock(AnirufRef self, AnirufBreakBlockParam param) {
            calls.add("breakBlock");
            return new AnirufBreakBlockResult();
        }

        @Override
        public AnirufAttackEntityResult attackEntity(AnirufRef self, AnirufAttackEntityParam param) {
            calls.add("attackEntity");
            return new AnirufAttackEntityResult();
        }
    }
}