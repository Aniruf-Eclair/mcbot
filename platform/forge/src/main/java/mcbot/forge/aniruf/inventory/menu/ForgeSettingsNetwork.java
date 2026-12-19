package mcbot.forge.aniruf.inventory.menu;

import static mcbot.control.editor.constant.ControlProtocol.MAX_BYTES;
import static net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT;
import static net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER;

import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import mcbot.forge.aniruf.inventory.menu.domain.ForgeSettingsMessages.*;
import mcbot.control.editor.ControlEdits;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** Direction-checked play packets. Dedicated servers register the same codecs without loading client classes. */
@Mod.EventBusSubscriber(modid = "mcbot", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ForgeSettingsNetwork {
    private static final String VERSION = "2";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath("mcbot", "aniruf_settings"), () -> VERSION,
            NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));
    private static BiConsumer<Connection, Reply> client;

    private ForgeSettingsNetwork() {}

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        CHANNEL.messageBuilder(Open.class, 0, PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeUUID(m.getRequest()).writeVarInt(m.getContainer()).writeVarInt(m.getCompanion()))
                .decoder(b -> new Open(b.readUUID(), b.readVarInt(), b.readVarInt()))
                .consumerMainThread(ForgeSettingsNetwork::receive).add();
        CHANNEL.messageBuilder(Save.class, 1, PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeUUID(m.getRequest()).writeVarInt(m.getAttempt()).writeByteArray(m.getChanges()))
                .decoder(b -> new Save(b.readUUID(), b.readVarInt(), b.readByteArray(MAX_BYTES)))
                .consumerMainThread(ForgeSettingsNetwork::receive).add();
        CHANNEL.messageBuilder(Exit.class, 2, PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeUUID(m.getRequest()).writeBoolean(m.isReopen()))
                .decoder(b -> new Exit(b.readUUID(), b.readBoolean()))
                .consumerMainThread(ForgeSettingsNetwork::receive).add();
        CHANNEL.messageBuilder(View.class, 3, PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeUUID(m.getRequest()).writeByteArray(m.getView()))
                .decoder(b -> new View(b.readUUID(), b.readByteArray(MAX_BYTES)))
                .consumerMainThread(ForgeSettingsNetwork::deliver).add();
        CHANNEL.messageBuilder(Saved.class, 4, PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeUUID(m.getRequest()).writeVarInt(m.getAttempt()).writeVarInt(m.getResult())
                        .writeByteArray(m.getFresh()))
                .decoder(b -> new Saved(b.readUUID(), b.readVarInt(), b.readVarInt(), b.readByteArray(MAX_BYTES)))
                .consumerMainThread(ForgeSettingsNetwork::deliver).add();
        CHANNEL.messageBuilder(Expired.class, 5, PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeUUID(m.getRequest()))
                .decoder(b -> new Expired(b.readUUID()))
                .consumerMainThread(ForgeSettingsNetwork::deliver).add();
    }

    public static void installClient(BiConsumer<Connection, Reply> receiver) {
        client = receiver;
    }

    public static void send(Connection connection, Request message) {
        CHANNEL.sendTo(message, connection, PLAY_TO_SERVER);
    }

    private static void deliver(Reply message, Supplier<NetworkEvent.Context> context) {
        if (client != null) client.accept(context.get().getNetworkManager(), message);
    }

    private static void receive(Request message, Supplier<NetworkEvent.Context> context) {
        var player = context.get().getSender();
        var connection = context.get().getNetworkManager();
        if (player == null || player.connection.connection != connection || !connection.isConnected()) return;
        var edits = ForgeControlServer.forServer(player.getServer());
        var request = message.getRequest();
        if (edits == null) {
            CHANNEL.sendTo(new Expired(request), connection, PLAY_TO_CLIENT);
        } else if (message instanceof Open open) {
            if (player.containerMenu instanceof ForgeAnirufMenu menu && menu.containerId == open.getContainer()
                    && menu.companionId() == open.getCompanion() && menu.allowsSettings(player)) {
                edits.open(player.getUUID(), request, new Menu(player, connection, menu, request));
            } else {
                CHANNEL.sendTo(new Expired(request), connection, PLAY_TO_CLIENT);
            }
        } else if (message instanceof Save save) {
            edits.save(player.getUUID(), request, save.getAttempt(), save.getChanges());
        } else if (message instanceof Exit exit) {
            edits.exit(player.getUUID(), request, exit.isReopen());
        }
    }

    @RequiredArgsConstructor
    private static final class Menu implements ControlEdits.Menu {
        private final ServerPlayer player;
        private final Connection connection;
        private final ForgeAnirufMenu menu;
        private final UUID request;
        private boolean detached;

        @Override
        public boolean allowed() {
            return player.connection.connection == connection && connection.isConnected()
                    && player.getServer() != null && player.getServer().getPlayerList().getPlayer(player.getUUID()) == player
                    && player.containerMenu == (detached ? player.inventoryMenu : menu)
                    && menu.allowsSettings(player);
        }

        @Override
        public void show(byte[] view) {
            // The client detaches this exact menu on View. A separate vanilla close packet
            // would unconditionally close whichever screen the receiver has by then.
            player.doCloseContainer();
            detached = true;
            if (allowed()) CHANNEL.sendTo(new View(request, view), connection, PLAY_TO_CLIENT);
            else expired();
        }

        @Override
        public void saved(int attempt, int result, byte[] fresh) {
            CHANNEL.sendTo(new Saved(request, attempt, result, fresh), connection, PLAY_TO_CLIENT);
        }

        @Override
        public void expired() {
            if (connection.isConnected()) CHANNEL.sendTo(new Expired(request), connection, PLAY_TO_CLIENT);
        }

        @Override
        public void reopen() {
            if (detached && allowed()) menu.reopen(player);
        }
    }
}
