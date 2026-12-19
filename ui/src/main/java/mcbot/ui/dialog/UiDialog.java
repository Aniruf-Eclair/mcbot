package mcbot.ui.dialog;

import mcbot.platform.ui.Bind;
import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.annotation.Ui;

/**
 * Embeddable modal-style panel (Vue: dialog / modal). Parent positions via {@code pos}/{@code size};
 * root screen may use {@code pause}/{@code lightbox} on its own {@code <window>}.
 */
@Ui(pause = false, lightbox = false)
public class UiDialog extends UiHost {
    public String dialogTitle = "Confirm";
    public String message = "";
    public String confirmLabel = "OK";
    public String cancelLabel = "Cancel";

    @Bind
    private void confirm() {
        close();
    }

    @Bind
    private void cancel() {
        close();
    }

    @Bind
    private void closeDialog() {
        close();
    }
}