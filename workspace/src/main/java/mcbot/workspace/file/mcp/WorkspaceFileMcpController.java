package mcbot.workspace.file.mcp;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import mcbot.common.tool.ToolGuard;
import mcbot.common.tool.ToolThread;
import mcbot.mcp.annotation.McpTool;
import mcbot.workspace.file.WorkspaceFiles;
import mcbot.workspace.file.domain.FileStat;
import mcbot.workspace.file.domain.RenameParam;
import mcbot.workspace.file.domain.WriteParam;

@McpTool.Group(thread = ToolThread.WORKER, guard = ToolGuard.NONE, inProcessOnly = true)
public final class WorkspaceFileMcpController {
    private static final String PATH = "Absolute virtual workspace path";
    private final WorkspaceFiles files;

    public WorkspaceFileMcpController(WorkspaceFiles files) {
        this.files = files;
    }

    public List<String> fileList(String path) {
        return files.list(path);
    }

    @McpTool(description = "List visible children, starting at /. Overlays prefer WORLD and write there by default. "
            + "Use /world or /instance prefixes for direct access to an overlay layer.")
    public List<?> fileList(@Schema(description = PATH) String path,
                            @Schema(description = "Return path and source (WORLD, INSTANCE or MEMORY) instead of names. "
                                    + "Virtual parents have no source.", defaultValue = "false") boolean detailed) {
        return detailed ? files.listDetailed(path) : fileList(path);
    }

    @McpTool(description = "Get a workspace entry's directory flag, size in bytes and source layer if present.")
    public FileStat fileStat(@Schema(description = PATH) String path) {
        return files.stat(path);
    }

    @McpTool(description = "Read a UTF-8 workspace file.")
    public String fileRead(@Schema(description = PATH) String path) {
        return files.read(path);
    }

    @McpTool(description = "Save UTF-8 text, replacing any existing file. Saving a script does not execute it.")
    public boolean fileWrite(@Schema(description = PATH) String path,
                             @Schema(description = "Complete UTF-8 file contents", maxLength = WorkspaceFiles.MAX_FILE_BYTES)
                             String content) {
        files.write(new WriteParam(path, content));
        return true;
    }

    @McpTool(description = "Create a virtual directory and missing parents.")
    public boolean fileMkdir(@Schema(description = PATH) String path) {
        files.mkdir(path);
        return true;
    }

    @McpTool(description = "Rename a file within its virtual mount without replacing an existing destination.")
    public boolean fileRename(@Schema(description = PATH) String source,
                              @Schema(description = PATH) String destination) {
        files.rename(new RenameParam(source, destination));
        return true;
    }

    @McpTool(description = "Delete a single virtual file.")
    public boolean fileDelete(@Schema(description = PATH) String path) {
        files.delete(path);
        return true;
    }
}
