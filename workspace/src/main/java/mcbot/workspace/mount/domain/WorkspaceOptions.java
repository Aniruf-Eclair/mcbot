package mcbot.workspace.mount.domain;

import java.util.List;
import java.util.Map;
import lombok.Data;
import mcbot.common.basic.BasicParam;
import mcbot.workspace.access.WorkspaceCaller;
import mcbot.workspace.enums.WorkspaceAccess;
import mcbot.workspace.enums.WorkspaceDirectory;

/** Server-side setup only. Additional grants can be made for scripts, reusable modules and shared data. */
@Data
public final class WorkspaceOptions implements BasicParam {
    private final Map<WorkspaceDirectory, Map<WorkspaceCaller, WorkspaceAccess>> grants;
    private final List<MountSpec> mounts;
}
