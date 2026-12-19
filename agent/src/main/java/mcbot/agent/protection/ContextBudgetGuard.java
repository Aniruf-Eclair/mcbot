package mcbot.agent.protection;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import mcbot.agent.protection.domain.ProtectionLease;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.ProtectionGroups;
import mcbot.agent.context.ProtectionInvocationKeys;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.exception.AgentException;
import mcbot.mcp.catalog.domain.ToolDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** K′ checks and tier-A shedding before a model request is sent. */
public final class ContextBudgetGuard {
    private static final Logger LOG = LoggerFactory.getLogger(ContextBudgetGuard.class);

    private ContextBudgetGuard() {}

    public static void ensureProtectedWithinBudget(
            List<ChatMessage> window,
            String system,
            List<ToolDefinition> tools,
            int inputBudget,
            Set<String> protectedEventIds,
            Runnable stripRecall,
            IntSupplier releaseEndedWork) {
        int cFixed = ConversationWindow.measure(List.of(), system, tools).estimatedCost();
        int kEff = inputBudget - cFixed;
        int cProtected = protectedTokenCost(window, protectedEventIds, Set.of());
        if (cProtected <= kEff) return;

        if (stripRecall != null) stripRecall.run();
        cProtected = protectedTokenCost(window, protectedEventIds, Set.of());
        if (cProtected <= kEff) return;

        if (releaseEndedWork != null) releaseEndedWork.getAsInt();
        cProtected = protectedTokenCost(window, protectedEventIds, Set.of());
        if (cProtected <= kEff) return;

        LOG.warn("Agent protected context overflow k_eff={} c_protected={} leases_hint=protected_events={}",
                kEff, cProtected, protectedEventIds == null ? 0 : protectedEventIds.size());
        throw AgentException.protectedContextOverflow();
    }

    public static void ensureProtectedWithinBudget(
            List<ChatMessage> window,
            String system,
            List<ToolDefinition> tools,
            int inputBudget,
            ContextProtection protection,
            Runnable stripRecall) {
        ensureProtectedWithinBudget(window, system, tools, inputBudget, protection, window, stripRecall, null);
    }

    public static void ensureProtectedWithinBudget(
            List<ChatMessage> window,
            String system,
            List<ToolDefinition> tools,
            int inputBudget,
            ContextProtection protection,
            Runnable stripRecall,
            Predicate<ProtectionLease> endedWork) {
        ensureProtectedWithinBudget(window, system, tools, inputBudget, protection, window, stripRecall, endedWork);
    }

    public static void ensureProtectedWithinBudget(
            List<ChatMessage> window,
            String system,
            List<ToolDefinition> tools,
            int inputBudget,
            ContextProtection protection,
            List<ChatMessage> conversationForGroups,
            Runnable stripRecall,
            Predicate<ProtectionLease> endedWork) {
        if (protection == null) {
            ensureProtectedWithinBudget(window, system, tools, inputBudget, Set.of(), stripRecall, null);
            return;
        }
        var hint = expandedHint(protection, conversationForGroups);
        var eventIds = hint.getEventIds();
        var invocations = hint.getToolInvocationIds();
        int cFixed = ConversationWindow.measure(List.of(), system, tools).estimatedCost();
        int kEff = inputBudget - cFixed;
        int cProtected = protectedTokenCost(window, eventIds, invocations);
        if (cProtected <= kEff) return;

        if (stripRecall != null) stripRecall.run();
        hint = expandedHint(protection, conversationForGroups);
        eventIds = hint.getEventIds();
        invocations = hint.getToolInvocationIds();
        cProtected = protectedTokenCost(window, eventIds, invocations);
        if (cProtected <= kEff) return;

        if (endedWork != null) {
            protection.releaseEndedWork(endedWork);
            hint = expandedHint(protection, conversationForGroups);
            eventIds = hint.getEventIds();
            invocations = hint.getToolInvocationIds();
        }
        cProtected = protectedTokenCost(window, eventIds, invocations);
        if (cProtected <= kEff) return;

        LOG.warn("Agent protected context overflow k_eff={} c_protected={} leases_hint=protected_events={}",
                kEff, cProtected, eventIds.size());
        throw AgentException.protectedContextOverflow();
    }

    public static int protectedTokenCost(List<ChatMessage> window, Set<String> protectedEventIds) {
        return protectedTokenCost(window, protectedEventIds, Set.of());
    }

    public static int protectedTokenCost(
            List<ChatMessage> window, Set<String> protectedEventIds, Set<String> toolInvocationIds) {
        if (window == null || window.isEmpty()) return 0;
        boolean hasEvents = protectedEventIds != null && !protectedEventIds.isEmpty();
        boolean hasTools = toolInvocationIds != null && !toolInvocationIds.isEmpty();
        if (!hasEvents && !hasTools) return 0;
        var lastInvocationIndex = latestToolMessageIndex(window, toolInvocationIds);
        var counted = new HashSet<Integer>();
        int tokens = 0;
        for (int i = 0; i < window.size(); i++) {
            ChatMessage message = window.get(i);
            if (message == null || !protectedMessage(message, i, protectedEventIds, toolInvocationIds, lastInvocationIndex)) {
                continue;
            }
            if (!counted.add(i)) continue;
            tokens += ConversationWindow.estimateTokens(message);
            if (message.getReasoningContent() != null) {
                tokens += ConversationWindow.estimateTokens(message.getReasoningContent());
            }
        }
        return tokens;
    }

    private static java.util.Map<String, Integer> latestToolMessageIndex(
            List<ChatMessage> window, Set<String> toolInvocationIds) {
        var last = new java.util.HashMap<String, Integer>();
        if (toolInvocationIds == null || toolInvocationIds.isEmpty()) return last;
        for (int i = 0; i < window.size(); i++) {
            ChatMessage message = window.get(i);
            if (message == null) continue;
            for (String key : ProtectionInvocationKeys.keysInMessage(message)) {
                if (toolInvocationIds.contains(key)) last.put(key, i);
            }
        }
        return last;
    }

    private static mcbot.agent.context.domain.QueryWindowProtection expandedHint(
            ContextProtection protection, List<ChatMessage> conversation) {
        return ProtectionGroups.expand(protection.queryWindowProtection(), conversation);
    }

    private static boolean protectedMessage(
            ChatMessage message,
            int index,
            Set<String> protectedEventIds,
            Set<String> toolInvocationIds,
            java.util.Map<String, Integer> lastInvocationIndex) {
        if (protectedEventIds != null && message.getWireEventIds() != null) {
            for (String id : message.getWireEventIds()) {
                if (protectedEventIds.contains(id)) return true;
            }
        }
        if (toolInvocationIds == null || toolInvocationIds.isEmpty()) return false;
        for (String key : ProtectionInvocationKeys.keysInMessage(message)) {
            if (toolInvocationIds.contains(key) && lastInvocationIndex.getOrDefault(key, -1) == index) {
                return true;
            }
        }
        return false;
    }
}