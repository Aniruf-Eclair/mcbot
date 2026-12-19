package mcbot.ui.input;

import java.util.function.Consumer;
import mcbot.platform.ui.Bind;
import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.annotation.Ui;

/** A reusable integer editor. Incomplete text stays editable while its owner validates the draft. */
@Ui(pause = false)
public final class UiNumberRow extends UiHost {
    @Bind private String value = "";
    private String defaultValue;
    private Consumer<String> onEdit;
    private Runnable onHelp;
    public String label = "";
    public String detail = "";
    public String unit = "";

    public void bind(String label, String detail, String unit, String value, int defaultValue,
                     Consumer<String> onEdit, Runnable onHelp) {
        this.label = label;
        this.detail = detail;
        this.unit = unit;
        this.value = value;
        this.defaultValue = Integer.toString(defaultValue);
        this.onEdit = onEdit;
        this.onHelp = onHelp;
        pane("value", true, onEdit != null);
        pane("restore", true, onEdit != null);
        syncInputsFromFields();
    }

    @Override
    protected void onInputChanged(String id) {
        if (onEdit != null) onEdit.accept(value);
    }

    @Bind private void restore() {
        if (onEdit == null) return;
        value = defaultValue;
        syncInputsFromFields();
        onEdit.accept(value);
    }

    @Bind private void help() {
        if (onHelp != null) onHelp.run();
    }

    @Override
    protected void onClose() {
        onEdit = null;
        onHelp = null;
    }
}
