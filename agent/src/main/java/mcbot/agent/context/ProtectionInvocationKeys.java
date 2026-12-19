package mcbot.agent.context;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.ToolCall;

/** Match protected tool batches by stable runtime keys, not provider tool_call_id alone. */
public final class ProtectionInvocationKeys {
    private ProtectionInvocationKeys() {}

    public static String callKey(ToolCall call) {
        if (call == null) return null;
        if (call.getRuntimeInvocationId() != null && !call.getRuntimeInvocationId().isBlank()) {
            return call.getRuntimeInvocationId();
        }
        return call.getId();
    }

    public static String messageKey(ChatMessage message) {
        if (message == null) return null;
        if (message.getRuntimeInvocationId() != null && !message.getRuntimeInvocationId().isBlank()) {
            return message.getRuntimeInvocationId();
        }
        if ("tool".equals(message.getRole())) return message.getToolCallId();
        return null;
    }

    public static Set<String> keysInMessage(ChatMessage message) {
        var keys = new HashSet<String>();
        if (message == null) return keys;
        String direct = messageKey(message);
        if (direct != null) keys.add(direct);
        if (message.getToolCalls() != null) {
            for (ToolCall call : message.getToolCalls()) {
                String key = callKey(call);
                if (key != null) keys.add(key);
            }
        }
        return keys;
    }

    public static boolean messageMatches(ChatMessage message, Set<String> invocationIds) {
        if (invocationIds == null || invocationIds.isEmpty() || message == null) return false;
        for (String key : keysInMessage(message)) {
            if (invocationIds.contains(key)) return true;
        }
        return false;
    }

    public static int latestIndex(List<ChatMessage> window, Set<String> invocationIds) {
        int last = -1;
        if (window == null || invocationIds == null || invocationIds.isEmpty()) return last;
        for (int i = 0; i < window.size(); i++) {
            ChatMessage message = window.get(i);
            if (!messageMatches(message, invocationIds)) continue;
            for (String key : keysInMessage(message)) {
                if (invocationIds.contains(key)) last = i;
            }
        }
        return last;
    }
}