package mcbot.agent.context;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.ToNumberPolicy;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.PublicChatAction;
import mcbot.agent.context.domain.TranscriptEntry;
import mcbot.agent.exception.AgentException;
import mcbot.agent.storage.ChatFiles;
import mcbot.agent.storage.TranscriptFile;

/**
 * Ordered history for one open world. Append the user message before calling the model
 * and the assistant message after the model produces it.
 */
@RequiredArgsConstructor
public final class TranscriptStore {
    public static final String PUBLIC_SILENCE = "silence";
    public static final String PUBLIC_ACTIONS = "actions";
    private static final Gson GSON = PublicChatActions.codec().serializeNulls()
            .setObjectToNumberStrategy(ToNumberPolicy.BIG_DECIMAL).create();
    private final TranscriptFile file;

    public void append(Message message) throws IOException {
        append(message, false);
    }

    TranscriptEntry append(Message message, boolean publicChat) throws IOException {
        return append(message, publicChat, null, null);
    }

    private synchronized TranscriptEntry append(Message message, boolean publicChat, UUID playerUuid,
                                                List<PublicChatAction> actions) throws IOException {
        if (message == null) {
            throw AgentException.invalidArgument("Missing transcript message");
        }
        var entry = new TranscriptEntry(message.getUuid(), message.getRole(), message.getContent(),
                Instant.now().toString());
        entry.setTool(message.getTool());
        entry.setPublicChat(publicChat);
        entry.setActions(actions);
        if (publicChat && "user".equals(entry.getRole())) entry.setPlayerUuid(playerUuid);
        if (!valid(entry)) {
            throw AgentException.invalidArgument("Invalid transcript message");
        }
        // Keep the original wire shape outside public outcomes, including nulls inside private tool arguments.
        var row = GSON.toJsonTree(entry).getAsJsonObject();
        if (actions == null) row.remove("actions");
        file.appendLine(GSON.toJson(row));
        return entry;
    }

    public TranscriptEntry appendPublic(Message message) throws IOException {
        return append(message, true);
    }

    public TranscriptEntry appendPublic(Message message, UUID playerUuid) throws IOException {
        return append(message, true, playerUuid, null);
    }

    public TranscriptEntry appendPublicOutcome(Message message, List<PublicChatAction> actions) throws IOException {
        return append(message, true, null, PublicChatActions.snapshot(actions));
    }

    public ChatFiles chatFiles() {
        return file.chatFiles();
    }

    public long size() throws IOException {
        return file.size();
    }

    public byte[] boundary(long through) throws IOException {
        return file.boundary(through);
    }

    public TranscriptCursor cursor(long offset) throws IOException {
        return new TranscriptCursor(file, offset);
    }

    /** The query path uses a bounded suffix. Keep load() strict for explicit inspection. */
    synchronized List<TranscriptEntry> loadRecent(int maxBytes, int maxEntries) throws IOException {
        String tail;
        try {
            tail = file.readTail(maxBytes);
        } catch (NoSuchFileException missing) {
            return List.of();
        }
        var lines = new ArrayDeque<String>();
        tail.lines().filter(line -> !line.isBlank()).forEach(line -> {
            if (lines.size() == maxEntries) lines.removeFirst();
            lines.addLast(line);
        });
        var entries = new ArrayList<TranscriptEntry>(lines.size());
        for (String line : lines) {
            try {
                entries.add(parse(line, entries.size() + 1));
            } catch (IOException damagedLine) {
                // Preserve a gap so a result can never be paired across a torn record.
                entries.add(null);
            }
        }
        return entries;
    }

    public synchronized List<TranscriptEntry> load() throws IOException {
        var entries = new ArrayList<TranscriptEntry>();
        try (var reader = file.openReader()) {
            int number = 0;
            for (String line; (line = reader.readLine()) != null; ) {
                number++;
                if (!line.isBlank()) {
                    entries.add(parse(line, number));
                }
            }
        } catch (NoSuchFileException missing) {
            return List.of();
        }
        return entries;
    }

    static TranscriptEntry parse(String line, int number) throws IOException {
        try {
            var entry = GSON.fromJson(line, TranscriptEntry.class);
            if (!valid(entry)) {
                throw new IOException("Invalid transcript entry at line " + number);
            }
            return entry;
        } catch (JsonParseException error) {
            throw new IOException("Invalid transcript JSON at line " + number, error);
        }
    }

    private static boolean valid(TranscriptEntry entry) {
        return entry != null && entry.getRecordedAt() != null
                && entry.getUuid() != null && !entry.getUuid().isBlank()
                && entry.getContent() != null
                && validRole(entry)
                && entry.getContent().stream().allMatch(block -> block != null && block.getText() != null);
    }

    private static boolean validRole(TranscriptEntry entry) {
        var tool = entry.getTool();
        var actions = entry.getActions();
        if (actions != null && (!entry.isPublicChat() || tool != null)) return false;
        if (PUBLIC_ACTIONS.equals(entry.getRole())) {
            return actions != null && !actions.isEmpty() && entry.getContent().isEmpty();
        }
        if (PUBLIC_SILENCE.equals(entry.getRole())) {
            return entry.isPublicChat() && tool == null && entry.getContent().isEmpty()
                    && (actions == null || actions.isEmpty());
        }
        if (actions != null && !"assistant".equals(entry.getRole())) return false;
        if (tool == null) return "user".equals(entry.getRole()) || "assistant".equals(entry.getRole());
        if ("tool".equals(entry.getRole())) {
            return tool.getCalls() == null && tool.getId() != null && !tool.getId().isBlank()
                    && tool.getName() != null && !tool.getName().isBlank();
        }
        return "assistant".equals(entry.getRole()) && tool.getCalls() != null && !tool.getCalls().isEmpty()
                && tool.getCalls().stream().allMatch(call -> call != null && call.getId() != null
                        && !call.getId().isBlank() && call.getName() != null && !call.getName().isBlank());
    }
}
