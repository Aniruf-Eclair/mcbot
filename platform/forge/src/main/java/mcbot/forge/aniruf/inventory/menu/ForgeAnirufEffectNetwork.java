package mcbot.forge.aniruf.inventory.menu;

import static net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** Vanilla effect updates normally go only to the affected player. Scope this copy to the viewer. */
@Mod.EventBusSubscriber(modid = "mcbot", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ForgeAnirufEffectNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath("mcbot", "aniruf_effects"), () -> VERSION,
            NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));

    private ForgeAnirufEffectNetwork() {}

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        CHANNEL.messageBuilder(ForgeAnirufEffects.class, 0, PLAY_TO_CLIENT)
                .encoder(ForgeAnirufEffects::write).decoder(ForgeAnirufEffects::new)
                .consumerMainThread((update, context) -> Client.receive(update, context.get().getNetworkManager()))
                .add();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.EFFECT, MethodTag.OBSERVATION})
    static void send(@InfoParam(ParamTag.SUBJECT) ServerPlayer viewer, ForgeAnirufEffects update) {
        CHANNEL.sendTo(update, viewer.connection.connection, PLAY_TO_CLIENT);
    }

    private static final class Client {
        @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
        static void receive(ForgeAnirufEffects update, Connection connection) {
            var player = net.minecraft.client.Minecraft.getInstance().player;
            if (player != null && player.connection.getConnection() == connection
                    && player.containerMenu instanceof ForgeAnirufMenu menu) menu.receiveEffects(update);
        }
    }
}
