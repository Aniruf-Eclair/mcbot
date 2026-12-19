package mcbot.agent.workspace;

import static mcbot.workspace.enums.WorkspaceDirectory.CONTEXT;
import static mcbot.workspace.enums.WorkspaceDirectory.CONTEXT_HISTORY;
import static mcbot.workspace.enums.WorkspaceDirectory.SANDBOX;

import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.storage.TranscriptFile;
import mcbot.workspace.access.WorkspaceCaller;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.PrivateWorkspaceFiles;
import mcbot.workspace.file.WorkspaceFiles;
import mcbot.workspace.file.domain.RenameParam;
import mcbot.workspace.session.WorkspaceSession;
import mcbot.workspace.shell.WorkspaceShell;

/** Agent handles for one activation. Private journal access never reaches a model tool. */
public final class WorkspaceRoot implements AutoCloseable {
    private final WorkspaceSession session;
    private final boolean ownsSession;
    private final WorkspaceFiles files;
    private final WorkspaceShell commands;
    private PrivateWorkspaceFiles journal;
    private volatile TranscriptStore transcript;

    private WorkspaceRoot(WorkspaceSession session, boolean ownsSession) {
        this.session = session;
        this.ownsSession = ownsSession;
        files = session.files(WorkspaceCaller.MODEL);
        commands = new WorkspaceShell(files, SANDBOX.getPath());
        openJournal();
    }

    public static WorkspaceRoot open(Path workspaceDirectory) {
        return new WorkspaceRoot(WorkspaceSession.openWorld(workspaceDirectory), true);
    }

    public static WorkspaceRoot attach(WorkspaceSession session) {
        return new WorkspaceRoot(session, false);
    }

    private void openJournal() {
        journal = session.moduleFiles(CONTEXT.getOwner());
        transcript = new TranscriptStore(new TranscriptFile(journal));
    }

    public WorkspaceFiles files() {
        return files;
    }

    public WorkspaceShell commands() {
        return commands;
    }

    public TranscriptStore transcript() {
        return transcript;
    }

    /** Retire the old writers in the same critical section as the move, only after it succeeds. */
    public void archiveContext() throws IOException {
        synchronized (session) {
            try {
                journal.archive(new RenameParam(CONTEXT.getPath(), CONTEXT_HISTORY.getPath() + "/" + UUID.randomUUID()));
                journal.close();
                openJournal();
            } catch (WorkspaceException error) {
                throw new IOException(error.getMessage(), error);
            }
        }
    }

    @Override
    public void close() {
        synchronized (session) {
            journal.close();
            files.close();
            if (ownsSession) session.close();
        }
    }
}
