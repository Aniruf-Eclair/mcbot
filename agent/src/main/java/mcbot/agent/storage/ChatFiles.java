package mcbot.agent.storage;

import static mcbot.workspace.enums.WorkspaceDirectory.CONTEXT;

import java.io.IOException;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import mcbot.agent.exception.AgentException;
import mcbot.workspace.file.PrivateWorkspaceFiles;
import mcbot.workspace.file.WorkspaceFiles;
import mcbot.workspace.file.domain.WriteParam;

/** Only fixed journal files and content-addressed archive pages are accessible here. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class ChatFiles {
    public static final int MAX_BYTES = WorkspaceFiles.MAX_FILE_BYTES;
    private static final String CHECKPOINT = CONTEXT.getPath() + "/session-context.json";
    private static final String INDEX = CONTEXT.getPath() + "/context-index.json";
    /** Optional derived index rotated together with the private context. */
    private static final String IMPRESSIONS = CONTEXT.getPath() + "/memory-impressions.json";
    private static final String ARCHIVE = CONTEXT.getPath() + "/archive/";
    private static final Pattern PAGE_ID = Pattern.compile("h_[0-9a-f]{64}");
    private final PrivateWorkspaceFiles files;

    public String checkpoint() throws IOException {
        return read(CHECKPOINT);
    }

    public void saveCheckpoint(String json) throws IOException {
        save(CHECKPOINT, json);
    }

    // These small name lists rotate with the private context directory, independently of transcript pruning.
    private static String skillPath(boolean publicChat) {
        return CONTEXT.getPath() + (publicChat ? "/public-skills.json" : "/private-skills.json");
    }

    public String activeSkills(boolean publicChat) throws IOException {
        return read(skillPath(publicChat));
    }

    public void saveActiveSkills(boolean publicChat, String json) throws IOException {
        save(skillPath(publicChat), json);
    }

    public String index() throws IOException {
        return read(INDEX);
    }

    public void saveIndex(String json) throws IOException {
        save(INDEX, json);
    }

    public String archive(String id) throws IOException {
        return read(ARCHIVE + pageName(id));
    }

    public void saveArchive(String id, String json) throws IOException {
        save(ARCHIVE + pageName(id), json);
    }

    public String segment(String id) throws IOException {
        return read(ARCHIVE + "summary-" + pageName(id));
    }

    public void saveSegment(String id, String json) throws IOException {
        save(ARCHIVE + "summary-" + pageName(id), json);
    }

    public String impressions() throws IOException {
        return read(IMPRESSIONS);
    }

    public void saveImpressions(String json) throws IOException {
        save(IMPRESSIONS, json);
    }

    private static String pageName(String id) {
        if (id == null || !PAGE_ID.matcher(id).matches()) throw AgentException.invalidArgument("Invalid archive ID");
        return id + ".json";
    }

    private String read(String path) throws IOException {
        return StorageIo.call(() -> files.read(path));
    }

    private void save(String path, String json) throws IOException {
        StorageIo.run(() -> files.write(new WriteParam(path, json)));
    }
}
