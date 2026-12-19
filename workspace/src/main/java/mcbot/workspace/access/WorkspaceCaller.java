package mcbot.workspace.access;

import lombok.EqualsAndHashCode;
import mcbot.workspace.exception.WorkspaceException;

/** Trusted assembly selects a caller once. Pass the bound files, never this selector, to tools. */
@EqualsAndHashCode
public final class WorkspaceCaller {
    public static final WorkspaceCaller MODEL = new WorkspaceCaller("model");
    public static final WorkspaceCaller LUA = new WorkspaceCaller("lua");

    private final String principal;

    private WorkspaceCaller(String principal) {
        this.principal = principal;
    }

    public static WorkspaceCaller module(String name) {
        if (name == null || !name.matches("[a-z][a-z0-9_.-]*")) throw WorkspaceException.invalid();
        return new WorkspaceCaller("module:" + name);
    }
}
