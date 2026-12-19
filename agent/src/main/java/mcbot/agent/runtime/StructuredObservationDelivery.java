package mcbot.agent.runtime;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.exception.AgentException;
import mcbot.agent.context.domain.StructuredObservationPack;
import mcbot.mcp.wire.ModJson;

/** Pins must-keep structured facts through reserve, windowing, refit, and provider wire copies. */
public final class StructuredObservationDelivery {
    private static final String MARKER_BEGIN = "<structured_observation>";
    private static final String MARKER_END = "</structured_observation>";

    private StructuredObservationDelivery() {}

    public static void pin(ChatMessage receipt, StructuredObservationPack pack) {
        pin(receipt, pack, ObservationDeliveryRollback.NONE);
    }

    public static void pin(ChatMessage receipt, StructuredObservationPack pack, ObservationDeliveryRollback rollback) {
        if (!rollback.structuredWireEnabled() || receipt == null || pack == null || pack.isEmpty()) return;
        receipt.setStructuredObservation(pack);
    }

    /** Attach must-keep facts to the last user row for provider wire copies (not a tool receipt). */
    public static List<ChatMessage> withTurnZeroFacts(List<ChatMessage> window, StructuredObservationPack pack,
            ObservationDeliveryRollback rollback) {
        if (!rollback.structuredWireEnabled() || window == null || pack == null || pack.isEmpty()) {
            return window == null ? List.of() : List.copyOf(window);
        }
        var copy = new ArrayList<ChatMessage>(window.size());
        boolean pinned = false;
        for (int i = window.size() - 1; i >= 0; i--) {
            var row = window.get(i);
            if (!pinned && row != null && "user".equals(row.getRole())) {
                var clone = new ChatMessage();
                clone.setRole(row.getRole());
                clone.setContent(row.getContent());
                clone.setToolCalls(row.getToolCalls());
                clone.setToolCallId(row.getToolCallId());
                clone.setName(row.getName());
                clone.setToolError(row.isToolError());
                clone.setReasoningContent(row.getReasoningContent());
                clone.setWireEventIds(row.getWireEventIds());
                clone.setRuntimeInvocationId(row.getRuntimeInvocationId());
                pin(clone, pack, rollback);
                copy.add(0, clone);
                pinned = true;
            } else {
                copy.add(0, row);
            }
        }
        return List.copyOf(copy);
    }

    public static boolean mustKeepFits(List<ChatMessage> window, String system,
            List<mcbot.mcp.catalog.domain.ToolDefinition> tools, int inputBudget) {
        int cost = mustKeepCost(window, system, tools);
        return cost <= inputBudget;
    }

    public static int mustKeepCost(List<ChatMessage> window, String system,
            List<mcbot.mcp.catalog.domain.ToolDefinition> tools) {
        var copy = wireCopy(window);
        int base = ConversationWindow.estimateTokens(copy, system, tools);
        return base;
    }

    public static void requireMustKeepFits(List<ChatMessage> window, String system,
            List<mcbot.mcp.catalog.domain.ToolDefinition> tools, int inputBudget) {
        if (!mustKeepFits(window, system, tools, inputBudget)) {
            throw AgentException.protectedContextOverflow();
        }
    }

    /** Shallow copy for provider calls; structured facts ride outside tool receipt truncation. */
    public static List<ChatMessage> wireCopy(List<ChatMessage> window) {
        return wireCopy(window, ObservationDeliveryRollback.NONE);
    }

    public static List<ChatMessage> wireCopy(List<ChatMessage> window, ObservationDeliveryRollback rollback) {
        if (!rollback.structuredWireEnabled() || window == null) {
            return window == null ? List.of() : List.copyOf(window);
        }
        var copy = new ArrayList<ChatMessage>(window.size());
        for (ChatMessage row : window) {
            if (row == null) {
                copy.add(null);
                continue;
            }
            if (row.getStructuredObservation() == null) {
                copy.add(row);
                continue;
            }
            var clone = new ChatMessage();
            clone.setRole(row.getRole());
            clone.setContent(factsAugmentedContent(row.getContent(), row.getStructuredObservation()));
            clone.setToolCalls(row.getToolCalls());
            clone.setToolCallId(row.getToolCallId());
            clone.setName(row.getName());
            clone.setToolError(row.isToolError());
            clone.setReasoningContent(row.getReasoningContent());
            clone.setWireEventIds(row.getWireEventIds());
            clone.setRuntimeInvocationId(row.getRuntimeInvocationId());
            clone.setStructuredObservation(row.getStructuredObservation());
            copy.add(clone);
        }
        return List.copyOf(copy);
    }

