package mcbot.workspace.file;

import mcbot.workspace.file.domain.ReadRangeParam;
import mcbot.workspace.file.domain.RenameParam;
import mcbot.workspace.file.domain.WriteParam;

/** Operations reserved to the owner of an unshared disk mount. Sizes are bounded per call. */
public interface PrivateWorkspaceFiles extends WorkspaceFiles {
    byte[] readRange(ReadRangeParam param);
    void append(WriteParam param);
    /** Atomically retire one private mount to a new direct child of another in the same scope. */
    void archive(RenameParam param);
}
