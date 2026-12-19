package mcbot.forge.block;

import static mcbot.platform.api.world.terrain.enums.TerrainStatus.*;
import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import mcbot.common.domain.Coords;
import mcbot.forge.world.terrain.ForgeLoadedTerrain;
import mcbot.forge.world.terrain.TerrainFixture;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.Test;

public class ForgeBlockReadTest extends TerrainFixture {
    private static final BlockRef REF = new BlockRef("test:level", new Coords(1, 24, 3));
    private static final BlockPos POS = new BlockPos(1, 24, 3);

    @Test
    public void waterloggedSlabRetainsPropertiesFluidAndBothLightLayers() {
        var slab = Blocks.COBBLESTONE_SLAB.defaultBlockState()
                .setValue(SlabBlock.TYPE, SlabType.TOP).setValue(SlabBlock.WATERLOGGED, true);
        // The lightweight test bootstrap skips Forge's final block-state cache pass.
        slab.initCache();
        var terrain = chunk(Map.of(POS, slab));
        var light = ForgeBlockRead.sample(REF, terrain, null);
        assertEquals(LOADED, light.status());
        assertFalse(light.air());
        assertEquals("minecraft:cobblestone_slab", light.typeKey());
        assertNull(light.details());

        var block = ForgeBlockRead.sample(REF, terrain, (layer, pos) -> {
            assertEquals(POS, pos);
            return layer == LightLayer.SKY ? 14 : 3;
        });
        var details = block.details();
        assertEquals(light.typeKey(), block.typeKey());
        assertEquals(Map.of("type", "top", "waterlogged", "true"), details.getProperties());
        assertEquals("minecraft:water", details.getFluid().getTypeKey());
        assertTrue(details.getFluid().isSource());
        assertEquals(Integer.valueOf(8), details.getFluid().getAmount());
        assertEquals(Float.valueOf(2.0f), details.getHardness());
        assertEquals(Integer.valueOf(14), details.getSkyLight());
        assertEquals(Integer.valueOf(3), details.getBlockLight());
    }

    @Test
    public void flowingWaterPreservesOriginalLevelAndNativeFluidAmount() {
        var water = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 3);
        water.initCache();
        var block = ForgeBlockRead.sample(REF, chunk(Map.of(POS, water)), (layer, pos) -> 0);
        var details = block.details();
        assertEquals("minecraft:water", block.typeKey());
        assertEquals("3", details.getProperties().get("level"));
        assertEquals("minecraft:flowing_water", details.getFluid().getTypeKey());
        assertEquals(Integer.valueOf(5), details.getFluid().getAmount());
        assertFalse(details.getFluid().isSource());
    }

    @Test
    public void dryUnbreakableBlockAndAirHaveExplicitLoadedStates() {
        var bedrock = ForgeBlockRead.sample(REF, chunk(Map.of(POS, Blocks.BEDROCK.defaultBlockState())),
                (layer, pos) -> 0);
        assertEquals(LOADED, bedrock.status());
        assertNull(bedrock.details().getFluid());
        assertEquals(Float.valueOf(-1.0f), bedrock.details().getHardness());
        assertTrue(bedrock.details().getProperties().isEmpty());

        var air = ForgeBlockRead.sample(REF, chunk(Map.of()), null);
        assertEquals(new BlockSnapshot(REF, true, "minecraft:air"), air);
        assertEquals(LOADED, air.status());
        assertTrue(air.air());
    }

    @Test
    public void unavailableNeverLooksLikeAirOrQueriesLighting() {
        var terrain = chunk(Map.of());
        unavailable(null, REF, UNKNOWN_DIMENSION);
        unavailable(terrain, new BlockRef(REF.dimensionKey(), new Coords(-1, 0, 0)), UNLOADED);
        unavailable(terrain, new BlockRef(REF.dimensionKey(), new Coords(1, 320, 3)), OUT_OF_BOUNDS);
        unavailable(terrain, new BlockRef(REF.dimensionKey(), new Coords(32, 0, 0)), OUT_OF_BOUNDS);
    }

    private static void unavailable(ForgeLoadedTerrain terrain, BlockRef ref, TerrainStatus status) {
        var row = ForgeBlockRead.sample(ref, terrain, (layer, pos) -> {
            throw new AssertionError("Unexpected light lookup");
        });
        assertEquals(status, row.status());
        assertEquals(ref, row.ref());
        assertNull(row.air());
        assertNull(row.typeKey());
        assertNull(row.details());
        assertEquals(row, ForgeBlockRead.sample(ref, terrain, null));
    }

    @Test
    public void blockTagsUseSortedNamespacedIds() {
        assertEquals(List.of("minecraft:mineable/pickaxe", "minecraft:slabs"),
                ForgeBlockRead.tags(Stream.of(BlockTags.SLABS, BlockTags.MINEABLE_WITH_PICKAXE)));
    }
}
