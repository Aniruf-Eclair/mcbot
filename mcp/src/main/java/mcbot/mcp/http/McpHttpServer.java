package mcbot.mcp.http;

import com.google.gson.JsonObject;
import java.util.Map;
import java.util.function.Supplier;
import mcbot.common.http.LoopbackHttpServer;
import mcbot.mcp.rpc.McpRpcHandler;

/** Serves MCP and diagnostic HTTP routes on the loopback interface. */
public final class McpHttpServer implements AutoCloseable {
    private final LoopbackHttpServer http;

    /** Starts the MCP server and serves the supplied exact GET routes under /mcp. */
    public McpHttpServer(int port, McpRpcHandler rpc, Map<String, Supplier<JsonObject>> getRoutes) {
        http = new LoopbackHttpServer(port, McpHttpHandler.PATH, new McpHttpHandler(rpc, getRoutes));
    }

    public int port() { return http.port(); }

    @Override
    public void close() { http.close(); }
}
