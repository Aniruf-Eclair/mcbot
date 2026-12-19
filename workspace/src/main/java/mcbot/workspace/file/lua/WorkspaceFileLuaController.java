package mcbot.workspace.file.lua;

import java.util.List;
import mcbot.common.tool.ToolGuard;
import mcbot.common.tool.ToolThread;
import mcbot.lua.api.annotation.LuaTool;
import mcbot.workspace.file.WorkspaceFiles;
import mcbot.workspace.file.domain.RenameParam;
import mcbot.workspace.file.domain.WriteParam;

@LuaTool.Group(thread = ToolThread.WORKER, guard = ToolGuard.NONE)
public final class WorkspaceFileLuaController {
    private final WorkspaceFiles files;

    public WorkspaceFileLuaController(WorkspaceFiles files) {
        this.files = files;
    }

    @LuaTool(description = "List visible children of an absolute virtual directory.")
    public List<String> fileList(String path) {
        return files.list(path);
    }

    @LuaTool(description = "Read UTF-8 text at an absolute virtual path.")
    public String fileRead(String path) {
        return files.read(path);
    }

    @LuaTool(description = "Save UTF-8 text at a writable virtual path without executing it.")
    public boolean fileWrite(String path, String content) {
        files.write(new WriteParam(path, content));
        return true;
    }

    @LuaTool(description = "Create a virtual directory and missing parents.")
    public boolean fileMkdir(String path) {
        files.mkdir(path);
        return true;
    }

    @LuaTool(description = "Rename a file within a writable virtual mount.")
    public boolean fileRename(String source, String destination) {
        files.rename(new RenameParam(source, destination));
        return true;
    }

    @LuaTool(description = "Delete one virtual file.")
    public boolean fileDelete(String path) {
        files.delete(path);
        return true;
    }
}
