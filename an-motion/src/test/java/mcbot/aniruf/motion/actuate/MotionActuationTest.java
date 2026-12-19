package mcbot.aniruf.motion.actuate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.UUID;
import mcbot.aniruf.motion.actuate.domain.MotionLocomotionIntent;
import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.aniruf.motion.actuate.domain.MotionWorldMoveParam;
import mcbot.aniruf.motion.enums.GroundGait;
import mcbot.aniruf.motion.locomotion.IdentityMotionLocomotionShaper;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.attack.AnirufAttackAccess;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityResult;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockResult;
import mcbot.platform.api.aniruf.frame.AnirufAccessPorts;
import mcbot.platform.api.aniruf.control.AnirufControlResolver;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import mcbot.platform.api.aniruf.frame.AnirufActionFrame;
import mcbot.platform.api.aniruf.interact.AnirufInteractAccess;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseParam;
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
import mcbot.platform.api.entity.EntityRef;
import org.junit.Test;

public class MotionActuationTest {

    private static final AnirufRef SELF =
            new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));

    @Test
    public void identityShaper_shape_copiesIntentFields() {
        MotionLocomotionIntent intent = new MotionLocomotionIntent();
        intent.setForward(0.8);
        intent.setStrafe(-0.2);
        intent.setSprint(true);
        intent.setSneak(false);

        AnirufLocomotionParam param = IdentityMotionLocomotionShaper.INSTANCE.shape(intent);

        assertEquals(0.8, param.getForward(), 0.0);
        assertEquals(-0.2, param.getStrafe(), 0.0);
        assertEquals(Boolean.TRUE, param.getSprint());
        assertEquals(Boolean.FALSE, param.getSneak());
    }

    @Test
    public void applyLocomotion_identityShaper_commitsLocomotionOnFrame() {
        RecordingMotion motion = new RecordingMotion();
        AnirufActionFrame frame = AnirufActionFrame.empty();

        MotionLocomotionIntent intent = new MotionLocomotionIntent();
        intent.setForward(1.0);
        intent.setStrafe(0.5);

        MotionActuation.applyLocomotion(frame, intent, IdentityMotionLocomotionShaper.INSTANCE);
        frame.commit(new AnirufAccessPorts(SELF, motion, stubAttack(), stubInteract()));

        assertSame("applyLocomotion", motion.calls.get(0));
        assertEquals(1.0, motion.lastLocomotion.getForward(), 0.0);
        assertEquals(0.5, motion.lastLocomotion.getStrafe(), 0.0);
    }

    @Test
    public void applyWorldMove_tickSink_offersSprintWorldMove() {
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        MotionWorldMoveParam move = new MotionWorldMoveParam();
        move.setHeadingDeg(12.0);
        move.setMagnitude(0.75);
        move.setGait(GroundGait.SPRINT);
        MotionActuation.applyWorldMove(sink, "route", 3, move);
        var control = AnirufControlResolver.resolve(0L, sink.controlOffers());
        assertTrue(control.keepsView());
        assertTrue(control.sprint());
        assertFalse(control.sneak());
        assertEquals("route", control.winningSourceId());
    }

    @Test
    public void applyLocomotion_tickSink_offersControl() {
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        MotionLocomotionIntent intent = new MotionLocomotionIntent();
        intent.setForward(1.0);
        intent.setStrafe(0.25);
        MotionActuation.applyLocomotion(sink, "test", 1, intent, IdentityMotionLocomotionShaper.INSTANCE);
        var control = AnirufControlResolver.resolve(0L, sink.controlOffers());
        assertEquals(1.0, control.forward(), 0.0);
        assertEquals(0.25, control.strafe(), 0.0);
    }

    @Test
    public void sameTick_lookPulseAndLocomotionOffer_shareSink() {
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();

        MotionLocomotionIntent locomotion = new MotionLocomotionIntent();
        locomotion.setForward(1.0);
        locomotion.setStrafe(0.5);
        MotionActuation.applyLocomotion(
                sink, "combo", 1, locomotion, IdentityMotionLocomotionShaper.INSTANCE);

        MotionLookIntent look = new MotionLookIntent();
        look.setYaw(45f);
        look.setPitch(10f);
        MotionActuation.applyLook(sink, look);

        var control = AnirufControlResolver.resolve(0L, sink.controlOffers());
        assertEquals(1.0, control.forward(), 0.0);
        assertEquals(0.5, control.strafe(), 0.0);

        RecordingMotion motion = new RecordingMotion();
        sink.pulses().commitPulses(new AnirufAccessPorts(SELF, motion, stubAttack(), stubInteract()));
        assertEquals(java.util.List.of("look"), motion.calls);
        assertEquals(45f, motion.lastLook.getYaw(), 0f);
    }

    @Test
    public void applyLook_tickSink_commitsLookOnFrame() {
        RecordingMotion motion = new RecordingMotion();
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();

        MotionLookIntent intent = new MotionLookIntent();
        intent.setYaw(90f);
        intent.setPitch(-10f);

        MotionActuation.applyLook(sink, intent);
        sink.pulses().commitPulses(new AnirufAccessPorts(SELF, motion, stubAttack(), stubInteract()));

        assertSame("look", motion.calls.get(0));
        assertEquals(90f, motion.lastLook.getYaw(), 0f);
        assertEquals(-10f, motion.lastLook.getPitch(), 0f);
    }

    @Test
    public void applyBodyTurn_tickSink_commitsBodyTurnOnFrame() {
        RecordingMotion motion = new RecordingMotion();
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();

        AnirufBodyTurnParam param = new AnirufBodyTurnParam();
        param.setBodyYaw(33f);
        MotionActuation.applyBodyTurn(sink, param);
        sink.pulses().commitPulses(new AnirufAccessPorts(SELF, motion, stubAttack(), stubInteract()));

        assertEquals("turnBody", motion.calls.get(0));
        assertEquals(33f, motion.lastBodyTurn.getBodyYaw(), 0f);
    }

    private static AnirufAttackAccess stubAttack() {
        return new AnirufAttackAccess() {
            @Override
            public AnirufAttackEntityResult attackEntity(AnirufRef self, AnirufAttackEntityParam param) {
                return new AnirufAttackEntityResult();
            }

            @Override
            public AnirufBreakBlockResult breakBlock(AnirufRef self, AnirufBreakBlockParam param) {
                return new AnirufBreakBlockResult();
            }
        };
    }

    private static AnirufInteractAccess stubInteract() {
        return (self, param) -> new AnirufUseResult();
    }

    private static final class RecordingMotion implements AnirufMotionAccess {
        final java.util.List<String> calls = new java.util.ArrayList<>();
        AnirufLocomotionParam lastLocomotion;
        AnirufLookParam lastLook;
        AnirufBodyTurnParam lastBodyTurn;

        @Override
        public AnirufLocomotionResult applyLocomotion(AnirufRef self, AnirufLocomotionParam param) {
            calls.add("applyLocomotion");
            lastLocomotion = param;
            return new AnirufLocomotionResult();
        }

        @Override
        public AnirufJumpResult jump(AnirufRef self, AnirufJumpParam param) {
            calls.add("jump");
            return new AnirufJumpResult();
        }

        @Override
        public AnirufLookResult look(AnirufRef self, AnirufLookParam param) {
            calls.add("look");
            lastLook = param;
            return new AnirufLookResult();
        }

        @Override
        public AnirufBodyTurnResult turnBody(AnirufRef self, AnirufBodyTurnParam param) {
            calls.add("turnBody");
            lastBodyTurn = param;
            return new AnirufBodyTurnResult();
        }
    }
}