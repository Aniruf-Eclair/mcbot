package mcbot.forge.world.terrain;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.world.terrain.TerrainRevision;
import net.minecraft.world.level.ChunkPos;

/** A token never holds a world, chunk or entity. A write visits only its one-column halo. */
public final class ForgeTerrainRevision implements TerrainRevision {
    private boolean current = true;

    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    @Override public boolean current() { return current; }

    static final class Index {
        private static final int LIMIT = 8192;
        private final Long2ObjectLinkedOpenHashMap<ForgeTerrainRevision> columns = new Long2ObjectLinkedOpenHashMap<>();
        @InfoParam(ParamTag.DIMENSION)
        private String dimension;

        @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
        TerrainRevision watch(@InfoParam(ParamTag.REFERENCE) BlockRef block) {
            if (!block.dimensionKey().equals(dimension)) {
                columns.values().forEach(token -> token.current = false);
                columns.clear();
                dimension = block.dimensionKey();
            }
            long key = ChunkPos.asLong(block.block().x(), block.block().z());
            var token = columns.getAndMoveToLast(key);
            if (token == null) {
                if (columns.size() == LIMIT) columns.removeFirst().current = false;
                token = new ForgeTerrainRevision();
                columns.put(key, token);
            }
            return token;
        }

        @InfoMethod({MethodTag.TERRAIN, MethodTag.EVENT})
        void changed(@InfoParam(ParamTag.DIMENSION) String level,
                @InfoParam(ParamTag.POSITION) int x, @InfoParam(ParamTag.POSITION) int z,
                @InfoParam(ParamTag.DISTANCE) int width) {
            if (!level.equals(dimension)) return;
            for (int dx = -1; dx <= width; dx++) {
                for (int dz = -1; dz <= width; dz++) {
                    var token = columns.remove(ChunkPos.asLong(x + dx, z + dz));
                    if (token != null) token.current = false;
                }
            }
        }
    }
}
