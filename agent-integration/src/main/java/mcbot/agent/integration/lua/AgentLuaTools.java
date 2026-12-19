package mcbot.agent.integration.lua;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.runtime.domain.ToolExecutionResult;
import mcbot.agent.runtime.port.QueryLocalTools;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.lua.exception.LuaException;
import mcbot.lua.model.LuaMethodCatalog;
import mcbot.lua.model.LuaModelQueue;
import mcbot.lua.registry.LuaToolRegistry;
import mcbot.lua.runtime.LuaMethodBindings;
import mcbot.mcp.catalog.ToolSelection;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.mcp.wire.ModJson;

/** Per-question Lua grants. Game calls re-enter the same checked public dispatch as direct tool calls. */
public final class AgentLuaTools implements QueryLocalTools {
    private static final Pattern JSON_FIELD = Pattern.compile("\\{\\s*\"[^\"]+\"\\s*:");
    private final List<String> sources = new ArrayList<>();
    private boolean used;
    private final LuaMethodCatalog methods;
    private final List<ToolDefinition> definitions;
    private final LuaModelQueue queue;

    public AgentLuaTools(ToolSelection selection, LuaToolRegistry registry, LuaModelQueue queue) {
        this.queue = queue;
        var grants = selection.getTools().stream().filter(tool -> switch (tool.getName()) {
            case "perception" -> tool.getCapability() == ToolCapability.PERCEPTION && tool.getContributionGroup() == Group.SENSE;
            case "move_to" -> tool.getCapability() == ToolCapability.MOVE_TO && tool.getContributionGroup() == Group.ACTION;
            default -> false;
        }).map(ToolDefinition::getName).collect(Collectors.toUnmodifiableSet());
        methods = new LuaMethodCatalog(registry, grants, selection.getRestrictions());
        definitions = methods.definitions();
    }

    @Override public List<ToolDefinition> definitions() {
        return definitions;
    }

    @Override public boolean containsPayload(String speech) {
        if (!used) return false;
        String text = speech.replaceAll("\\s+", " ");
        return JSON_FIELD.matcher(text).find() || sources.stream().anyMatch(text::contains);
    }

    @Override public int maxActions(String name) {
        return LuaMethodCatalog.EXECUTE.equals(name) ? LuaMethodBindings.MAX_CALLS : 0;
    }

    @InfoMethod({MethodTag.CAPABILITY, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override public ToolExecutionResult execute(@InfoParam(ParamTag.GOAL) ToolCall call,
            @InfoParam(ParamTag.DETAIL) String playerText, Function<ToolCall, ToolExecutionResult> invoke) {
        String name = call.getName();
        if (!handles(call)) return failed(name, PublicToolIssue.UNAVAILABLE, "Unavailable Lua tool");
        used = true;
        var arguments = call.getArguments() == null ? Map.<String, Object>of() : call.getArguments();
        try {
            if (LuaMethodCatalog.API.equals(name)) {
                return new ToolExecutionResult(name, methods.describe(arguments).toString(), null);
            }
            if (arguments.size() != 1 || !(arguments.get("source") instanceof String source)
                    || source.isBlank() || playerText.contains(source.strip())) {
                return failed(name, PublicToolIssue.INVALID_ARGUMENTS, "Expected only original Lua source");
            }
            sources.add(source.strip().replaceAll("\\s+", " "));
            var bindings = methods.bind((method, fields) -> {
                var action = new ToolCall();
                action.setName(method);
                action.setArguments(ModJson.toMap(fields));
                return checkedReceipt(invoke.apply(action));
            });
            var future = queue.submit(source, bindings);
            // Only the query worker waits. A timeout or a cancelled question revokes this exact script.
            try {
                var result = future.get(QueryLimits.PUBLIC_SCRIPT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                if ("completed".equals(result.status())) {
                    var output = new JsonObject();
                    output.addProperty("status", result.status());
                    output.add("result", result.result());
                    return new ToolExecutionResult(name, output.toString(), null);
                }
                if ("failed".equals(result.status())) return failed(name, PublicToolIssue.FAILED, result.error());
                return failed(name, PublicToolIssue.INTERRUPTED, "Lua program stopped");
            } finally {
                future.cancel(false);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return failed(name, PublicToolIssue.INTERRUPTED, "Lua program stopped");
        } catch (TimeoutException expired) {
            return failed(name, PublicToolIssue.TIMEOUT, "Lua timeout. Check previous actions before retrying");
        } catch (LuaException invalid) {
            return failed(name, PublicToolIssue.INVALID_ARGUMENTS, invalid.getMessage());
        } catch (ExecutionException | RuntimeException failure) {
            return failed(name, PublicToolIssue.FAILED, "Lua execution unavailable");
        }
    }

    @InfoMethod({MethodTag.CAPABILITY, MethodTag.OUTCOME})
    private static JsonElement checkedReceipt(@InfoParam(ParamTag.RESULT) ToolExecutionResult result) {
        // A verified negative movement receipt still describes real progress. Transport errors carry no data.
        if (result.getIssue() != null && result.getMovement() == null) {
            throw LuaException.invalidState(result.getIssue().name());
        }
        if (result.getText().length() > 262_144) throw LuaException.invalidState("Lua receipt too large");
        return JsonParser.parseString(result.getText());
    }

    private static ToolExecutionResult failed(String name, PublicToolIssue issue, String reason) {
        var output = new JsonObject();
        output.addProperty("status", "failed");
        output.addProperty("error", reason.substring(0, Math.min(512, reason.length())));
        return new ToolExecutionResult(name, output.toString(), issue);
    }
}
