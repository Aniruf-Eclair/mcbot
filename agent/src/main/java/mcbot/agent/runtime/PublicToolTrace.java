package mcbot.agent.runtime;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import lombok.Getter;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.runtime.domain.ToolExecutionResult;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.mcp.catalog.domain.ToolDefinition;
import org.slf4j.LoggerFactory;

/** Local program turns and subsequent replies log only operation metadata, never source or results. */
final class PublicToolTrace {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(PublicToolTrace.class);
    private static final Gson GSON = new GsonBuilder().serializeNulls().create();
    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,47}");
    private static final Pattern SECRET = Pattern.compile("(?i)^sk[-_]|api_?key|password|secret|bearer|token|private");
    private static final Pattern SECRET_FIELD = Pattern.compile("(?i)^(sk[-_].+|api_?key|password|secret|bearer|token|private)$");
    private static final int MAX_NAMES = 16;
    private static final int MAX_FIELD_CHARS = 8000;
    private final Consumer<String> log;
    private final String prefix;
    private final boolean privateTrace;
    @Getter private boolean allUnavailable = true;

    PublicToolTrace(ModelTurn turn, int number, List<ToolDefinition> tools, boolean privateTrace) {
        this(turn, number, tools, LOG::info, privateTrace);
    }

    PublicToolTrace(ModelTurn turn, int number, List<ToolDefinition> tools, Consumer<String> log) {
        this(turn, number, tools, log, false);
    }

    private PublicToolTrace(ModelTurn turn, int number, List<ToolDefinition> tools, Consumer<String> log,
                            boolean privateTrace) {
        this.log = log;
        prefix = "public_chat_tools request_id=" + requestId(turn.getRequestId()) + " turn=" + number;
        var calls = turn.getToolCalls();
        var requested = calls == null ? List.<ToolCall>of() : calls.stream().limit(MAX_NAMES).toList();
        var requestedNames = requested.stream()
                .map(call -> name(call == null ? null : call.getName())).toList();
        var available = tools.stream().limit(MAX_NAMES).map(tool -> name(tool.getName())).toList();
        this.privateTrace = privateTrace || PublicChatReplyParser.hasInternalOutput(turn.getText())
                || requested.stream().anyMatch(call -> call != null
                && call.getArguments() != null && call.getArguments().containsKey("source"));
        log.accept(prefix + " available=" + available + " requested=" + requestedNames
                + (this.privateTrace ? "" : " model_text=" + field(turn.getText())));
        if (this.privateTrace) return;
        for (var call : requested) {
            if (call == null) continue;
            log.accept(prefix + " tool_arguments requested=" + name(call.getName())
                    + " arguments=" + arguments(call.getArguments()));
        }
    }

    void record(String requested, ToolExecutionResult result) {
        var failure = result.getIssue();
        if (failure != PublicToolIssue.UNAVAILABLE) allUnavailable = false;
        log.accept(prefix + " requested=" + name(requested) + " resolved=" + name(result.getResolvedName())
                + " outcome=" + (failure == null ? "OK" : failure)
                + (privateTrace ? "" : " receipt=" + field(result.getText())));
    }

    void readSkill(boolean attached) {
        log.accept(prefix + " skill_attached=" + attached);
    }

    void stop(String reason) {
        log.accept(prefix + " stop=" + reason);
    }

    static String name(String text) {
        if (text == null) return "-";
        return NAME.matcher(text).matches() && !SECRET.matcher(text).find() ? text : "redacted";
    }

    static String requestId(String text) {
        return text != null && text.matches("[a-zA-Z0-9_-]{1,64}") && !SECRET.matcher(text).find() ? text : "-";
    }

    static String field(String text) {
        if (text == null || text.isEmpty()) return "(empty)";
        String single = text.replace('\r', ' ').replace('\n', ' ');
        if (SECRET_FIELD.matcher(single.strip()).matches()) return "redacted";
        if (single.length() > MAX_FIELD_CHARS) {
            return single.substring(0, MAX_FIELD_CHARS) + "…(truncated)";
        }
        return single;
    }

    private static String arguments(Map<String, Object> args) {
        if (args == null || args.isEmpty()) return "{}";
        return field(GSON.toJson(redactArgumentValues(args)));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> redactArgumentValues(Map<String, Object> args) {
        var out = new LinkedHashMap<String, Object>();
        for (var entry : args.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof Map<?, ?> nested) {
                out.put(entry.getKey(), redactArgumentValues((Map<String, Object>) nested));
            } else if (value instanceof String text && SECRET_FIELD.matcher(text.strip()).matches()) {
                out.put(entry.getKey(), "redacted");
            } else {
                out.put(entry.getKey(), value);
            }
        }
        return out;
    }
}