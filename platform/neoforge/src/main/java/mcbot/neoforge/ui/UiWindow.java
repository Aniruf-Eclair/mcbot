package mcbot.neoforge.ui;

import com.ldtteam.blockui.Loader;
import com.ldtteam.blockui.binding.BindingContext;
import com.ldtteam.blockui.views.BOWindow;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import mcbot.platform.ui.UiHost;

final class UiWindow extends BOWindow {
    private final UiHost host;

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
            final NeoForgeUiHostState.State state = NeoForgeUiHostState.stateOrNull(host);
            if (state != null) {
                for (final UiHost child : state.embeddedHosts) {
                    child.fireOnClose();
                }
            }
            host.fireOnClose();
        } finally {
            NeoForgeUiHostState.clearWindow(host);
        }
    }

    @Override
    public void close() {
        final Minecraft game = Minecraft.getInstance();
        if (game.screen == getScreen()) {
            game.setScreen(null);
        } else {
            super.close();
        }
    }

    void openOnClientThread() {
        Minecraft.getInstance().setScreen(getScreen());
    }
}