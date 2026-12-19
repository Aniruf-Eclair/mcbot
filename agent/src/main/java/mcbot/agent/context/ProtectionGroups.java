package mcbot.agent.context;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.QueryWindowProtection;

/** Expand lease eventIds to associated public-chat exchanges and tool rounds. */
public final class ProtectionGroups {
    private ProtectionGroups() {}

    public static QueryWindowProtection expand(QueryWindowProtection source, List<ChatMessage> conversation) {
        if (source == null) return null;
        var expanded = new QueryWindowProtection();
        expanded.setEventIds(expandEventIds(source.getEventIds(), conversation));
        expanded.setToolInvocationIds(source.getToolInvocationIds());
        return expanded;
    }

    public static Set<String> expandEventIds(Set<String> eventIds, List<ChatMessage> conversation) {
        if (eventIds == null || eventIds.isEmpty()) return Set.of();
        var expanded = new HashSet<>(eventIds);
        if (conversation == null || conversation.isEmpty()) return Set.copyOf(expanded);
        for (int i = 0; i < conversation.size(); i++) {
            ChatMessage user = conversation.get(i);
            if (user == null || !"user".equals(user.getRole())) continue;
            if (i + 1 >= conversation.size()) break;
            ChatMessage assistant = conversation.get(i + 1);
            if (assistant == null || !"assistant".equals(assistant.getRole())) continue;
            if (assistant.getToolCalls() != null && !assistant.getToolCalls().isEmpty()) continue;
            Set<String> playerWire = user.getWireEventIds();
            Set<String> assistantWire = assistant.getWireEventIds();
            if (intersects(expanded, playerWire) || intersects(expanded, assistantWire)) {
                if (playerWire != null) expanded.addAll(playerWire);
                if (assistantWire != null) expanded.addAll(assistantWire);
            }
        }
        return Set.copyOf(expanded);
    }

    private static boolean intersects(Set<String> expanded, Set<String> wire) {
        if (wire == null || wire.isEmpty()) return false;
        for (String id : wire) {
            if (expanded.contains(id)) return true;
        }
        return false;
    }
}