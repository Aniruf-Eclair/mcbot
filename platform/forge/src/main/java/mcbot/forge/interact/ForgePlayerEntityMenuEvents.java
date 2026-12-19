package mcbot.forge.interact;

import mcbot.aniruf.interact.AnirufMenuInteraction;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.inventory.menu.ForgeAnirufMenu;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.entity.ForgePlatformContext;
import mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentIdentity;
import mcbot.platform.api.entity.player.PlayerRef;
import mcbot.platform.api.interact.PlayerEntityMenuListener;
import mcbot.platform.api.interact.domain.PlayerEntityUseParam;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "mcbot", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ForgePlayerEntityMenuEvents {
    private static final PlayerEntityMenuListener MENU = AnirufMenuInteraction::onUse;

    private ForgePlayerEntityMenuEvents() {}

    @InfoMethod({MethodTag.INTERACTION, MethodTag.EVENT})
    @SubscribeEvent
    public static void onEntityUse(@InfoParam(ParamTag.EVIDENCE) PlayerInteractEvent.EntityInteractSpecific event) {
        Player actor = event.getEntity();
        if (!(event.getTarget() instanceof Player target) || actor instanceof FakePlayer || !actor.isAlive()
                || AnirufEmbodimentIdentity.EMBODIMENT_UUID.equals(actor.getUUID())) return;
        if (actor instanceof ServerPlayer) {
            var context = ForgePlatformContext.getOrNull();
            if (context == null || context.anirufSession().bound().filter(ref -> ref.uuid().equals(actor.getUUID())).isPresent()) {
                return;
            }
        }

        var use = new PlayerEntityUseParam(new PlayerRef(ForgeEntityRefs.entityRef(actor)),
                ForgeEntityRefs.entityRef(target), event.getHand() == InteractionHand.MAIN_HAND,
                actor.isSpectator(), target.isAlive(), actor.level().isClientSide());
        if (MENU.onUse(use, () -> actor instanceof ServerPlayer viewer && target instanceof ServerPlayer body
                && ForgeAnirufMenu.open(viewer, body))) {
            event.setCancellationResult(InteractionResult.sidedSuccess(use.isClientSide()));
            event.setCanceled(true);
        }
    }
}
