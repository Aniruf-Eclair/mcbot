package mcbot.forge.world.terrain;

import static org.junit.Assert.*;

import mcbot.common.domain.Coords;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.world.terrain.TerrainRevision;
import org.junit.Test;

public class ForgeTerrainRevisionTest {
    private final ForgeTerrainRevision.Index index = new ForgeTerrainRevision.Index();

    private TerrainRevision at(int x, int z) {
        return index.watch(new BlockRef("world", new Coords(x, 64, z)));
    }

    @Test public void writesAndChunkTransitionsIncludeOnlyTheAffectedHalo() {
        var center = at(-1, 15);
        var diagonal = at(0, 16);
        var far = at(2, 14);
        index.changed("other", -1, 15, 1);
        assertTrue(center.current());
        index.changed("world", -1, 15, 1);
        assertFalse(center.current());
        assertFalse(diagonal.current());
        assertTrue(far.current());
        var loaded = at(0, 16);
        index.changed("world", -16, 0, 16);
        assertFalse(loaded.current());
        assertTrue(far.current());
        var reloaded = at(-16, 0);
        assertTrue(reloaded.current());
        assertFalse(loaded.current());
        index.watch(new BlockRef("other", new Coords(-16, 64, 0)));
        assertFalse(reloaded.current());
    }

    @Test public void evictionExpiresOutstandingTokens() {
        var first = at(0, 0);
        assertSame(first, at(0, 0));
        for (int i = 1; i <= 8192; i++) at(i, 0);
        assertFalse(first.current());
        assertTrue(at(0, 0).current());
    }
}
