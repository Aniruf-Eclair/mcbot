package mcbot.agent.context;

import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.context.domain.TranscriptEntry;
import mcbot.agent.context.domain.TranscriptTool;
import mcbot.agent.storage.ChatFiles;

/** Converts between the save's text/tool records and conversation messages. */
public final class TranscriptHistory {
    private TranscriptHistory() {}

    public static List<ChatMessage> loadConversationMessages(TranscriptStore transcript) throws IOException {
        return loadConversationMessages(transcript, false);
    }

    public static List<ChatMessage> loadConversationMessages(TranscriptStore transcript, boolean publicChat)
            throws IOException {
        return publicChat ? new PublicChat(transcript).replay() : ConversationWindow.replay(recent(transcript, false));
    }

    public static List<ChatMessage> loadConversationMessages(TranscriptStore transcript, int inputBudget,
            int modelWindow) throws IOException {
        int chars = QueryLimits.historyChars(modelWindow);
        int bytes = Math.min(ChatFiles.MAX_BYTES - 1,
                Math.max(QueryLimits.MAX_TRANSCRIPT_READ_BYTES, 3 * chars));
        return ConversationWindow.replay(recent(transcript, false, bytes, QueryLimits.historyEntries(modelWindow)),
                inputBudget, modelWindow);
    }

    private static List<ChatMessage> recent(TranscriptStore transcript, boolean publicChat) throws IOException {
        return recent(transcript, publicChat, QueryLimits.MAX_TRANSCRIPT_READ_BYTES,
                QueryLimits.MAX_TRANSCRIPT_HISTORY_ENTRIES);
    }

    private static List<ChatMessage> recent(TranscriptStore transcript, boolean publicChat, int bytes, int rows)
            throws IOException {
        var entries = transcript.loadRecent(bytes, rows);
        // Unmarked (legacy) history and tool receipts are never public. Preserve gaps between channels.
        return entries.stream().map(entry ->
                entry == null || entry.isPublicChat() != publicChat || (publicChat && entry.getTool() != null)
                        ? null : toChatMessage(entry)).toList();
    }

    /** One bounded read per request. Unanswered player lines can identify echoes but never enter the prompt. */
    public static final class PublicChat {
        private final List<ChatMessage> pairs = new ArrayList<>();
        private final Set<String> playerLines = new HashSet<>();

        public PublicChat(TranscriptStore transcript) throws IOException {
            ChatMessage pending = null;
            for (var message : recent(transcript, true)) {
                if (message == null || message.getContent().isBlank()) {
                    pending = null;
                } else if ("user".equals(message.getRole())) {
                    pending = message;
                    String key = playerLine(message.getContent());
                    if (key != null) playerLines.add(key);
                } else {
                    if (pending != null && "assistant".equals(message.getRole())
                            && !playerLines.contains(playerLine(message.getContent()))) {
                        pairs.add(pending);
                        pairs.add(message);
                    }
                    pending = null;
                }
            }
        }

        public List<ChatMessage> replay() {
            return ConversationWindow.replayPublicPairs(pairs);
        }

        public boolean echoesPlayer(ChatMessage current, String reply) {
            String key = playerLine(reply);
            return key != null && (key.equals(playerLine(current.getContent())) || playerLines.contains(key));
        }

        // Compare the entire stamped line. Never normalize text sent to the model, saved or displayed.
        public static String playerLine(String text) {
            String line = Normalizer.normalize(text, Normalizer.Form.NFKC).strip();
            int end = line.indexOf('>');
            if (!line.startsWith("<") || end <= 1) return null;
            String body = line.substring(end + 1).strip().replaceAll("(?U)\\s+", " ");
            return body.isEmpty() ? null : line.substring(0, end + 1) + body;
        }
    }

    public static void append(TranscriptStore transcript, ChatMessage message) throws IOException {
        append(transcript, message, false);
    }

    public static void append(TranscriptStore transcript, ChatMessage message, boolean publicChat) throws IOException {
        var entry = new Message(UUID.randomUUID().toString(), message.getRole(),
                List.of(new TextBlock(message.getContent() == null ? "" : message.getContent())));
        if (message.getToolCalls() != null && !message.getToolCalls().isEmpty()) {
            var tool = new TranscriptTool();
            tool.setCalls(message.getToolCalls().stream().map(call -> new TranscriptTool.Call(
                    call.getId(), call.getName(), call.getArguments(), call.getThoughtSignature())).toList());
            entry.setTool(tool);
        } else if ("tool".equals(message.getRole())) {
            var tool = new TranscriptTool();
            tool.setId(message.getToolCallId());
            tool.setName(message.getName());
            tool.setError(message.isToolError());
            entry.setTool(tool);
        }
        transcript.append(entry, publicChat);
    }

    private static ChatMessage toChatMessage(TranscriptEntry entry) {
        ChatMessage message = new ChatMessage();
        message.setRole(entry.getRole());
        message.setContent(entry.getContent().stream().map(TextBlock::getText).collect(Collectors.joining("\n")));
        TranscriptTool tool = entry.getTool();
        if (tool == null) return message;
        if (tool.getCalls() != null) {
            message.setToolCalls(tool.getCalls().stream().map(TranscriptHistory::toCall).toList());
        } else {
            message.setToolCallId(tool.getId());
            message.setName(tool.getName());
            message.setToolError(tool.isError());
        }
        return message;
    }

    private static ToolCall toCall(TranscriptTool.Call saved) {
        var call = new ToolCall();
        call.setId(saved.getId());
        call.setName(saved.getName());
        call.setArguments(saved.getArguments());
        call.setThoughtSignature(saved.getThoughtSignature());
        return call;
    }
}
