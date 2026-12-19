package mcbot.platform.ui;

/** Base class for declarative BlockUI screens ({@link mcbot.platform.ui.annotation.Ui}, {@link Bind}). */
public abstract class UiHost {

    public void close() {
        UiPlatforms.require().close(this);
    }

    /** Pushes current public field values into {@code {name}} text bindings. */
    public void refreshTemplates() {
        UiPlatforms.require().refreshTemplates(this);
    }

    /** Copies bound field values into matching XML {@code <input>} panes. */
    public void syncInputsFromFields() {
        UiPlatforms.require().syncInputsFromFields(this);
    }

    /** Supply an already configured child for an XML slot during construction. */
    public UiHost slot(String id) {
        throw new UiException("Unknown UI slot: " + id);
    }

    protected final void pane(String id, boolean visible, boolean enabled) {
        UiPlatforms.require().setPaneState(this, id, visible, enabled);
    }

    /** Only user edits trigger this hook. Programmatic input refreshes keep the draft intact. */
    protected void onInputChanged(String id) {}

    public final void fireInputChanged(String id) {
        onInputChanged(id);
    }

    protected void onOpen() {}

    protected void onClose() {}

    /** Called by loader UI runtime (not feature code). */
    public final void fireOnOpen() {
        onOpen();
    }

    /** Called by loader UI runtime (not feature code). */
    public final void fireOnClose() {
        onClose();
    }
}