package mcbot.mcp.wire;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import mcbot.mcp.annotation.McpTool;
import mcbot.common.exception.McbotException;

public record McpToolError(String code, String message) {
    public static McpToolError from(McpTool.ResultFormat format, Exception error) {
        var cause = error instanceof ExecutionException execution && execution.getCause() != null ? execution.getCause() : error;
        if (cause instanceof McbotException typed) return new McpToolError(typed.getCode(), typed.getMessage());
        if (cause instanceof TimeoutException) return format == McpTool.ResultFormat.PNG
                ? new McpToolError("mcp.capture_timeout", "Rendering client timed out")
                : new McpToolError("mcp.server_tick_timeout", "Server tick unavailable; check history before retrying");
        if (cause instanceof InterruptedException) return new McpToolError("mcp.interrupted", "Tool interrupted; check history before retrying");
        if (cause instanceof IOException) return new McpToolError("mcp.io_error", "Tool could not read or write its data");
        return new McpToolError("mcp.internal_error", "Internal tool error");
    }

    public void write(JsonObject result, JsonObject item) {
        var detail = new JsonObject();
        detail.addProperty("code", code);
        var meta = new JsonObject();
        meta.add("mcbot/error", detail);
        result.add("_meta", meta);
        result.addProperty("isError", true);
        item.addProperty("text", message);
    }
}
