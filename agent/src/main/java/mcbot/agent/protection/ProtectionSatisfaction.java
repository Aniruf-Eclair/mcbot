package mcbot.agent.protection;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import mcbot.agent.context.ProtectionGroups;
import mcbot.agent.context.ProtectionInvocationKeys;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.QueryWindowProtection;
import mcbot.agent.exception.AgentException;

/** Ensures the selected window still satisfies protection requirements from leases. */
public final class ProtectionSatisfaction {
    private ProtectionSatisfaction() {}

    public static void requireSatisfied(
            List<ChatMessage> window, ContextProtection protection, List<ChatMessage> conversation) {
        if (protection == null || window == null) return;
        var required = new QueryWindowProtection();
        required.setEventIds(ProtectionGroups.expandEventIds(protection.aggregateMandatoryEventIds(), conversation));
        required.setToolInvocationIds(protection.queryWindowProtection().getToolInvocationIds());
        requireSatisfied(window, required, conversation);
    }

    public static void requireSatisfied(
            List<ChatMessage> window, QueryWindowProtection required, List<ChatMessage> conversation) {
        if (required == null || required.isEmpty() || window == null) return;
        Set<String> events = required.getEventIds();
        var present = wireEventIds(window);
        if (events != null && !events.isEmpty()) {
            var inConversation = wireEventIds(conversation);
            for (String id : events) {
                if (!inConversation.contains(id)) throw AgentException.protectedContextOverflow();
                if (!present.contains(id)) throw AgentException.protectedContextOverflow();
            }
        }
        Set<String> invocations = required.getToolInvocationIds();
        if (invocations == null || invocations.isEmpty()) return;
        var lastIndex = latestInvocationIndexes(window, invocations);
        for (String id : invocations) {
            int index = lastIndex.getOrDefault(id, -1);
            if (index < 0) throw AgentException.protectedContextOverflow();
            if (!roundPresent(window, index, id)) throw AgentException.protectedContextOverflow();
        }
    }

    private static Set<String> wireEventIds(List<ChatMessage> messages) {
        var ids = new HashSet<String>();
        if (messages == null) return ids;
        for (ChatMessage message : messages) {
            if (message == null || message.getWireEventIds() == null) continue;
            ids.addAll(message.getWireEventIds());
        }
        return ids;
    }

    private static java.util.Map<String, Integer> latestInvocationIndexes(
            List<ChatMessage> window, Set<String> invocationIds) {
        var last = new java.util.HashMap<String, Integer>();
        for (int i = 0; i < window.size(); i++) {
            for (String key : ProtectionInvocationKeys.keysInMessage(window.get(i))) {
                if (invocationIds.contains(key)) last.put(key, i);
            }
        }
        return last;
    }

    private static boolean roundPresent(List<ChatMessage> window, int index, String invocationId) {
        ChatMessage head = window.get(index);
        if (head == null) return false;
        if ("tool".equals(head.getRole())) {
            for (int i = index - 1; i >= 0; i--) {
                ChatMessage candidate = window.get(i);
                if (candidate == null || candidate.getToolCalls() == null) continue;
                if (ProtectionInvocationKeys.messageMatches(candidate, Set.of(invocationId))) {
                    return toolReceiptsPresent(window, i, candidate.getToolCalls().size());
                }
            }
            return false;
        }
        if (head.getToolCalls() == null || head.getToolCalls().isEmpty()) return true;
        if (!ProtectionInvocationKeys.messageMatches(head, Set.of(invocationId))) return false;
        return toolReceiptsPresent(window, index, head.getToolCalls().size());
    }

    private static boolean toolReceiptsPresent(List<ChatMessage> window, int assistantIndex, int toolCount) {
        if (window.size() <= assistantIndex + toolCount) return false;
        for (int j = 0; j < toolCount; j++) {
            ChatMessage tool = window.get(assistantIndex + 1 + j);
            if (tool == null || !"tool".equals(tool.getRole())) return false;
        }
        return true;
    }
}