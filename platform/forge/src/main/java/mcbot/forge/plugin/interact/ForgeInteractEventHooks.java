package mcbot.forge.plugin.interact;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.entity.ForgePlatformContext;
import mcbot.forge.interact.ForgeInteractEvents;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.interact.event.MenuClosed;
import mcbot.platform.api.interact.event.MenuOpened;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "mcbot", bus = Mod.EventBusSubscriber.Bus.FORGE)
final class ForgeInteractEventHooks {
    private ForgeInteractEventHooks() {}

    @InfoMethod({MethodTag.INTERACTION, MethodTag.EVENT})
    @SubscribeEvent
    static void onContainerOpen(@InfoParam(ParamTag.EVIDENCE) PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            publishMenuLifecycle(player, event.getContainer(), true);
        }
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.EVENT})
    @SubscribeEvent
    static void onContainerClose(@InfoParam(ParamTag.EVIDENCE) PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            publishMenuLifecycle(player, event.getContainer(), false);
        }
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    private static void publishMenuLifecycle(
            @InfoParam(ParamTag.PARTICIPANT) ServerPlayer player, AbstractContainerMenu menu, boolean opened) {
        // NetworkHooks.openScreen first closes the built-in inventory, which has no registered menu type.
        if (menu == player.inventoryMenu) return;
        ForgePlatformContext ctx = ForgePlatformContext.getOrNull();
        if (ctx == null) return;
        if (!(ctx.interactEvents() instanceof ForgeInteractEvents forgeEvents)) {
            return;
        }
        EntityRef actor = ForgeEntityRefs.entityRef(player);
        String menuTypeKey = menuTypeKey(menu);
        int containerId = menu.containerId;
        if (opened) {
            forgeEvents.publish(new MenuOpened(actor, menuTypeKey, containerId));
        } else {
            forgeEvents.publish(new MenuClosed(actor, menuTypeKey, containerId));
        }
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    private static String menuTypeKey(AbstractContainerMenu menu) {
        MenuType<?> type = menu.getType();
        return BuiltInRegistries.MENU.getKey(type).toString();
    }
}