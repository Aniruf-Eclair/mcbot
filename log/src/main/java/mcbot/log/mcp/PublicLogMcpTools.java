package mcbot.log.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Set;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.log.broadcast.PublicLogLineFormat;
import mcbot.log.broadcast.PublicLogPorts;
import mcbot.log.broadcast.PublicLogSettings;
import mcbot.mcp.rpc.McpController;
import mcbot.mcp.rpc.McpRpcHandler.ToolReply;
import mcbot.platform.console.Console;
import mcbot.platform.console.domain.ConsoleMessageParam;

/** Decorates {@link McpController.Tools} to emit optional public log lines per tool call. */
public final class PublicLogMcpTools implements McpController.Tools {
    private static final Set<String> SKIP_TOOLS = Set.of("changes");

    private final McpController.Tools delegate;

    private PublicLogMcpTools(McpController.Tools delegate) {
        this.delegate = delegate;
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    public static McpController.Tools wrap(McpController.Tools delegate) {
        return new PublicLogMcpTools(delegate);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    @Override
    public JsonArray catalog() {
        return delegate.catalog();
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    @Override
    public ToolReply call(@InfoParam(ParamTag.GOAL) JsonObject params,
            @InfoParam(ParamTag.NAME) String name, @InfoParam(ParamTag.IDENTITY) JsonElement id) {
        ToolReply reply = delegate.call(params, name, id);
        if (SKIP_TOOLS.contains(name)) {
            return reply;
        }
        boolean failed = isError(reply);
        if (!PublicLogSettings.shouldEmitToolCallLine(failed)) {
            return reply;
        }
        String line = failed ? PublicLogLineFormat.failureLine(name, failureReason(reply)) : PublicLogLineFormat.successLine(name);
        PublicLogPorts.submit(() -> emit(failed, line));
        return reply;
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    private static void emit(boolean failed, @InfoParam(ParamTag.DETAIL) String line) {
        var param = new ConsoleMessageParam(line);
        if (failed) {
            Console.error(param);
        } else {
            Console.log(param);
        }
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.STATE})
    private static boolean isError(@InfoParam(ParamTag.RESULT) ToolReply reply) {
        JsonObject result = reply.result();
        return result != null && result.has("isError") && result.get("isError").getAsBoolean();
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.OUTCOME})
    private static String failureReason(@InfoParam(ParamTag.RESULT) ToolReply reply) {
        JsonObject result = reply.result();
        if (result == null || !result.has("content")) {
            return "";
        }
        JsonElement content = result.get("content");
        if (!(content instanceof JsonArray array) || array.isEmpty()) {
            return "";
        }
        JsonElement first = array.get(0);
        if (first instanceof JsonObject item && item.has("text") && item.get("text").isJsonPrimitive()) {
            return item.get("text").getAsString();
        }
        return "";
    }
}