package mcbot.workspace.file;

import java.util.List;
import mcbot.workspace.file.domain.FileEntry;
import mcbot.workspace.file.domain.FileStat;
import mcbot.workspace.file.domain.RenameParam;
import mcbot.workspace.file.domain.WriteParam;

/** Session-bound capability. All paths are absolute virtual names, contents are UTF-8. */
public interface WorkspaceFiles extends AutoCloseable {
    int MAX_FILE_BYTES = 4 * 1024 * 1024;
    int MAX_ENTRIES = 4096;

    /** Revoke just this handle. The world session and its other callers remain active. */
    @Override
    void close();
    void checkOpen();
    FileStat stat(String path);
    /** Sorted absolute names of direct children only. */
    default List<String> list(String path) {
        return listDetailed(path).stream().map(FileEntry::getPath).toList();
    }
    /** Same visible children with their winning layer. A merged directory uses the upper layer. */
    List<FileEntry> listDetailed(String path);
    String read(String path);
    /** Writes create parents and replace only regular files. */
    void write(WriteParam param);
    /** Append UTF-8 without rewriting the existing bytes as text. The combined file must fit MAX_FILE_BYTES. */
    void appendText(WriteParam param);
    void mkdir(String path);
    /** Move one regular file within a mount, without overwriting. */
    void rename(RenameParam param);
    void delete(String path);
}
