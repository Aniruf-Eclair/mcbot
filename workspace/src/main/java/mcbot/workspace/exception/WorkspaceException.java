package mcbot.workspace.exception;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;
import mcbot.common.exception.McbotException;

/** Stable public failures. Host paths may appear in the diagnostic cause only. */
public final class WorkspaceException extends McbotException {
    public WorkspaceException(String code, String message) {
        super("workspace." + code, message);
    }

    private WorkspaceException(String code, String message, Throwable cause) {
        super("workspace." + code, message, cause);
    }

    public static WorkspaceException invalid() {
        return new WorkspaceException("invalid", "Invalid workspace path or mount");
    }

    public static WorkspaceException denied() {
        return new WorkspaceException("denied", "Workspace access denied");
    }

    public static WorkspaceException limit() {
        return new WorkspaceException("limit", "Workspace limit exceeded");
    }

    public static WorkspaceException io(IOException error) {
        if (error instanceof NoSuchFileException) {
            return new WorkspaceException("missing", "Workspace entry not found", error);
        }
        if (error instanceof FileAlreadyExistsException) {
            return new WorkspaceException("exists", "Workspace destination already exists", error);
        }
        return new WorkspaceException("io", "Workspace operation failed", error);
    }
}
