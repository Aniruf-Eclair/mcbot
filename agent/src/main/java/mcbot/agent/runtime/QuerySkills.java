package mcbot.agent.runtime;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.exception.AgentException;
import mcbot.agent.runtime.port.QueryLocalTools;
import mcbot.agent.storage.ChatFiles;
import mcbot.common.compat.DefaultJsonNameMatcher;
import mcbot.common.compat.NameMatchKind;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.enums.ToolCapability;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** One authorized snapshot. Only names survive the query, never the contents or a grant to use them. */
final class QuerySkills {
    static final String READER = "activate_skill";
    private static final Logger LOG = LoggerFactory.getLogger(QuerySkills.class);
    private static final Gson GSON = new Gson();
    private final ChatFiles files;
    private final boolean publicChat;
    private final Map<String, String> documents = new LinkedHashMap<>();
    private final Set<String> remembered = new LinkedHashSet<>();
    private final Set<String> requested = new LinkedHashSet<>();
    private final Set<String> supplied = new LinkedHashSet<>();
    private final Set<String> described = new LinkedHashSet<>();
    private final Set<String> included = new LinkedHashSet<>();
    private String instructions = "";
    private boolean readerAvailable;

    private final int modelWindow;

    QuerySkills(List<ToolDefinition> tools, QueryOptions options) {
        modelWindow = options.getModelClient() == null ? QueryLimits.UNKNOWN_MODEL_WINDOW_TOKENS
                : options.getModelClient().contextWindowTokens();
        files = options.getTranscript().chatFiles();
        publicChat = options.isPublicChat() || options.getEnvironmentTrigger() != null;
        if (tools == null) return;
        for (var tool : tools) {
            if (READER.equals(tool.getName())) throw AgentException.invalidArgument("Reserved model tool name");
            String body = tool.getAgentSkill();
            if (body == null || body.isBlank()) body = tool.getSkill();
            if (body == null || body.isBlank()) continue;
            documents.put(tool.getName(), "\n<skill_content name=\"" + tool.getName() + "\">\n"
                    + body + "\n</skill_content>\n");
        }
        if (documents.isEmpty()) return;
        try {
            var names = GSON.fromJson(files.activeSkills(publicChat), String[].class);
            remembered.addAll(List.of(names));
        } catch (NoSuchFileException firstUse) {
            // A new session or a save predating skill activation has no names yet.
        } catch (IOException | RuntimeException invalid) {
            LOG.warn("Agent skipped unavailable skill state");
        }
    }

    List<ToolDefinition> advertise(List<ToolDefinition> authorized) {
        if (documents.isEmpty()) return authorized;
        var tools = new ArrayList<>(authorized);
        tools.add(new ToolDefinition(READER, "按工具名读取用法，不执行该工具。说明见本轮 skill_content。",
                Group.SENSE, ToolCapability.NONE, Map.of("type", "object",
                "properties", Map.of("name", Map.of("type", "string", "enum", List.copyOf(documents.keySet()))),
                "required", List.of("name")), null, null));
        return List.copyOf(tools);
    }

    static boolean reader(ToolCall call) {
        return call != null && READER.equals(call.getName());
    }

    boolean empty() {
        return documents.isEmpty();
    }

    private static String target(ToolCall call) {
        if (call.getArguments() == null || !(call.getArguments().get("name") instanceof String name)) return "";
        return name;
    }

    /** Project even failed calls so a bad first argument can be corrected on the very next turn. */
    void request(List<ToolCall> calls, List<ToolDefinition> advertised, boolean readerAvailable, QueryLocalTools local) {
        if (documents.isEmpty()) return;
        this.readerAvailable = readerAvailable;
        requested.clear();
        described.clear();
        supplied.clear();
        var names = advertised.stream().map(ToolDefinition::getName).toList();
        for (var call : calls) {
            if (call == null || call.getName() == null || reader(call) && !readerAvailable) continue;
            if (local != null && local.handles(call)) {
                if (local.maxActions(call.getName()) == 0) described.add(target(call));
                continue;
            }
            String name = reader(call) ? target(call) : DefaultJsonNameMatcher.INSTANCE.match(
                    call.getName(), names, Function.identity(), NameMatchKind.TOOL).unique();
            if (documents.containsKey(name)) requested.add(name);
        }
    }

    /** A complete local documentation reply already carries this skill in the paired tool message. */
    void supplied(ToolCall call) {
        String name = target(call);
        if (described.contains(name) && documents.containsKey(name)) supplied.add(name);
    }

    /** Only actual nested invocations, including invalid arguments, request their authorized instructions. */
    void nested(String name) {
        if (documents.containsKey(name)) requested.add(name);
    }

    /** Reserve the complete user envelope and paired results first. Never truncate instructions mid-rule. */
    int modelWindow() {
        return modelWindow;
    }

    void fit(ConversationWindow fixed, int budget) {
        int tokens = budget - fixed.estimatedCost();
        int chars = QueryLimits.historyChars(modelWindow) - fixed.estimatedChars();
        included.clear();
        included.addAll(supplied);
        var priority = new LinkedHashSet<>(requested);
        priority.removeAll(supplied);
        for (var name : remembered) if (!described.contains(name)) priority.add(name);
        var blocks = new StringBuilder();
        for (var name : priority) {
            String block = documents.get(name);
            if (block == null || block.length() > chars) continue;
            int cost = ConversationWindow.estimateTokens(block);
            if (cost > tokens) continue;
            included.add(name);
            blocks.append(block);
            tokens -= cost;
            chars -= block.length();
        }
        instructions = blocks.toString();
    }

    String prompt(String base) {
        return instructions.isEmpty() ? base : base + instructions;
    }

    boolean attached(ToolCall call) {
        return readerAvailable && included.contains(target(call));
    }

    /** Commit only after the provider accepted the corresponding request. Compaction never sees a body. */
    void delivered() {
        if (!remembered.addAll(included)) return;
        try {
            files.saveActiveSkills(publicChat, GSON.toJson(remembered));
        } catch (IOException | RuntimeException unavailable) {
            LOG.warn("Agent could not save active skill names");
        }
    }
}
