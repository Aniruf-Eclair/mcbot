package mcbot.neoforge.ui;

import com.ldtteam.blockui.views.BOWindow;
import com.ldtteam.blockui.views.View;
import mcbot.platform.ui.UiHost;

final class UiHosts {
    private UiHosts() {}

    static UiHost owningHost(final View contextView) {
        for (View walk = contextView; walk != null; walk = walk.getParent()) {
            if (walk instanceof final UiComponentView componentView) {
                return componentView.host();
            }
        }
        final BOWindow window = contextView.getWindow();
        if (window instanceof final UiWindow uiWindow) {
            return uiWindow.host();
        }
        return null;
    }

    static BOWindow owningWindow(final View contextView) {
        for (View walk = contextView; walk != null; walk = walk.getParent()) {
            if (walk instanceof final BOWindow window) {
                return window;
            }
        }
        return contextView.getWindow();
    }
}