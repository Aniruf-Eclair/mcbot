package mcbot.aniruf.experience.workspace;

import static mcbot.workspace.access.WorkspaceCaller.LUA;
import static mcbot.workspace.access.WorkspaceCaller.MODEL;
import static mcbot.workspace.access.WorkspaceCaller.module;
import static mcbot.workspace.enums.WorkspaceAccess.READ;
import static mcbot.workspace.enums.WorkspaceAccess.READ_WRITE;
import static mcbot.workspace.enums.WorkspaceScope.OVERLAY;
import static mcbot.workspace.mount.MountTable.INSTANCE_PREFIX;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import mcbot.aniruf.experience.catalog.ExperienceCatalog;
import mcbot.aniruf.experience.catalog.domain.TopicParam;
import mcbot.aniruf.experience.catalog.domain.TopicResult;
import mcbot.aniruf.experience.catalog.enums.TopicStatus;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.WorkspaceFiles;
import mcbot.workspace.file.domain.RenameParam;
import mcbot.workspace.file.domain.WriteParam;
import mcbot.workspace.mount.domain.MountSpec;
import mcbot.workspace.session.WorkspaceSession;

/** Experience owns the script and note grants and the bundled instance defaults. */
public final class ExperienceWorkspace {
    private static final String OWNER = "experience";
    private static final String SCRIPTS = "experience/scripts";
    private static final String NOTES = "experience/notes";

    private ExperienceWorkspace() {}

    public static List<MountSpec> mounts() {
        return List.of(
                new MountSpec("/" + SCRIPTS, OVERLAY, SCRIPTS, OWNER,
                        Map.of(module("agent"), READ_WRITE, MODEL, READ_WRITE, LUA, READ)),
                new MountSpec("/" + NOTES, OVERLAY, NOTES, OWNER,
                        Map.of(module("agent"), READ_WRITE, MODEL, READ_WRITE)));
    }

    /** Call after registering the mounts in a session with instance storage. */
    @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
    public static void initialize(WorkspaceSession session) {
        var catalog = ExperienceCatalog.load(ExperienceCatalog.class.getClassLoader());
        try (var files = session.files(module(OWNER))) {
            for (var topic : catalog.topics()) {
                var note = catalog.read(new TopicParam(topic));
                if (note.getStatus() == TopicStatus.FOUND) installDefault(files, note);
            }
        }
    }

    @InfoMethod({MethodTag.EXPERIENCE, MethodTag.MEMORY})
    private static void installDefault(WorkspaceFiles files, @InfoParam(ParamTag.SOURCE) TopicResult note) {
        String path = INSTANCE_PREFIX + "/" + NOTES + "/" + note.getTopic() + ".md";
        try {
            files.stat(path);
            return;
        } catch (WorkspaceException error) {
            if (!"workspace.missing".equals(error.getCode())) throw error;
        }

        // A user edit between stat and publication wins the non-replacing rename.
        String staged = path + "." + UUID.randomUUID() + ".tmp";
        files.write(new WriteParam(staged, note.getText()));
        try {
            files.rename(new RenameParam(staged, path));
        } catch (WorkspaceException error) {
            try {
                files.delete(staged);
            } catch (WorkspaceException cleanup) {
                error.addSuppressed(cleanup);
                throw error;
            }
            if (!"workspace.exists".equals(error.getCode())) throw error;
        }
    }
}
