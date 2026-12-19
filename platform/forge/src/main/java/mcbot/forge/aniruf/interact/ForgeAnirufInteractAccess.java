package mcbot.forge.aniruf.interact;

import java.util.Optional;
import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.ForgeAnirufBoundPlayers;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.interact.AnirufInteractAccess;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseParam;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseResult;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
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

public final class ForgeAnirufInteractAccess implements AnirufInteractAccess {
    private final Supplier<MinecraftServer> server;
    private final AnirufSession anirufSession;

    public ForgeAnirufInteractAccess(Supplier<MinecraftServer> server, AnirufSession anirufSession) {
        this.server = server;
        this.anirufSession = anirufSession;
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public AnirufUseResult use(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufUseParam param) {
        ServerPlayer player = ForgeAnirufBoundPlayers.requireBound(server, anirufSession, self);
        if (param.getPlacement() != null) {
            var result = new AnirufUseResult();
            result.setSuccess(ForgeAnirufPlacement.place(player, param));
            result.setConsumed(result.isSuccess());
            return result;
        }
        Optional<BlockRef> block = param.getBlock();
        Optional<EntityRef> entity = param.getEntity();
        if (block.isPresent() && entity.isPresent()) {
            throw ForgeException.invalidArgument("Specify block or entity target, not both");
        }
        if (player.isSpectator()) {
            return cancelledUse();
        }
        InteractionHand hand = param.isMainHand() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        InteractionResult interaction = InteractionResult.PASS;
        if (entity.isPresent()) {
            interaction = useOnEntity(player, entity.get(), hand);
        } else if (block.isPresent()) {
            interaction = useOnBlock(player, block.get(), hand);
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
            @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player,
            @InfoParam(ParamTag.REFERENCE) BlockRef blockRef, InteractionHand hand) {
        if (!blockRef.dimensionKey().equals(ForgeEntityRefs.dimensionKey(player.level()))) {
            throw ForgeException.invalidState("Block dimension does not match aniruf body");
        }
        ServerLevel level = ForgeEntityRefs.level(server.get(), blockRef.dimensionKey());
        if (level == null) {
            throw ForgeException.invalidState("Unknown dimension: " + blockRef.dimensionKey());
        }
        BlockPos pos = toBlockPos(blockRef);
        Vec3 hit = Vec3.atCenterOf(pos);
        BlockHitResult hitResult = new BlockHitResult(hit, Direction.UP, pos, false);
        ItemStack stack = player.getItemInHand(hand);
        return player.gameMode.useItemOn(player, level, stack, hand, hitResult);
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    private static AnirufUseResult toUseResult(@InfoParam(ParamTag.RESULT) InteractionResult interaction) {
        AnirufUseResult result = new AnirufUseResult();
        result.setConsumed(interaction == InteractionResult.CONSUME);
        result.setSuccess(interaction.consumesAction() || interaction == InteractionResult.SUCCESS);
        return result;
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.ASSESSMENT})
    private static AnirufUseResult cancelledUse() {
        AnirufUseResult result = new AnirufUseResult();
        result.setConsumed(false);
        result.setSuccess(false);
        return result;
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    static BlockPos toBlockPos(@InfoParam(ParamTag.REFERENCE) BlockRef ref) {
        var c = ref.block();
        return new BlockPos(c.x(), c.y(), c.z());
    }
}