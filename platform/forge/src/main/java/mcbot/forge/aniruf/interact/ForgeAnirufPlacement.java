package mcbot.forge.aniruf.interact;

import static mcbot.forge.aniruf.interact.ForgeAnirufInteractAccess.toBlockPos;
import static mcbot.platform.api.world.terrain.enums.TerrainStatus.LOADED;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.world.terrain.ForgeLoadedTerrain;
import mcbot.platform.api.aniruf.interact.constant.PlacementBlocks;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseParam;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Recheck the complete placement at commit, after the frame's look pulse. No generic use fallback. */
final class ForgeAnirufPlacement {
    private static final double MAX_REACH = 4.5;

    private ForgeAnirufPlacement() {}

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    static boolean place(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player,
            @InfoParam(ParamTag.GOAL) AnirufUseParam use) {
        var guard = use.getPlacement();
        var support = use.getBlock().orElse(null);
        var target = guard.getTarget();
        var level = player.serverLevel();
        if (!use.isMainHand() || use.getEntity().isPresent() || support == null || target == null
                || !support.dimensionKey().equals(ForgeEntityRefs.dimensionKey(level))
                || !target.dimensionKey().equals(support.dimensionKey()) || guard.getHotbarIndex() == null
                || !Inventory.isHotbarSlot(guard.getHotbarIndex()) || !player.isAlive() || player.isSpectator()
                || !player.mayBuild() || player.getAbilities().instabuild || player.isUsingItem()) return false;

        var inventory = player.getInventory();
        int slot = guard.getHotbarIndex();
        ItemStack stack = inventory.getItem(slot);
        if (!permitted(stack, guard.getItemId()) || guard.getStackCount() == null
                || stack.getCount() != guard.getStackCount() || player.getCooldowns().isOnCooldown(stack.getItem())) return false;
        BlockPos base = toBlockPos(support);
        BlockPos dest = toBlockPos(target);
        var terrain = ForgeLoadedTerrain.of(level);
        if (terrain.status(base) != LOADED || terrain.status(dest) != LOADED
                || !terrain.getBlockState(dest).isAir() || player.getBoundingBox().intersects(new AABB(dest))
                || !player.canReach(base, 0) || !level.mayInteract(player, base) || !level.mayInteract(player, dest)) return false;

        var state = terrain.getBlockState(base);
        if (!inert(state) || !BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(guard.getSupportId())
                || !state.isCollisionShapeFullBlock(terrain, base) || state.canBeReplaced()) return false;
        var eye = player.getEyePosition();
        var end = eye.add(player.getLookAngle().scale(MAX_REACH));
        var hit = terrain.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (terrain.incomplete() || !matches(hit, base, dest) || eye.distanceTo(hit.getLocation()) > MAX_REACH
                || !player.mayUseItemAt(dest, hit.getDirection(), stack)) return false;

        // Select only during the verified native use. Never leave a replacement slot selected.
        int previous = inventory.selected;
        int count = stack.getCount();
        Block block = ((BlockItem) stack.getItem()).getBlock();
        try {
            inventory.selected = slot;
            if (player.getMainHandItem() != stack) return false;
            var result = player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, hit);
            return result.consumesAction() && stack.getCount() == count - 1 && level.getBlockState(dest).is(block);
        } finally {
            inventory.selected = previous;
        }
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    static boolean matches(@InfoParam(ParamTag.RESULT) BlockHitResult hit,
            @InfoParam(ParamTag.POSITION) BlockPos support,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) BlockPos target) {
        return hit.getType() == HitResult.Type.BLOCK && !hit.isInside() && hit.getBlockPos().equals(support)
                && hit.getDirection() != Direction.DOWN && support.relative(hit.getDirection()).equals(target);
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    static boolean permitted(@InfoParam(ParamTag.SUBJECT) ItemStack stack, @InfoParam(ParamTag.TYPE) String itemId) {
        return itemId != null && PlacementBlocks.COMMON.contains(itemId) && !stack.isEmpty() && !stack.hasTag()
                && stack.getItem().getClass() == BlockItem.class
                && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(itemId)
                && BuiltInRegistries.BLOCK.getKey(((BlockItem) stack.getItem()).getBlock()).toString().equals(itemId);
    }

    /** Interactive subclasses (e.g. containers, buttons, crafting tables) must never be activated. */
    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    static boolean inert(@InfoParam(ParamTag.STATUS) BlockState state) {
        return state.getBlock().getClass() == Block.class || state.is(Blocks.GRASS_BLOCK)
                || state.is(Blocks.DEEPSLATE) || state.is(Blocks.NETHERRACK);
    }
}
