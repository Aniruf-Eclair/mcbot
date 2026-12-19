package mcbot.control.editor;

import static mcbot.control.editor.constant.ControlProtocol.EDIT_TIMEOUT;
import static mcbot.control.editor.constant.ControlProtocol.REQUEST_TIMEOUT;

import java.util.function.Consumer;

/** A close requested by the user can wait for a native menu. A screen removed by Minecraft cannot. */
public final class SettingsNavigation {
    private final Consumer<Boolean> sendExit;
    private long deadline;
    private boolean saving;
    private boolean returning;
    private boolean removed;

    public SettingsNavigation(Consumer<Boolean> sendExit, long now) {
        this.sendExit = sendExit;
        deadline = now + REQUEST_TIMEOUT;
    }

    public void editing(long now) {
        saving = false;
        deadline = now + EDIT_TIMEOUT;
    }

    public void saving(long now) {
        saving = true;
        deadline = now + REQUEST_TIMEOUT;
    }

    public boolean saving() {
        return saving;
    }

    public boolean expired(long now) {
        return now - deadline >= 0;
    }

    public boolean leaving() {
        return returning || removed;
    }

    public boolean requestReturn(long now) {
        // ESC while saving, or a second ESC during a slow return, leaves the UI normally.
        if (saving || leaving() || expired(now)) return false;
        sendExit.accept(true);
        returning = true;
        deadline = now + REQUEST_TIMEOUT;
        return true;
    }

    public void removed() {
        removed = true;
    }

    public void finish() {
        if (!returning) sendExit.accept(false);
    }
}
