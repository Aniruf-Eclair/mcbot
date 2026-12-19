package mcbot.platform.api.aniruf.frame;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.attack.AnirufAttackAccess;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityResult;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockResult;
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
import mcbot.common.domain.Coords;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import org.junit.Test;

public class AnirufActionFrameTest {

    private static final AnirufRef SELF =
            new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));

    @Test
    public void commit_invokesSlotsInFixedOrder() {
        RecordingMotion motion = new RecordingMotion();
        RecordingAttack attack = new RecordingAttack();
        RecordingInteract interact = new RecordingInteract();

        AnirufLookParam lookA = new AnirufLookParam();
        lookA.setYaw(1f);
        AnirufLookParam lookB = new AnirufLookParam();
        lookB.setYaw(2f);

        AnirufActionFrame frame = AnirufActionFrame.empty();
        frame.put(AnirufActionKeys.LOOK, lookA);
        frame.put(AnirufActionKeys.LOOK, lookB);
        frame.put(AnirufActionKeys.BODY_TURN, new AnirufBodyTurnParam());
        frame.put(AnirufActionKeys.LOCOMOTION, new AnirufLocomotionParam());
        frame.put(AnirufActionKeys.JUMP, new AnirufJumpParam());
        frame.put(
                AnirufActionKeys.ATTACK_ENTITY,
                new AnirufAttackEntityParam(new EntityRef(UUID.randomUUID(), "minecraft:overworld")));
        frame.put(
                AnirufActionKeys.BREAK_BLOCK,
                new AnirufBreakBlockParam(new BlockRef("minecraft:overworld", new Coords(0, 0, 0))));
        frame.put(AnirufActionKeys.USE, new AnirufUseParam());

        frame.commit(new AnirufAccessPorts(SELF, motion, attack, interact));

        assertEquals(List.of("look", "turnBody", "applyLocomotion", "jump"), motion.calls);
    }

    @Test
    public void commitPulses_skipsDeprecatedLocomotionAndAttackSlots() {
        RecordingMotion motion = new RecordingMotion();
        RecordingAttack attack = new RecordingAttack();
        RecordingInteract interact = new RecordingInteract();

        AnirufActionFrame frame = AnirufActionFrame.empty();
        frame.put(AnirufActionKeys.LOOK, new AnirufLookParam());
        frame.put(AnirufActionKeys.LOCOMOTION, new AnirufLocomotionParam());
        frame.put(
                AnirufActionKeys.BREAK_BLOCK,
                new AnirufBreakBlockParam(new BlockRef("minecraft:overworld", new Coords(0, 0, 0))));

        frame.commitPulses(new AnirufAccessPorts(SELF, motion, attack, interact));

        assertEquals(List.of("look"), motion.calls);
        assertEquals(List.of(), attack.calls);
    }

    @Test
    public void commit_twoDifferentKeysSameTick_bothRun() {
        RecordingMotion motion = new RecordingMotion();
        RecordingAttack attack = new RecordingAttack();
        RecordingInteract interact = new RecordingInteract();

        AnirufActionFrame frame = AnirufActionFrame.empty();
        frame.put(AnirufActionKeys.LOOK, new AnirufLookParam());
        frame.put(AnirufActionKeys.USE, new AnirufUseParam());

        frame.commit(new AnirufAccessPorts(SELF, motion, attack, interact));

        assertEquals(List.of("look"), motion.calls);
        assertEquals(List.of("use"), interact.calls);
    }

    private static final class RecordingMotion implements AnirufMotionAccess {
        final List<String> calls = new ArrayList<>();
        AnirufLookParam lastLook;

        @Override
        public AnirufLocomotionResult applyLocomotion(AnirufRef self, AnirufLocomotionParam param) {
            calls.add("applyLocomotion");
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
            return new AnirufBodyTurnResult();
        }
    }

    private static final class RecordingAttack implements AnirufAttackAccess {
        final List<String> calls = new ArrayList<>();

        @Override
        public AnirufAttackEntityResult attackEntity(AnirufRef self, AnirufAttackEntityParam param) {
            calls.add("attackEntity");
            return new AnirufAttackEntityResult();
        }

        @Override
        public AnirufBreakBlockResult breakBlock(AnirufRef self, AnirufBreakBlockParam param) {
            calls.add("breakBlock");
            return new AnirufBreakBlockResult();
        }
    }

    private static final class RecordingInteract implements AnirufInteractAccess {
        final List<String> calls = new ArrayList<>();

        @Override
        public AnirufUseResult use(AnirufRef self, AnirufUseParam param) {
            calls.add("use");
            return new AnirufUseResult();
        }
    }
}