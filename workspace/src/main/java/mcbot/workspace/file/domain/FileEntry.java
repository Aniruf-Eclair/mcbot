package mcbot.workspace.file.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.workspace.enums.WorkspaceScope;

/** A visible child. Synthetic parents of mounts have no physical source. */
@Data
public final class FileEntry implements BasicResult {
    private final String path;
    private final WorkspaceScope source;
}
