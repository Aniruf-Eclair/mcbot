package mcbot.workspace.filesystem;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.util.List;
import mcbot.workspace.file.domain.FileEntry;
import mcbot.workspace.file.domain.FileStat;

/** Paths are already authorized and normalized, relative to one mount. The empty path denotes its root. */
public interface WorkspaceBackend {
    FileStat stat(String path) throws IOException;
    List<FileEntry> list(String path) throws IOException;
    byte[] read(String path) throws IOException;
    default byte[] readIfPresent(String path) throws IOException {
        try {
            return read(path);
        } catch (NoSuchFileException missing) {
            return null;
        }
    }
    void write(String path, byte[] bytes) throws IOException;
    void mkdir(String path) throws IOException;
    void rename(String source, String destination) throws IOException;
    void delete(String path) throws IOException;
}
