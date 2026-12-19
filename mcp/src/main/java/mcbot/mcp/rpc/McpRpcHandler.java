package mcbot.mcp.rpc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import mcbot.common.compat.ToolJson;
import mcbot.mcp.exception.McpException;

/** Dispatches MCP JSON-RPC requests while the host owns client state and tool execution. */
public abstract class McpRpcHandler {
    public record Reply(String initializedSession, JsonObject body, Runnable onDeliveryFailure) {}

    public record ToolReply(JsonObject result, Runnable onDeliveryFailure) {}

    private static final String VERSION = "2025-03-26";
    private final String serverName;
    private final String serverVersion;
    private final JsonObject experimentalCapabilities;

    protected McpRpcHandler(String serverName, String serverVersion, JsonObject experimentalCapabilities) {
        this.serverName = serverName;
        this.serverVersion = serverVersion;
        this.experimentalCapabilities = experimentalCapabilities.deepCopy();
    }

    protected abstract String initializeSession(String clientName, String clientVersion);

    public abstract boolean isSessionActive(String session);

    public abstract void observeRequest(String session, String method, String tool);

    protected abstract JsonArray listTools();

    protected abstract ToolReply callTool(String session, String name, JsonObject params, JsonElement id);

    /** Returns true for a handled method, optionally writing a result or error into the response. */
    protected boolean dispatchExtension(String session, String method, JsonObject request, JsonObject response) {
        return false;
    }

    /** Returns null for a notification, which has no JSON-RPC response. */
    public final Reply receive(String session, String input) {
        var response = new JsonObject();
        response.addProperty("jsonrpc", "2.0");
        response.add("id", JsonNull.INSTANCE);
        try {
            var request = ToolJson.readObject(input, McpException::invalidArgument);
            if (!"2.0".equals(request.get("jsonrpc").getAsString())) throw new IllegalArgumentException("Invalid request");
            String method = request.get("method").getAsString();
            if (!request.has("id")) {
                observeRequest(session, method, null);
                return null;
            }
            response.add("id", request.get("id"));
            return dispatchRpc(session, request, method, response);
        } catch (RuntimeException invalid) {
            onInvalidRpc(invalid);
            String detail = invalid.getMessage();
            error(response, -32600, detail == null || detail.isBlank() ? "Invalid request" : detail);
            return new Reply(null, response, null);
        }
    }

    /** Host can log the parse/dispatch failure; default keeps the shared MCP module free of a logger. */
    protected void onInvalidRpc(RuntimeException invalid) {}

    private Reply dispatchRpc(String session, JsonObject request, String method, JsonObject response) {
        var result = new JsonObject();
        String initializedSession = null;
        Runnable onDeliveryFailure = null;
        switch (method) {
            case "initialize" -> initializedSession = initialize(request.getAsJsonObject("params"), result);
            case "ping" -> {}
            case "tools/list" -> result.add("tools", listTools());
            case "tools/call" -> {
                var params = request.getAsJsonObject("params");
                String name = params.get("name").getAsString();
                var toolReply = callTool(session, name, params, response.get("id"));
                result = toolReply.result();
                onDeliveryFailure = toolReply.onDeliveryFailure();
            }
            default -> {
                if (!dispatchExtension(session, method, request, response)) error(response, -32601, "Unknown method");
            }
        }
        if (!method.equals("initialize") && !method.equals("tools/call")) observeRequest(session, method, null);
        if (!response.has("error") && !response.has("result")) response.add("result", result);
        return new Reply(initializedSession, response, onDeliveryFailure);
    }

    private String initialize(JsonObject params, JsonObject result) {
        JsonObject info = params == null || !params.has("clientInfo") || !params.get("clientInfo").isJsonObject()
                ? null : params.getAsJsonObject("clientInfo");
        String clientName = info != null && info.has("name") && info.get("name").isJsonPrimitive()
                ? info.get("name").getAsString() : null;
        String clientVersion = info != null && info.has("version") && info.get("version").isJsonPrimitive()
                ? info.get("version").getAsString() : null;
        String session = initializeSession(clientName, clientVersion);
        result.addProperty("protocolVersion", VERSION);
        var capabilities = new JsonObject();
        capabilities.add("tools", new JsonObject());
        if (experimentalCapabilities.size() > 0) capabilities.add("experimental", experimentalCapabilities.deepCopy());
        result.add("capabilities", capabilities);
        var serverInfo = new JsonObject();
        serverInfo.addProperty("name", serverName);
        serverInfo.addProperty("version", serverVersion);
        result.add("serverInfo", serverInfo);
        return session;
    }

    protected static void error(JsonObject response, int code, String message) {
        var error = new JsonObject();
        error.addProperty("code", code);
        error.addProperty("message", message);
        response.add("error", error);
    }
}
