package mcbot.forge.server;

import static net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT;

import java.util.function.BiConsumer;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** A single optional, bounded status line. Dedicated servers never touch client classes. */
@Mod.EventBusSubscriber(modid = "mcbot", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ForgeChatStatusNetwork {
    private static final int MAX_LENGTH = 32;
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath("mcbot", "chat_status"), () -> VERSION,
            NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));
    private static BiConsumer<Connection, String> client;

    private ForgeChatStatusNetwork() {}

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        CHANNEL.messageBuilder(String.class, 0, PLAY_TO_CLIENT)
                .encoder((text, buffer) -> buffer.writeUtf(text, MAX_LENGTH))
                .decoder(buffer -> buffer.readUtf(MAX_LENGTH))
                .consumerMainThread((text, context) -> {
                    if (client != null) client.accept(context.get().getNetworkManager(), text);
                }).add();
    }

    public static void installClient(BiConsumer<Connection, String> receiver) {
        client = receiver;
    }

    static void send(Connection connection, String text) {
        if (connection.isConnected() && CHANNEL.isRemotePresent(connection)) {
            CHANNEL.sendTo(text, connection, PLAY_TO_CLIENT);
        }
    }
}
