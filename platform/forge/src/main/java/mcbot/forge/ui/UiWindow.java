package mcbot.forge.ui;

import com.ldtteam.blockui.Loader;
import com.ldtteam.blockui.binding.BindingContext;
import com.ldtteam.blockui.views.BOWindow;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import mcbot.platform.ui.UiHost;

final class UiWindow extends BOWindow {
    private final UiHost host;
    private BooleanSupplier deferClose;

    UiWindow(UiHost host, ResourceLocation xml, BindingContext initialContext, boolean pause, boolean lightbox) {
        super();
        this.host = host;
        windowPausesGame = pause;
        this.lightbox = lightbox;
        xmlResourceLocation = xml;
        setBindingContext(initialContext);
        Loader.createFromXMLFile(xml, this, initialContext);
        windowPausesGame = pause;
        this.lightbox = lightbox;
    }

    UiHost host() {
        return host;
    }

    @Override
    public void onClosed() {
        try {
            final ForgeUiHostState.State state = ForgeUiHostState.stateOrNull(host);
            if (state != null) {
                for (final UiHost child : state.embeddedHosts) {
                    child.fireOnClose();
                }
            }
            host.fireOnClose();
        } finally {
            ForgeUiHostState.clearWindow(host);
        }
    }

    /** Only the window that requested a replacement may keep the mouse released while it arrives. */
    void deferCloseUntilReplaced(BooleanSupplier deferClose) {
        this.deferClose = deferClose;
    }

    @Override
    public void close() {
        final Minecraft game = Minecraft.getInstance();
        if (game.screen == getScreen()) {
            if (deferClose != null && deferClose.getAsBoolean()) {
                clearFocus();
                children.forEach(child -> child.disable());
                return;
            }
            game.setScreen(null);
        } else if (deferClose == null) {
            super.close();
        }
    }

    void openOnClientThread() {
        Minecraft.getInstance().setScreen(getScreen());
    }
}