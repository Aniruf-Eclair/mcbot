package mcbot.platform.api.aniruf.driver;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import mcbot.common.domain.Coords;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.activity.domain.AnirufDigActivityParam;
import mcbot.platform.api.aniruf.attack.AnirufAttackAccess;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityResult;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockResult;
import mcbot.platform.api.aniruf.control.AnirufControlOffers;
import mcbot.platform.api.aniruf.control.AnirufControlResolver;
import mcbot.platform.api.aniruf.control.AnirufControlState;
import mcbot.platform.api.aniruf.frame.AnirufAccessPorts;
import mcbot.platform.api.aniruf.frame.AnirufActionKeys;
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
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import org.junit.Test;

/** Simulates one driver tick: sink fill → pulse commit → control resolve. */
public class AnirufTickSinkOperationFlowTest {

    private static final AnirufRef SELF =
            new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));
    private static final BlockRef BLOCK = new BlockRef("minecraft:overworld", new Coords(0, 64, 0));

    @Test
    public void oneTick_controlOfferLookDig_pulsesCommitInOrder_controlResolvesSprint() {
        AnirufTickSinkCollector sink = AnirufTickSinkCollector.create();
        RecordingPorts ports = new RecordingPorts();

        AnirufLocomotionParam locomotion = new AnirufLocomotionParam();
        locomotion.setForward(0.75);
        locomotion.setSprint(true);
        sink.control().offer(AnirufControlOffers.of("walk", 5, locomotion));

        AnirufLookParam look = new AnirufLookParam();
        look.setYaw(12f);
        look.setPitch(-3f);
        sink.pulses().put(AnirufActionKeys.LOOK, look);

        sink.pulses().put(AnirufActionKeys.BODY_TURN, new AnirufBodyTurnParam());
        sink.pulses().put(AnirufActionKeys.JUMP, new AnirufJumpParam());
        sink.pulses().put(AnirufActionKeys.LOCOMOTION, new AnirufLocomotionParam());
        sink.pulses().put(
                AnirufActionKeys.BREAK_BLOCK,
                new AnirufBreakBlockParam(BLOCK));

        AnirufDigActivityParam dig = new AnirufDigActivityParam();
        dig.setRequestId(1L);
        dig.setBlock(BLOCK);
        sink.activity().dig(dig);

        sink.pulses().commitPulses(ports.access());

        assertEquals(List.of("look", "turnBody", "jump"), ports.motionCalls);
        assertEquals(List.of(), ports.attackCalls);

        AnirufControlState control = AnirufControlResolver.resolve(100L, sink.controlOffers());
        assertFalse(control.neutral());
        assertEquals(0.75, control.forward(), 0.0);
        assertEquals(true, control.sprint());
        assertEquals(1, sink.digs().size());
    }

    private static final class RecordingPorts implements AnirufMotionAccess, AnirufAttackAccess {
        final List<String> motionCalls = new ArrayList<>();
        final List<String> attackCalls = new ArrayList<>();

        AnirufAccessPorts access() {
            return new AnirufAccessPorts(SELF, this, this, stubInteract());
        }

        @Override
        public AnirufLocomotionResult applyLocomotion(AnirufRef self, AnirufLocomotionParam param) {
            motionCalls.add("applyLocomotion");
            return new AnirufLocomotionResult();
        }

        @Override
        public AnirufJumpResult jump(AnirufRef self, AnirufJumpParam param) {
            motionCalls.add("jump");
            return new AnirufJumpResult();
        }

        @Override
        public AnirufLookResult look(AnirufRef self, AnirufLookParam param) {
            motionCalls.add("look");
            return new AnirufLookResult();
        }

        @Override
        public AnirufBodyTurnResult turnBody(AnirufRef self, AnirufBodyTurnParam param) {
            motionCalls.add("turnBody");
            return new AnirufBodyTurnResult();
        }

        @Override
        public AnirufAttackEntityResult attackEntity(AnirufRef self, AnirufAttackEntityParam param) {
            attackCalls.add("attackEntity");
            return new AnirufAttackEntityResult();
        }

        @Override
        public AnirufBreakBlockResult breakBlock(AnirufRef self, AnirufBreakBlockParam param) {
            attackCalls.add("breakBlock");
            return new AnirufBreakBlockResult();
        }
    }

    private static AnirufInteractAccess stubInteract() {
        return (self, param) -> new AnirufUseResult();
    }
}