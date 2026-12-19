package mcbot.platform.api.block;

import static org.junit.Assert.*;

import mcbot.common.domain.Coords;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import org.junit.Test;

public class BlockReadTest {
    @Test
    public void basicAdapterKeepsOriginalReadAndConstructor() {
        var ref = new BlockRef("test:level", new Coords(0, 1, 2));
        BlockRead adapter = new BlockRead() {
            @Override
            public BlockSnapshot read(BlockRef cell) {
                return new BlockSnapshot(cell, false, "minecraft:stone");
            }
        };
        var sample = adapter.read(ref);
        assertEquals(ref, sample.ref());
        assertFalse(sample.air());
        assertEquals("minecraft:stone", sample.typeKey());
        assertEquals(TerrainStatus.LOADED, sample.status());
        assertNull(sample.details());
        assertEquals(sample, adapter.inspect(ref));
    }
}
