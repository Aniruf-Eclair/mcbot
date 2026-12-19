package mcbot.agent.context;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.exception.AgentException;
import mcbot.agent.context.domain.QueryWindowProtection;
import mcbot.mcp.catalog.domain.ToolDefinition;

/** Preserve the latest player prompt, keeping each assistant call batch and its receipts together. */
public final class ConversationWindow {
    private static final Gson GSON = new GsonBuilder().serializeNulls().create();
    private long chars;
    private final int charLimit;
    private long tokens;
    private final int tokenLimit;
    private int entries;

    private ConversationWindow(int tokenLimit) {
        this(tokenLimit, QueryLimits.MAX_TRANSCRIPT_HISTORY_CHARS, QueryLimits.MAX_TRANSCRIPT_HISTORY_ENTRIES);
    }

    private ConversationWindow(int tokenLimit, int charLimit, int entries) {
        this.tokenLimit = tokenLimit;
        this.tokens = tokenLimit;
        this.charLimit = charLimit;
        this.chars = charLimit;
        this.entries = entries;
    }

    static List<ChatMessage> replay(List<ChatMessage> history, int budget, int modelWindow) {
        return queryWindow(budget, modelWindow).select(history, false, 0);
    }

    private static ConversationWindow queryWindow(int budget, int modelWindow) {
        return new ConversationWindow(budget, QueryLimits.historyChars(modelWindow), QueryLimits.historyEntries(modelWindow));
    }

    public static List<ChatMessage> replay(List<ChatMessage> history) {
        return new ConversationWindow(Integer.MAX_VALUE).select(history, false, 0);
    }

    /** Public history has no live prompt to pin. Drop both halves if an exchange exceeds the budget. */
    public static List<ChatMessage> replayPublicPairs(List<ChatMessage> pairs) {
        var window = new ConversationWindow(Integer.MAX_VALUE);
        int start = pairs.size();
        while (start >= 2 && window.take(pairs.subList(start - 2, start))) start -= 2;
        return List.copyOf(pairs.subList(start, pairs.size()));
    }

    public static List<ChatMessage> forQuery(List<ChatMessage> conversation, String system,
                                             List<ToolDefinition> tools, int inputBudget) {
        return forQuery(conversation, system, tools, inputBudget, QueryLimits.UNKNOWN_MODEL_WINDOW_TOKENS);
    }

    public static List<ChatMessage> forQuery(List<ChatMessage> conversation, String system,
            List<ToolDefinition> tools, int inputBudget, int modelWindow) {
        return forQuery(conversation, system, tools, inputBudget, modelWindow, 0);
    }

    public static List<ChatMessage> forQuery(List<ChatMessage> conversation, String system,
            List<ToolDefinition> tools, int inputBudget, int modelWindow, int minProtectedHistoryRounds) {
        var window = queryWindow(inputBudget, modelWindow);
        window.chargeSetup(system, tools);
        return window.select(conversation, true, minProtectedHistoryRounds);
    }

    /** Reserves protected evidence first, then fits ordinary history in the remaining budget. */
    public static List<ChatMessage> forQuery(List<ChatMessage> conversation, String system,
            List<ToolDefinition> tools, int inputBudget, int modelWindow, QueryWindowProtection protection) {
        var window = queryWindow(inputBudget, modelWindow);
        window.chargeSetup(system, tools);
        if (protection == null || protection.isEmpty()) {
            return window.select(conversation, true, 0);
        }
        return window.select(conversation, true, protection);
    }

    /** Shared units for history projection, provider feedback and final request selection. */
    public static int estimateTokens(List<ChatMessage> conversation, String system, List<ToolDefinition> tools) {
        return measure(conversation, system, tools).estimatedCost();
    }

    public static ConversationWindow measure(List<ChatMessage> conversation, String system, List<ToolDefinition> tools) {
        var window = new ConversationWindow(Integer.MAX_VALUE);
        window.chargeSetup(system, tools);
        if (conversation != null) {
            for (var message : conversation) if (message != null) window.chargeMessage(message);
        }
        return window;
    }

    public static ConversationWindow preflight(ChatMessage prompt, String system, List<ToolDefinition> tools, int budget, int modelWindow) {
        var fixed = measure(List.of(prompt), system, tools);
        if (fixed.estimatedCost() > budget || fixed.estimatedChars() > QueryLimits.historyChars(modelWindow)) {
            throw AgentException.invalidArgument("Current prompt exceeds the model input budget");
        }
        return fixed;
    }

    public static int estimateTokens(ChatMessage message) {
        if (message == null) return 0;
        var window = new ConversationWindow(Integer.MAX_VALUE);
        window.chargeMessage(message);
        return window.estimatedCost();
    }

    public int estimatedChars() {
        return (int) Math.min(Integer.MAX_VALUE, charLimit - chars);
    }