    public static String factsAugmentedContent(String content, StructuredObservationPack pack) {
        if (pack == null || pack.isEmpty()) return content == null ? "" : content;
        String body = MARKER_BEGIN + pack.toJson() + MARKER_END;
        if (content == null || content.isBlank()) return body;
        return content + "\n" + body;
    }

    public static StructuredObservationPack parseFromWireContent(String content) {
        if (content == null) return null;
        int start = content.indexOf(MARKER_BEGIN);
        int end = content.indexOf(MARKER_END);
        if (start < 0 || end <= start) return null;
        String json = content.substring(start + MARKER_BEGIN.length(), end);
        return ModJson.parse(json, StructuredObservationPack.class);
    }

    /** Assert threat rows and status sections survived window selection. */
    public static void assertMustKeepPresent(StructuredObservationPack expected, StructuredObservationPack actual) {
        if (expected == null || expected.isEmpty()) return;
        if (actual == null || actual.isEmpty()) {
            throw new AssertionError("structured pack dropped");
        }
        if (expected.getThreats() != null) {
            for (var threat : expected.getThreats()) {
                boolean found = actual.getThreats().stream().anyMatch(row ->
                        threat.getMode() != null && threat.getMode().equals(row.getMode())
                                && (threat.getTypeKey() == null || threat.getTypeKey().equals(row.getTypeKey()))
                                && (threat.getReferenceId() == null || threat.getReferenceId().equals(row.getReferenceId())));
                if (!found) throw new AssertionError("missing threat row " + threat.getMode());
            }
        }
        assertStatus(expected.getChange(), actual.getChange());
        assertStatus(expected.getTask(), actual.getTask());
        assertSelfItems(expected.getSelfItems(), actual.getSelfItems());
        assertPrediction(expected.getPrediction(), actual.getPrediction());
    }

    private static void assertPrediction(StructuredObservationPack.PredictionSection expected,
            StructuredObservationPack.PredictionSection actual) {
        if (expected == null) return;
        if (actual == null) throw new AssertionError("prediction section dropped");
        if (expected.getSubjects() != null && !expected.getSubjects().isEmpty()) {
            if (actual.getSubjects() == null || actual.getSubjects().size() < expected.getSubjects().size()) {
                throw new AssertionError("prediction subject rows dropped");
            }
            return;
        }
        if (expected.getStatus() != null && !expected.getStatus().equals(actual.getStatus())) {
            throw new AssertionError("prediction status dropped: " + expected.getStatus());
        }
    }

    private static void assertStatus(StructuredObservationPack.SectionStatus expected,
            StructuredObservationPack.SectionStatus actual) {
        if (expected == null) return;
        if (actual == null || !expected.getStatus().equals(actual.getStatus())) {
            throw new AssertionError("section status dropped: " + expected.getStatus());
        }
    }

    private static void assertSelfItems(StructuredObservationPack.SelfItemsSection expected,
            StructuredObservationPack.SelfItemsSection actual) {
        if (expected == null) return;
        if (actual == null || !expected.getStatus().equals(actual.getStatus())) {
            throw new AssertionError("self_items status dropped: " + expected.getStatus());
        }
    }

    public static boolean receiptAllowsTrimming(String receipt) {
        if (receipt == null) return true;
        return parseFromWireContent(receipt) == null;
    }

    public static JsonObject minimalThreatOnly(StructuredObservationPack pack) {
        var root = JsonParser.parseString(pack.toJson()).getAsJsonObject();
        if (root.has("threats")) return root;
        throw new AssertionError("no threats in pack");
    }
}