package mcbot.forge.aniruf.interact;

import static org.junit.Assert.*;

import java.util.Map;
import mcbot.forge.aniruf.inventory.ForgeAnirufItemStacks;
import mcbot.forge.world.terrain.TerrainFixture;
import mcbot.platform.api.aniruf.interact.constant.PlacementBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

public class ForgeAnirufPlacementTest extends TerrainFixture {
    @Test public void clipsTheVisibleSideAndRejectsWrongSupportFaceOrCell() {
        var base = new BlockPos(4, 60, 4);
        var terrain = chunk(Map.of(base, Blocks.STONE.defaultBlockState()));
        var eye = new Vec3(5.1, 62.27, 4.5);
        var face = new Vec3(5, 60.5, 4.5);
        var end = eye.add(face.subtract(eye).normalize().scale(4.5));
        var hit = terrain.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, null));
        assertTrue(ForgeAnirufPlacement.matches(hit, base, base.east()));
        assertFalse(ForgeAnirufPlacement.matches(hit, base, base.above()));
        assertFalse(ForgeAnirufPlacement.matches(hit, base, base.east(2)));
        assertFalse(ForgeAnirufPlacement.matches(hit, base.south(), base.south().east()));
        var above = new Vec3(4.5, 63.8, 4.5);
        var down = terrain.clip(new ClipContext(above, above.subtract(0, 4.5, 0),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, null));
        assertTrue(ForgeAnirufPlacement.matches(down, base, base.above()));
    }

    @Test public void matchesOnlyUntaggedCommonBlocksAndInertSupports() {
        for (var id : PlacementBlocks.COMMON) {
            var key = ResourceLocation.tryParse(id);
            var stack = new ItemStack(BuiltInRegistries.ITEM.get(key), 2);
            assertTrue(id, ForgeAnirufPlacement.permitted(stack, id));
            assertTrue(id, ForgeAnirufPlacement.inert(BuiltInRegistries.BLOCK.get(key).defaultBlockState()));
            assertFalse(ForgeAnirufItemStacks.toView(stack).isTagged());
            stack.getOrCreateTag().putString("custom", "reserved");
            assertTrue(ForgeAnirufItemStacks.toView(stack).isTagged());
            assertFalse(ForgeAnirufPlacement.permitted(stack, id));
        }
        assertFalse(ForgeAnirufPlacement.permitted(new ItemStack(Items.STONE), "minecraft:dirt"));
        assertFalse(ForgeAnirufPlacement.permitted(new ItemStack(Items.SAND), "minecraft:sand"));
        assertFalse(ForgeAnirufPlacement.permitted(new ItemStack(Items.BUCKET), "minecraft:bucket"));
        assertFalse(ForgeAnirufPlacement.inert(Blocks.CHEST.defaultBlockState()));
        assertFalse(ForgeAnirufPlacement.inert(Blocks.CRAFTING_TABLE.defaultBlockState()));
    }
}