    public int estimatedCost() {
        return (int) Math.min(Integer.MAX_VALUE, tokenLimit - tokens);
    }

    private void chargeSetup(String system, List<ToolDefinition> tools) {
        charge(system);
        if (tools != null) {
            for (ToolDefinition tool : tools) {
                if (tool == null) continue;
                charge(tool.getName());
                charge(tool.getDescription());
                charge(GSON.toJson(tool.getInputSchema()));
            }
        }
    }

    private List<ChatMessage> select(List<ChatMessage> messages, boolean live) {
        return select(messages, live, 0);
    }

    private List<ChatMessage> select(List<ChatMessage> messages, boolean live, QueryWindowProtection protection) {
        protection = ProtectionGroups.expand(protection, messages);
        var rounds = buildRounds(messages);
        if (rounds.isEmpty()) return List.of();
        int player = playerRound(rounds);
        if (player < 0) return List.of();
        var lastToolRound = latestToolRounds(rounds, protection.getToolInvocationIds());
        var selected = new HashSet<Integer>();

        if (!take(rounds.get(player))) {
            if (live) throw AgentException.invalidArgument("Current prompt exceeds the model input budget");
            return List.of();
        }
        selected.add(player);

        for (int index = 0; index < rounds.size(); index++) {
            if (index == player) continue;
            if (!isProtectedRound(rounds.get(index), index, protection, lastToolRound)) continue;
            if (!take(rounds.get(index))) {
                if (live) throw AgentException.protectedContextOverflow();
                break;
            }
            selected.add(index);
        }

        for (int index = rounds.size() - 1; index >= 0; index--) {
            if (selected.contains(index)) continue;
            if (!isProtectedRound(rounds.get(index), index, protection, lastToolRound)) {
                if (isAssistantOnlyRound(rounds.get(index))
                        && (index == 0 || !isUserOnlyRound(rounds.get(index - 1)))) {
                    continue;
                }
                if (isAssistantOnlyRound(rounds.get(index)) && isUserOnlyRound(rounds.get(index - 1))
                        && !selected.contains(index - 1)) {
                    if (!takeAdjacentUserAssistant(rounds, index - 1)) {
                        if (live && index == rounds.size() - 1) {
                            throw AgentException.invalidArgument("Latest tool round exceeds the model input budget");
                        }
                        break;
                    }
                    selected.add(index - 1);
                    selected.add(index);
                    continue;
                }
            }
            if (!take(rounds.get(index))) {
                if (live && index == rounds.size() - 1) {
                    throw AgentException.invalidArgument("Latest tool round exceeds the model input budget");
                }
                break;
            }
            selected.add(index);
        }

        var output = new ArrayList<ChatMessage>();
        for (int index = 0; index < rounds.size(); index++) {
            if (selected.contains(index)) output.addAll(rounds.get(index));
        }
        assertProtectedSubset(rounds, protection, lastToolRound, selected, live);
        return List.copyOf(output);
    }

    private static void assertProtectedSubset(
            List<List<ChatMessage>> rounds,
            QueryWindowProtection protection,
            Map<String, Integer> lastToolRound,
            Set<Integer> selected,
            boolean live) {
        if (!live || protection == null || protection.isEmpty()) return;
        for (int index = 0; index < rounds.size(); index++) {
            if (isProtectedRound(rounds.get(index), index, protection, lastToolRound) && !selected.contains(index)) {
                throw new IllegalStateException("protected round missing from conversation window");
            }
        }
    }

    private List<ChatMessage> select(List<ChatMessage> messages, boolean live, int minProtectedHistoryRounds) {
        var rounds = buildRounds(messages);
        int player = playerRound(rounds);
        if (player < 0) return List.of();
        if (!take(rounds.get(player))) {
            if (live) throw AgentException.invalidArgument("Current prompt exceeds the model input budget");
            return List.of();
        }
        int start = rounds.size();
        int historyFloor = minProtectedHistoryRounds <= 0 ? 0 : Math.max(0, player - minProtectedHistoryRounds);
        while (start > 0) {
            if (start - 1 != player && start - 1 < historyFloor) break;
            if (start - 1 != player && !take(rounds.get(start - 1))) {
                if (live && start == rounds.size()) {
                    throw AgentException.invalidArgument("Latest tool round exceeds the model input budget");
                }
                break;
            }
            start--;
        }
        // Never start a provider request with the tail of an older player turn.
        while (start < player && !"user".equals(rounds.get(start).get(0).getRole())) start++;
        var output = new ArrayList<ChatMessage>();
        if (start > player) output.addAll(rounds.get(player));
        for (int i = start; i < rounds.size(); i++) output.addAll(rounds.get(i));
        return List.copyOf(output);
    }

