package mcbot.platform.ui;

/** A self-contained editor that can be mounted in a larger window. */
public abstract class UiForm extends UiHost {
    public abstract boolean isSaving();

    /** A brief, public description of the last applied state. */
    public abstract String summary();
}
