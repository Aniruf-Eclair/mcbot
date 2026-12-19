package mcbot.agent.storage;

import static java.nio.charset.StandardCharsets.UTF_8;
import static mcbot.workspace.enums.WorkspaceDirectory.CONTEXT;
import static mcbot.workspace.file.WorkspaceFiles.MAX_FILE_BYTES;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.file.NoSuchFileException;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import mcbot.workspace.file.PrivateWorkspaceFiles;
import mcbot.workspace.file.domain.ReadRangeParam;
import mcbot.workspace.file.domain.WriteParam;

/** A transcript can exceed the text file limit. Checkpoints and cursors count UTF-8 bytes. */
@RequiredArgsConstructor
public final class TranscriptFile {
    private static final String PATH = CONTEXT.getPath() + "/transcript.jsonl";
    private final PrivateWorkspaceFiles files;

    public ChatFiles chatFiles() {
        return new ChatFiles(files);
    }

    public void checkOpen() throws IOException {
        StorageIo.run(files::checkOpen);
    }

    public long size() throws IOException {
        try {
            return StorageIo.call(() -> files.stat(PATH)).getSize();
        } catch (NoSuchFileException empty) {
            return 0;
        }
    }

    private byte[] read(long offset, int count) throws IOException {
        return StorageIo.call(() -> files.readRange(new ReadRangeParam(PATH, offset, count)));
    }

    public byte[] boundary(long through) throws IOException {
        int count = (int) Math.min(4096, through);
        byte[] bytes = read(through - count, count);
        if (bytes.length != count) throw new IOException("Incomplete transcript boundary");
        return bytes;
    }

    public void appendLine(String line) throws IOException {
        // Never let a torn last row swallow the next player turn.
        long size = size();
        boolean separate = false;
        if (size > 0) {
            byte[] last = read(size - 1, 1);
            if (last.length == 0) throw new IOException("Transcript changed while appending");
            separate = last[0] != '\n';
        }
        String text = (separate ? "\n" : "") + line + "\n";
        StorageIo.run(() -> files.append(new WriteParam(PATH, text)));
    }

    /** Skip the cut row before decoding a bounded suffix, even inside a UTF-8 character. */
    public String readTail(int maxBytes) throws IOException {
        long size = size();
        if (size == 0) return "";
        long start = Math.max(0, size - maxBytes - 1L);
        var data = ByteBuffer.wrap(read(start, (int) (size - start)));
        if (size > maxBytes) {
            while (data.hasRemaining() && data.get() != '\n') {
                // Advance to the first complete row.
            }
        }
        return UTF_8.decode(data).toString();
    }

    public BufferedReader openReader() {
        return new BufferedReader(new InputStreamReader(openStream(0), UTF_8));
    }

    /** Both the line reader and the transcript cursor buffer this range stream. */
    public InputStream openStream(long offset) {
        return new InputStream() {
            private long position = offset;

            @Override
            public int read() throws IOException {
                byte[] single = new byte[1];
                return read(single, 0, 1) < 0 ? -1 : Byte.toUnsignedInt(single[0]);
            }

            @Override
            public int read(byte[] target, int start, int length) throws IOException {
                Objects.checkFromIndexSize(start, length, target.length);
                if (length == 0) return 0;
                byte[] bytes = TranscriptFile.this.read(position, Math.min(length, MAX_FILE_BYTES));
                if (bytes.length == 0) return -1;
                System.arraycopy(bytes, 0, target, start, bytes.length);
                position += bytes.length;
                return bytes.length;
            }
        };
    }
}
