package mcbot.forge.aniruf;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Map;
import java.util.UUID;
import mcbot.forge.aniruf.activity.ForgeAnirufActivityEngine;
import mcbot.forge.world.terrain.TerrainFixture;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.activity.domain.AnirufMeleePressActivityParam;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.platform.api.aniruf.driver.AnirufTickSinkCollector;
import mcbot.platform.api.aniruf.slice.AnirufSlicePlayers;
import mcbot.platform.api.aniruf.slice.AnirufSliceTimeline;
import mcbot.platform.api.entity.EntityRef;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

public class ForgeAnirufIdleGazeTest extends TerrainFixture {
    private static final AnirufRef SELF = new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));

    @Test public void silentDriversBlockGazeUntilFinishedEvenOnAnEmptyFrame() {
        assertTrue(ForgeAnirufSession.driverAllowsIdle(AnirufTickDrivers.noOp()));
        assertFalse(ForgeAnirufSession.driverAllowsIdle((self, time, sink) -> {}));
        var slice = AnirufSlicePlayers.play(new AnirufSliceTimeline().at(50, (self, tick, sink) -> {}).freeze());
        for (int i = 0; i <= 50; i++) {
            assertFalse(ForgeAnirufSession.driverAllowsIdle(slice));
            slice.tick(SELF, i, AnirufTickSinkCollector.create());
        }
        assertTrue(ForgeAnirufSession.driverAllowsIdle(slice));
    }

    @Test public void waitingActivityOutlivesItsInputFrame() {
        var engine = new ForgeAnirufActivityEngine(() -> null, null, null, null);
        var start = AnirufTickSinkCollector.create();
        var press = new AnirufMeleePressActivityParam();
        press.setRequestId(17);
        start.activity().meleePress(press);
        engine.ingest(SELF, 1, start);
        engine.ingest(SELF, 2, AnirufTickSinkCollector.create());
        assertTrue(engine.hasActivities());
        var release = AnirufTickSinkCollector.create();
        release.activity().release(17);
        engine.ingest(SELF, 3, release);
        assertFalse(engine.hasActivities());
        assertFalse(release.isEmpty());
    }

    @Test public void playerSightRequiresAnUnobstructedRayThroughLoadedCells() {
        var from = new Vec3(10.5, 64.5, 1.5);
        var ray = new ClipContext(from, from.add(4, 0, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null);
        assertTrue(ForgeAnirufSessionTickCommit.clearSight(chunk(Map.of()), ray));
        var wall = chunk(Map.of(new BlockPos(12, 64, 1), Blocks.STONE.defaultBlockState()));
        assertFalse(ForgeAnirufSessionTickCommit.clearSight(wall, ray));
        var missing = new ClipContext(from, from.add(7, 0, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null);
        assertFalse(ForgeAnirufSessionTickCommit.clearSight(chunk(Map.of()), missing));
    }
}
