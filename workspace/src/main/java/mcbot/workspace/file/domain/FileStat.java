package mcbot.workspace.file.domain;

import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.workspace.enums.WorkspaceScope;

@Data
public final class FileStat implements BasicResult {
    private final boolean directory;
    private final Long size;
    /** Winning layer, or null for a synthetic parent. */
    private final WorkspaceScope source;
}
