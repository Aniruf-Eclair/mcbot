package mcbot.ui;

import mcbot.platform.ui.UiClientPort;
import mcbot.ui.dialog.UiDialog;
import mcbot.ui.popover.UiPopover;

/** Registers {@code mod/ui} BlockUI components on the client. */
public final class UiKit {
    private UiKit() {}

    public static void registerComponents(final UiClientPort port) {
        port.registerComponent(UiDialog.class);
        port.registerComponent(UiPopover.class);
    }
}