    private static ArrayList<List<ChatMessage>> buildRounds(List<ChatMessage> messages) {
        var rounds = new ArrayList<List<ChatMessage>>();
        for (int i = 0; i < messages.size(); i++) {
            ChatMessage message = messages.get(i);
            if (message == null || "tool".equals(message.getRole())) continue;
            var calls = message.getToolCalls();
            if (calls == null || calls.isEmpty()) {
                rounds.add(List.of(message));
            } else if (paired(messages, i + 1, calls)) {
                rounds.add(messages.subList(i, i + 1 + calls.size()));
                i += calls.size();
            }
        }
        return rounds;
    }

    private static int playerRound(List<List<ChatMessage>> rounds) {
        for (int i = rounds.size() - 1; i >= 0; i--) {
            ChatMessage head = rounds.get(i).get(0);
            if (head != null && "user".equals(head.getRole())) return i;
        }
        return -1;
    }

    private static Map<String, Integer> latestToolRounds(List<List<ChatMessage>> rounds, Set<String> invocations) {
        var last = new HashMap<String, Integer>();
        if (invocations == null || invocations.isEmpty()) return last;
        for (int index = 0; index < rounds.size(); index++) {
            for (ChatMessage message : rounds.get(index)) {
                if (message == null) continue;
                for (String key : ProtectionInvocationKeys.keysInMessage(message)) {
                    if (invocations.contains(key)) last.put(key, index);
                }
            }
        }
        return last;
    }

    private static boolean isProtectedRound(
            List<ChatMessage> round,
            int index,
            QueryWindowProtection protection,
            Map<String, Integer> lastToolRound) {
        if (protection == null || protection.isEmpty()) return false;
        Set<String> eventIds = protection.getEventIds();
        Set<String> invocations = protection.getToolInvocationIds();
        for (ChatMessage message : round) {
            if (message == null) continue;
            if (eventIds != null && !eventIds.isEmpty() && message.getWireEventIds() != null) {
                for (String id : message.getWireEventIds()) {
                    if (eventIds.contains(id)) return true;
                }
            }
            if (invocations != null && !invocations.isEmpty()) {
                for (String key : ProtectionInvocationKeys.keysInMessage(message)) {
                    if (invocations.contains(key) && lastToolRound.getOrDefault(key, -1) == index) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isAssistantOnlyRound(List<ChatMessage> round) {
        if (round == null || round.size() != 1) return false;
        ChatMessage head = round.get(0);
        return head != null && "assistant".equals(head.getRole())
                && (head.getToolCalls() == null || head.getToolCalls().isEmpty());
    }

    private static boolean isUserOnlyRound(List<ChatMessage> round) {
        if (round == null || round.size() != 1) return false;
        ChatMessage head = round.get(0);
        return head != null && "user".equals(head.getRole());
    }

    private static boolean paired(List<ChatMessage> messages, int first, List<ToolCall> calls) {
        if (messages.size() - first < calls.size()) return false;
        var ids = new HashSet<String>();
        for (int j = 0; j < calls.size(); j++) {
            ChatMessage result = messages.get(first + j);
            ToolCall call = calls.get(j);
            if (result == null || !"tool".equals(result.getRole()) || !ids.add(call.getId())
                    || !call.getId().equals(result.getToolCallId()) || !call.getName().equals(result.getName())) {
                return false;
            }
        }
        return true;
    }

    private boolean takeAdjacentUserAssistant(List<List<ChatMessage>> rounds, int userIndex) {
        int savedEntries = entries;
        long savedChars = chars;
        long savedTokens = tokens;
        if (take(rounds.get(userIndex)) && take(rounds.get(userIndex + 1))) return true;
        entries = savedEntries;
        chars = savedChars;
        tokens = savedTokens;
        return false;
    }

    private boolean take(List<ChatMessage> round) {
        entries -= round.size();
        if (entries < 0) return false;
        for (var message : round) {
            chargeMessage(message);
            if (chars < 0 || tokens < 0) return false;
        }
        return true;
    }

    private void chargeMessage(ChatMessage message) {
        // CatalogQueryModelClient prepends system text after the window has been selected.
        charge("system".equals(message.getRole()) ? message.getContent() : GSON.toJson(message));
        charge(message.getReasoningContent());
        if (message.getStructuredObservation() != null && !message.getStructuredObservation().isEmpty()) {
            charge(message.getStructuredObservation().toJson());
        }
    }

    private void charge(String text) {
        if (text == null) return;
        chars -= text.length();
        tokens -= estimateTokens(text);
    }

    // Offline estimate for mixed Chinese chat and ASCII JSON. Keep an independent hard character limit.
    public static int estimateTokens(String text) {
        if (text == null) return 0;
        long units = 0;
        for (int i = 0; i < text.length(); i++) {
            units += text.charAt(i) < 128 ? 1 : 4;
        }
        return (int) ((units + 3) / 4);
    }
}
