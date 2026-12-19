package mcbot.ui.popover;

import mcbot.platform.ui.Bind;
import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.annotation.Ui;

/** Embeddable non-modal floating panel (Vue: popover / anchored panel). */
@Ui(pause = false, lightbox = false)
public class UiPopover extends UiHost {
    public String popoverTitle = "Note";
    public String popoverBody = "";

    @Bind
    private void closePopover() {
        close();
    }
}