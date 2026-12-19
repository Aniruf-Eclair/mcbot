package mcbot.neoforge.ui;

import com.ldtteam.blockui.PaneParams;
import com.ldtteam.blockui.views.View;
import mcbot.platform.ui.UiHost;

/** BlockUI subtree root for an embedded {@link UiHost} component. */
final class UiComponentView extends View {
    private final UiHost host;

    UiComponentView(final PaneParams params, final UiHost host) {
        super(params);
        this.host = host;
    }

    UiHost host() {
        return host;
    }
}