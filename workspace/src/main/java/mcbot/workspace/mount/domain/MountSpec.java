package mcbot.workspace.mount.domain;

import java.util.Map;
import lombok.Data;
import mcbot.common.basic.BasicParam;
import mcbot.workspace.access.WorkspaceCaller;
import mcbot.workspace.enums.WorkspaceAccess;
import mcbot.workspace.enums.WorkspaceScope;

/**
 * Physical directories are relative to a workspace root. Use one OVERLAY declaration for the
 * same directory under both roots. Its owner and grants also govern /world and /instance views.
 */
@Data
public final class MountSpec implements BasicParam {
    private final String path;
    private final WorkspaceScope scope;
    private final String directory;
    private final String owner;
    private final Map<WorkspaceCaller, WorkspaceAccess> grants;
}
