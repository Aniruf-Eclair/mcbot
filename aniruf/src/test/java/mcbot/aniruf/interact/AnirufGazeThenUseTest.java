package mcbot.aniruf.interact;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.aniruf.interact.domain.AnirufGazeUseResult;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.interact.AnirufInteractAccess;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseParam;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseResult;
import mcbot.platform.api.aniruf.motion.AnirufMotionAccess;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookParam;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookResult;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityIdentity;
import mcbot.platform.api.entity.EntityKinematics;
import mcbot.platform.api.entity.EntityPlacement;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.EntityView;
import mcbot.platform.api.entity.vision.VisionRead;
import mcbot.platform.api.entity.vision.domain.VisionPick;
import mcbot.platform.api.entity.vision.domain.VisionPickKind;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import java.util.List;
import org.junit.Assert;
import org.junit.Test;

public class AnirufGazeThenUseTest {

    private static final String DIM = "minecraft:overworld";

    @Test
    public void gazeThenUseBlock_withoutAim_doesNotCallUse() {
        AnirufRef self = ref();
        BlockRef target = new BlockRef(DIM, new Coords(1, 2, 3));
        AtomicInteger useCalls = new AtomicInteger();
        AnirufGazeUseResult out = AnirufGazeThenUse.gazeThenUseBlock(
                self,
                target,
                missVision(),
                stubEntities(self.entity()),
                noopMotion(),
                useCounter(useCalls),
                4.5d,
                true);
        Assert.assertFalse(out.isAimed());
        Assert.assertFalse(out.isUsed());
        Assert.assertEquals(0, useCalls.get());
    }

    @Test
    public void gazeThenUseBlock_whenAimed_callsLookThenUse() {
        AnirufRef self = ref();
        BlockRef target = new BlockRef(DIM, new Coords(1, 2, 3));
        AtomicInteger useCalls = new AtomicInteger();
        AtomicInteger lookCalls = new AtomicInteger();
        AnirufGazeUseResult out = AnirufGazeThenUse.gazeThenUseBlock(
                self,
                target,
                blockPickVision(target),
                stubEntities(self.entity()),
                lookCounter(lookCalls),
                useCounter(useCalls),
                4.5d,
                true);
        Assert.assertTrue(out.isAimed());
        Assert.assertTrue(out.isUsed());
        Assert.assertEquals(1, lookCalls.get());
        Assert.assertEquals(1, useCalls.get());
        Assert.assertTrue(out.getUseResult().isPresent());
    }

  @Test
    public void canAimAtBlock_requiresMatchingBlockPick() {
        BlockRef target = new BlockRef(DIM, new Coords(0, 0, 0));
        VisionPick other = new VisionPick(
                VisionPickKind.BLOCK,
                Optional.of(new BlockRef(DIM, new Coords(9, 9, 9))),
                Optional.empty(),
                Optional.empty());
        Assert.assertFalse(AnirufGazeThenUse.canAimAtBlock(other, target));
        VisionPick hit = new VisionPick(VisionPickKind.BLOCK, Optional.of(target), Optional.empty(), Optional.empty());
        Assert.assertTrue(AnirufGazeThenUse.canAimAtBlock(hit, target));
    }

    private static AnirufRef ref() {
        return new AnirufRef(new EntityRef(java.util.UUID.randomUUID(), DIM));
    }

    private static VisionRead missVision() {
        return param -> new VisionQueryResult(
                VecCoords.of(0, 1.6, 0), 0f, 0f, Optional.empty(), List.of());
    }

    private static VisionRead blockPickVision(BlockRef block) {
        return param -> {
            VisionPick pick = new VisionPick(
                    VisionPickKind.BLOCK, Optional.of(block), Optional.empty(), Optional.of(VecCoords.of(1.5, 2.5, 3.5)));
            return new VisionQueryResult(
                    VecCoords.of(0, 1.6, 0), 0f, 0f, Optional.of(pick), List.of());
        };
    }

    private static EntityRead stubEntities(EntityRef observer) {
        EntityView view = new EntityView(0f, 0f, VecCoords.of(0, 1.6, 0), Optional.empty(), Optional.empty());
        EntityPlacement placement = new EntityPlacement(VecCoords.of(0, 1, 0), new Coords(0, 1, 0), 0L, 0);
        EntityIdentity identity = new EntityIdentity(observer.uuid(), "player", "minecraft:player");
        EntityKinematics kinematics = new EntityKinematics(VecCoords.of(0, 0, 0), true, false, false);
        EntitySnapshot snapshot = new EntitySnapshot(
                observer,
                true,
                placement,
                identity,
                kinematics,
                Optional.of(view),
                Optional.empty());
        return ref -> snapshot;
    }

    private static AnirufMotionAccess noopMotion() {
        return lookCounter(new AtomicInteger());
    }

    private static AnirufMotionAccess lookCounter(AtomicInteger lookCalls) {
        return new AnirufMotionAccess() {
            @Override
            public mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionResult applyLocomotion(
                    AnirufRef self, mcbot.platform.api.aniruf.motion.domain.AnirufLocomotionParam param) {
                throw new UnsupportedOperationException();
            }

            @Override
            public mcbot.platform.api.aniruf.motion.domain.AnirufJumpResult jump(
                    AnirufRef self, mcbot.platform.api.aniruf.motion.domain.AnirufJumpParam param) {
                throw new UnsupportedOperationException();
            }

            @Override
            public AnirufLookResult look(AnirufRef self, AnirufLookParam param) {
                lookCalls.incrementAndGet();
                return new AnirufLookResult();
            }

            @Override
            public mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnResult turnBody(
                    AnirufRef self, mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnParam param) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private static AnirufInteractAccess useCounter(AtomicInteger useCalls) {
        return (self, param) -> {
            useCalls.incrementAndGet();
            Assert.assertTrue(param.getBlock().isPresent());
            AnirufUseResult r = new AnirufUseResult();
            r.setSuccess(true);
            return r;
        };
    }
}