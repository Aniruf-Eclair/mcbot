package mcbot.forge.ui;

import java.util.UUID;
import mcbot.forge.aniruf.inventory.menu.ForgeAnirufMenu;
import mcbot.forge.aniruf.inventory.menu.ForgeAnirufMenuScreen;
import mcbot.forge.aniruf.inventory.menu.ForgeSettingsNetwork;
import mcbot.forge.aniruf.inventory.menu.domain.ForgeSettingsMessages.*;
import mcbot.control.editor.SettingsNavigation;
import mcbot.control.editor.constant.ControlProtocol;
import mcbot.forge.exception.ForgeException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** One client-thread navigation, from the exact native menu to the editor and back. */
@Mod.EventBusSubscriber(modid = "mcbot", value = Dist.CLIENT)
final class ForgeSettingsClient {
    private static ForgeSettingsClient active;

    private final Minecraft game = Minecraft.getInstance();
    private final LocalPlayer player = game.player;
    private final ClientLevel level = game.level;
    private final Connection connection = player.connection.getConnection();
    private final UUID request = UUID.randomUUID();
    private final ForgeAnirufMenu menu;
    private final Entity companion;
    private final SettingsNavigation navigation = new SettingsNavigation(this::sendExit, System.nanoTime());
    private byte[] view;
    private ForgeControlPanel editor;
    private int attempt;

    private ForgeSettingsClient(ForgeAnirufMenu menu) {
        this.menu = menu;
        companion = level.getEntity(menu.companionId());
    }

    static void install() {
        ForgeSettingsNetwork.installClient(ForgeSettingsClient::receive);
        ForgeAnirufMenuScreen.installSettings(menu -> {
            if (active != null) return;
            var edit = new ForgeSettingsClient(menu);
            if (!edit.sameScene() || !edit.atMenu()) return;
            active = edit;
            ForgeSettingsNetwork.send(edit.connection, new Open(edit.request, menu.containerId, menu.companionId()));
        });
    }

    private boolean sameScene() {
        return game.player == player && game.level == level && game.getConnection() == player.connection
                && connection.isConnected() && player.isAlive() && companion != null && companion.isAlive()
                && level.getEntity(menu.companionId()) == companion;
    }

    private boolean showsMenu() {
        return game.screen instanceof ForgeAnirufMenuScreen screen && screen.getMenu() == menu;
    }

    private boolean atMenu() {
        return player.containerMenu == menu && showsMenu();
    }

    private UiWindow editorWindow() {
        var state = editor == null ? null : ForgeUiHostState.stateOrNull(editor.host());
        return state == null ? null : state.window;
    }

    private boolean showsEditor() {
        var window = editorWindow();
        return window != null && game.screen == window.getScreen();
    }

    private boolean atEditor() {
        return player.containerMenu == player.inventoryMenu && showsEditor();
    }

    private static void receive(Connection connection, Reply message) {
        var edit = active;
        if (edit == null || edit.connection != connection || !edit.request.equals(message.getRequest())
                || !edit.sameScene() || edit.navigation.expired(System.nanoTime())) return;
        if (message instanceof Expired) {
            if (edit.atEditor() || edit.atMenu()) edit.fail("无法继续使用控制面板，请重新打开伙伴菜单。");
        } else if (edit.navigation.leaving()) {
            return;
        } else if (message instanceof View opened && edit.editor == null && edit.view == null) {
            edit.view = opened.getView();
        } else if (message instanceof Saved saved && edit.atEditor() && edit.navigation.saving()
                && edit.attempt == saved.getAttempt()) {
            edit.navigation.editing(System.nanoTime());
            try {
                edit.editor.saved(saved.getResult(), saved.getFresh());
            } catch (RuntimeException invalidView) {
                edit.fail("控制面板回执无效，请重新打开伙伴菜单。");
            }
        }
    }

    @SubscribeEvent
    static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END && active != null) active.advance();
    }

    @SubscribeEvent
    static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (active != null) active.discard();
    }

    private void advance() {
        if (!sameScene() || (editor == null ? !atMenu() : !atEditor())) {
            finish();
        } else if (navigation.expired(System.nanoTime())) {
            if (view == null && atMenu()) player.closeContainer();
            fail("控制面板已超时，请重新打开伙伴菜单。");
        } else if (view != null) {
            detachMenu();
            try {
                // Outside the packet task UiRuntime.show opens synchronously on the client thread.
                editor = new ForgeControlPanel(view, this::save, navigation::removed);
                if (!atEditor()) {
                    fail("无法打开控制面板，请重新打开伙伴菜单。");
                    return;
                }
                view = null;
                navigation.editing(System.nanoTime());
                editorWindow().deferCloseUntilReplaced(this::requestReturn);
            } catch (RuntimeException invalidView) {
                fail("无法打开控制面板，请重新打开伙伴菜单。");
            }
        }
    }

    private void detachMenu() {
        // View confirms the server already closed this container. Mirror Player.closeContainer
        // without LocalPlayer's setScreen(null). The direct replacement runs removed() as usual.
        if (game.player == player && player.containerMenu == menu) player.containerMenu = player.inventoryMenu;
    }

    private boolean requestReturn() {
        return active == this && sameScene() && atEditor() && navigation.requestReturn(System.nanoTime());
    }

    private void save(byte[] changes) {
        if (active != this || navigation.leaving() || navigation.saving() || !sameScene() || !atEditor()
                || !ControlProtocol.validPayload(changes)) {
            throw ForgeException.invalidState("无法提交控制面板配置。");
        }
        ForgeSettingsNetwork.send(connection, new Save(request, attempt + 1, changes));
        attempt++;
        navigation.saving(System.nanoTime());
    }

    private void fail(String message) {
        finish();
        player.displayClientMessage(Component.literal(message), true);
    }

    private void sendExit(boolean reopen) {
        if (game.getConnection() == player.connection && connection.isConnected()) {
            ForgeSettingsNetwork.send(connection, new Exit(request, reopen));
        }
    }

    private void finish() {
        navigation.finish();
        // A failed/cancelled opening can leave the detached screen visible. Never close a
        // replacement screen or touch a replacement container, even on a late response.
        if (view != null) detachMenu();
        if (game.player != null && (showsEditor() || (view != null && showsMenu()))) game.setScreen(null);
        discard();
    }

    private void discard() {
        active = null;
        if (editor != null) {
            try {
                editor.close();
            } finally {
                ForgeUiHostState.remove(editor.host());
            }
        }
    }
}
