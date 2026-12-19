package mcbot.agent.storage;

import java.io.IOException;
import java.util.function.Supplier;
import mcbot.workspace.exception.WorkspaceException;

/** Preserve checked IO failures, including missing files, for journal recovery. */
final class StorageIo {
    private StorageIo() {}

    static <T> T call(Supplier<T> operation) throws IOException {
        try {
            return operation.get();
        } catch (WorkspaceException error) {
            if (error.getCause() instanceof IOException io) throw io;
            throw new IOException(error.getMessage(), error);
        }
    }

    static void run(Runnable operation) throws IOException {
        call(() -> {
            operation.run();
            return null;
        });
    }
}
