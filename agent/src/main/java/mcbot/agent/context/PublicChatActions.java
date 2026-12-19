package mcbot.agent.context;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;
import com.google.gson.reflect.TypeToken;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import mcbot.agent.context.constant.ChatLimits;
import mcbot.agent.context.domain.PublicChatAction;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.exception.AgentException;
import mcbot.agent.tool.MovementReceipts;
import mcbot.agent.tool.ToolCatalog;
import mcbot.agent.tool.domain.MovementFacts;
import mcbot.mcp.catalog.enums.ToolCapability;

/** One closed vocabulary for the raw transcript, checkpoints, archive pages and history projections. */
public final class PublicChatActions {
    private static final Gson JSON = codec().create();
    private static final Set<String> TOOLS = Set.of("run_command", "perception", "lua", "unknown");
    private static final Set<String> FAILURES = Set.of("UNAVAILABLE", "INVALID_ARGUMENTS", "UNBOUND",
            "BINDING_CHANGED", "COMMAND_FAILED", "WALK_FAILED", "CATALOG_CHANGED", "FAILED", "REPEATED");
    private static final Set<String> FIELDS = Set.of("sequence", "tool", "status", "issue", "movement");

    private PublicChatActions() {}

    /** Never retain a custom tool name, even if the executor returned it verbatim. */
    public static List<PublicChatAction> snapshot(List<PublicChatAction> actions) {
        if (actions == null || actions.size() > ChatLimits.MAX_ACTIONS) {
            throw AgentException.invalidArgument("Invalid public action count");
        }
        var saved = new ArrayList<PublicChatAction>(actions.size());
        for (var action : actions) {
            if (action == null || !valid(action, saved.size() + 1)) {
                throw AgentException.invalidArgument("Invalid public action outcome");
            }
            saved.add(known(action.getTool()) ? action : new PublicChatAction(
                    action.getSequence(), "unknown", action.getStatus(), action.getIssue()));
        }
        return List.copyOf(saved);
    }

    private static boolean valid(PublicChatAction action, int sequence) {
        if (action.getSequence() == null || action.getSequence() != sequence
                || action.getTool() == null || action.getStatus() == null) return false;
        String issue = action.getIssue();
        var facts = action.getMovement();
        if (facts != null) {
            if (!MovementReceipts.valid(storedMovementCapability(action.getTool()), facts)) return false;
            var expected = MovementReceipts.issue(facts);
            if (!java.util.Objects.equals(issue, expected == null ? null : expected.name())) return false;
        } else if (ToolCatalog.isMovement(storedMovementCapability(action.getTool()))
                && ("SUCCESS".equals(action.getStatus()) || "WALK_FAILED".equals(issue))) {
            return false;
        }
        return switch (action.getStatus()) {
            case "SUCCESS" -> issue == null;
            case "FAILED" -> issue != null && FAILURES.contains(issue);
            case "TIMEOUT", "UNKNOWN", "INTERRUPTED" -> action.getStatus().equals(issue);
            default -> false;
        };
    }

    private static boolean known(String tool) {
        return TOOLS.contains(tool) || ToolCatalog.isMovement(storedMovementCapability(tool))
                || ToolCatalog.isLegacyMovement(tool);
    }

    private static ToolCapability storedMovementCapability(String tool) {
        if (tool == null) return ToolCapability.NONE;
        if ("move_to".equals(tool)) return ToolCapability.MOVE_TO;
        if ("walk".equals(tool)) return ToolCapability.WALK;
        return ToolCapability.NONE;
    }

    /** Reject malformed evidence as a unit. Never silently replay a successful subset of a batch. */
    public static GsonBuilder codec() {
        JsonDeserializer<List<PublicChatAction>> read = (value, type, context) -> {
            if (!value.isJsonArray() || value.getAsJsonArray().size() > ChatLimits.MAX_ACTIONS) {
                throw new JsonParseException("Invalid public action list");
            }
            var actions = new ArrayList<PublicChatAction>();
            for (var element : value.getAsJsonArray()) {
                if (!(element instanceof JsonObject row) || !FIELDS.containsAll(row.keySet())
                        || !(row.get("sequence") instanceof JsonPrimitive number) || !number.isNumber()
                        || !number.getAsString().equals(Integer.toString(actions.size() + 1))) {
                    throw new JsonParseException("Invalid public action fields");
                }
                String tool = string(row.get("tool"));
                JsonElement movement = row.get("movement");
                var facts = movement == null || movement.isJsonNull() ? null
                        : MovementReceipts.readSummary(storedMovementCapability(tool), movement.toString());
                if (movement != null && !movement.isJsonNull() && facts == null) {
                    throw new JsonParseException("Invalid public movement facts");
                }
                var action = new PublicChatAction(actions.size() + 1, tool, string(row.get("status")),
                        string(row.get("issue")), facts);
                if (!valid(action, actions.size() + 1) || !known(tool)) {
                    throw new JsonParseException("Invalid public action outcome");
                }
                actions.add(action);
            }
            return List.copyOf(actions);
        };
        JsonSerializer<MovementFacts> writeFacts = (facts, type, context) ->
                JsonParser.parseString(MovementReceipts.projectSummary(facts));
        return new GsonBuilder().registerTypeAdapter(new TypeToken<List<PublicChatAction>>() {}.getType(), read)
                .registerTypeAdapter(MovementFacts.class, writeFacts);
    }

    private static String string(JsonElement value) {
        if (value == null || value.isJsonNull()) return null;
        if (value instanceof JsonPrimitive text && text.isString()) return text.getAsString();
        throw new JsonParseException("Invalid public action code");
    }

    public static void project(JsonObject row, PublicChatTurn turn) {
        if (turn.getActions() != null) row.add("actions", JSON.toJsonTree(turn.getActions()));
    }

    static int chars(PublicChatTurn turn) {
        return turn.getActions() == null ? 0 : ",\"actions\":".length() + JSON.toJson(turn.getActions()).length();
    }
}
