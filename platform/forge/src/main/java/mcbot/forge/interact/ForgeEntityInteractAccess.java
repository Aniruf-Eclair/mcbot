package mcbot.forge.interact;

import java.util.Optional;
import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.interact.EntityInteractAccess;
import mcbot.platform.api.interact.domain.EntityUseParam;
import mcbot.platform.api.interact.domain.EntityUseResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ForgeEntityInteractAccess implements EntityInteractAccess {
    private final Supplier<MinecraftServer> server;

    public ForgeEntityInteractAccess(Supplier<MinecraftServer> server) {
        this.server = server;
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public EntityUseResult use(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef actor,
            @InfoParam(ParamTag.GOAL) EntityUseParam param) {
        ServerPlayer player = ForgeEntityRefs.resolvePlayer(server.get(), actor)
                .orElseThrow(() -> ForgeException.invalidState(
                        "EntityInteractAccess.use requires a server player actor: " + actor.uuid()));
        Optional<BlockRef> block = param.getBlock();
        Optional<EntityRef> entity = param.getEntity();
        if (block.isPresent() && entity.isPresent()) {
            throw ForgeException.invalidArgument("Specify block or entity target, not both");
        }
        if (player.isSpectator()) {
            return cancelledUse();
        }
        InteractionHand hand = param.isMainHand() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        InteractionResult interaction;
        if (entity.isPresent()) {
            interaction = useOnEntity(player, entity.get(), hand);
        } else if (block.isPresent()) {
            interaction = useOnBlock(player, block.get(), hand, param.getBlockFace());
        } else {
            ItemStack stack = player.getItemInHand(hand);
            interaction = player.gameMode.useItem(player, player.level(), stack, hand);
        }
        return toUseResult(interaction);
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.INTENTION})
    private InteractionResult useOnEntity(
            @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player,
            @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE}) EntityRef targetRef, InteractionHand hand) {
        Entity entity = ForgeEntityRefs.resolve(server.get(), targetRef)
                .orElseThrow(() -> ForgeException.invalidState("Interact entity not found: " + targetRef.uuid()));
        if (!ForgeEntityRefs.dimensionKey(entity.level()).equals(ForgeEntityRefs.dimensionKey(player.level()))) {
            throw ForgeException.invalidState("Interact entity wrong dimension");
        }
        return player.interactOn(entity, hand);
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.INTENTION})
    private InteractionResult useOnBlock(
            @InfoParam(ParamTag.PARTICIPANT)
            ServerPlayer player,
                    @InfoParam(ParamTag.REFERENCE) BlockRef blockRef, InteractionHand hand,
                    @InfoParam(ParamTag.DIRECTION) java.util.Optional<InteractBlockFace> face) {
        if (!blockRef.dimensionKey().equals(ForgeEntityRefs.dimensionKey(player.level()))) {
            throw ForgeException.invalidState("Block dimension does not match actor");
        }
        ServerLevel level = ForgeEntityRefs.level(server.get(), blockRef.dimensionKey());
        if (level == null) {
            throw ForgeException.invalidState("Unknown dimension: " + blockRef.dimensionKey());
        }
        BlockPos pos = toBlockPos(blockRef);
        Vec3 hit = Vec3.atCenterOf(pos);
        Direction direction = face.map(ForgeEntityInteractAccess::toDirection).orElse(Direction.UP);
        BlockHitResult hitResult = new BlockHitResult(hit, direction, pos, false);
        ItemStack stack = player.getItemInHand(hand);
        return player.gameMode.useItemOn(player, level, stack, hand, hitResult);
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    private static EntityUseResult toUseResult(@InfoParam(ParamTag.RESULT) InteractionResult interaction) {
        EntityUseResult result = new EntityUseResult();
        result.setConsumed(interaction == InteractionResult.CONSUME);
        result.setSuccess(interaction.consumesAction() || interaction == InteractionResult.SUCCESS);
        return result;
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.ASSESSMENT})
    private static EntityUseResult cancelledUse() {
        EntityUseResult result = new EntityUseResult();
        result.setConsumed(false);
        result.setSuccess(false);
        return result;
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    private static BlockPos toBlockPos(@InfoParam(ParamTag.REFERENCE) BlockRef ref) {
        var c = ref.block();
        return new BlockPos(c.x(), c.y(), c.z());
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    private static Direction toDirection(@InfoParam(ParamTag.DIRECTION) InteractBlockFace face) {
        return switch (face) {
            case DOWN -> Direction.DOWN;
            case UP -> Direction.UP;
            case NORTH -> Direction.NORTH;
            case SOUTH -> Direction.SOUTH;
            case WEST -> Direction.WEST;
            case EAST -> Direction.EAST;
        };
    }
}