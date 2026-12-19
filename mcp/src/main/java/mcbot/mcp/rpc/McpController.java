package mcbot.mcp.rpc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import mcbot.common.exception.McbotExceptions;
import mcbot.mcp.debug.McpDebug;
import mcbot.mcp.http.BodyMcp;
import mcbot.mcp.wire.ModJson;
import org.slf4j.LoggerFactory;

public final class McpController extends McpRpcHandler {
    public interface Tools {
        JsonArray catalog();
        ToolReply call(JsonObject params, String name, JsonElement id);
    }

    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(BodyMcp.class);
    private final McpDebug debug;
    private final Tools tools;

    public McpController(McpDebug debug, Tools tools) {
        super("mcbot", "0.1.0", experimentalCapabilities());
        this.debug = debug;
        this.tools = tools;
    }

    private static JsonObject experimentalCapabilities() {
        return new JsonObject();
    }

    public JsonObject status() { return ModJson.toTree(debug.status()).getAsJsonObject(); }

    @Override
    protected String initializeSession(String clientName, String clientVersion) {
        String session = debug.initialize(clientName, clientVersion);
        LOG.info("MCBot MCP client initialized");
        return session;
    }

    @Override
    public boolean isSessionActive(String session) { return debug.active(session); }

    @Override
    public void observeRequest(String session, String method, String tool) { debug.seen(session, method, tool); }

    @Override
    protected JsonArray listTools() { return tools.catalog(); }

    @Override
    protected ToolReply callTool(String session, String name, JsonObject params, JsonElement id) {
        debug.seen(session, "tools/call", name);
        return tools.call(params, name, id);
    }

    @Override
    protected void onInvalidRpc(RuntimeException invalid) {
        McbotExceptions.log(LOG, "Invalid MCP request", invalid);
    }
}