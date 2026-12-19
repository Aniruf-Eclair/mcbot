package mcbot.forge.world.terrain;

import static mcbot.platform.api.world.terrain.enums.TerrainStatus.*;
import static org.junit.Assert.*;

import java.util.Map;
import mcbot.common.domain.Coords;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.world.terrain.domain.TerrainQueryParam;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import org.junit.Test;

public class ForgeWorldTerrainReadTest extends TerrainFixture {
    @Test
    public void batchPreservesAirUnknownAndOrderAcrossNegativeChunkBoundary() {
        var terrain = chunk(Map.of(new BlockPos(0, 1, 0), Blocks.STONE.defaultBlockState()));
        var query = new TerrainQueryParam("test:level", new Coords(-1, 1, 0), new Coords(0, 2, 1));
        var cells = ForgeWorldTerrainRead.sample(terrain, query).getCells();
        assertEquals(8, cells.size());
        assertEquals(UNLOADED, cells.get(0).getStatus());
        assertNull(cells.get(0).getAir());
        assertNull(cells.get(0).getTypeKey());
        assertEquals(LOADED, cells.get(1).getStatus());
        assertEquals("minecraft:stone", cells.get(1).getTypeKey());
        assertEquals(Boolean.FALSE, cells.get(1).getAir());
        assertEquals(new Coords(0, 1, 1), cells.get(3).getPosition());
        assertEquals(Boolean.TRUE, cells.get(3).getAir());
        assertEquals(query.getMax(), cells.get(7).getPosition());
        assertEquals(UNKNOWN_DIMENSION, ForgeWorldTerrainRead.sample(null, query).getCells().get(1).getStatus());
    }

    @Test
    public void heightAndBorderPrecedeChunkAvailability() {
        var terrain = chunk(Map.of());
        assertEquals(LOADED, terrain.status(new BlockPos(0, -64, 0)));
        assertEquals(OUT_OF_BOUNDS, terrain.status(new BlockPos(0, -65, 0)));
        assertEquals(OUT_OF_BOUNDS, terrain.status(new BlockPos(0, 320, 0)));
        assertEquals(UNLOADED, terrain.status(new BlockPos(31, 319, 0)));
        assertEquals(OUT_OF_BOUNDS, terrain.status(new BlockPos(32, 319, 0)));
        var last = new Coords(Integer.MAX_VALUE, 0, 0);
        var query = new TerrainQueryParam("test:level", last, last);
        assertEquals(OUT_OF_BOUNDS, ForgeWorldTerrainRead.sample(terrain, query).getCells().get(0).getStatus());
        query.setMin(new Coords(Integer.MIN_VALUE, 0, 0));
        assertThrows(ForgeException.class, () -> ForgeWorldTerrainRead.sample(terrain, query));
    }
}
