package mcbot.agent.context;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import mcbot.agent.storage.ChatFiles;
import mcbot.agent.context.domain.TranscriptEntry;
import mcbot.agent.storage.TranscriptFile;

/** Streams old saves or a checkpoint suffix. A malformed or oversized row breaks a pair. */
public final class TranscriptCursor implements AutoCloseable {
    private final TranscriptFile file;
    private final BufferedInputStream input;
    private final ByteArrayOutputStream line = new ByteArrayOutputStream();
    private long position;
    private int number;
    private TranscriptEntry entry;

    TranscriptCursor(TranscriptFile file, long position) throws IOException {
        this.file = file;
        this.input = new BufferedInputStream(file.openStream(position), 64 * 1024);
        this.position = position;
    }

    public boolean advance() throws IOException {
        file.checkOpen(); // A reset may retire this cursor while its read buffer still contains rows.
        line.reset();
        boolean oversized = false;
        int next;
        while ((next = input.read()) != -1) {
            position++;
            if (next == '\n') break;
            if (line.size() < ChatFiles.MAX_BYTES) line.write(next);
            else oversized = true;
        }
        if (next == -1 && line.size() == 0) return false;
        entry = null;
        number++;
        if (!oversized) {
            try {
                entry = TranscriptStore.parse(line.toString(StandardCharsets.UTF_8), number);
            } catch (IOException damaged) {
                // A torn line cannot contribute either half of an exchange.
            }
        }
        return true;
    }

    public long position() {
        return position;
    }

    public TranscriptEntry entry() {
        return entry;
    }

    @Override
    public void close() throws IOException {
        input.close();
    }
}
