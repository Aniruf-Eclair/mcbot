package mcbot.mcp.http;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import mcbot.mcp.debug.McpDebug;
import mcbot.mcp.rpc.McpController;
import org.slf4j.LoggerFactory;

public final class BodyMcp implements AutoCloseable {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(BodyMcp.class);
    private final McpHttpServer http;

    public BodyMcp(McpDebug debug, McpController controller, int port, Path marker) throws IOException {
        http = listen(controller, port);
        try { debug.publish(marker, http.port()); }
        catch (IOException | RuntimeException e) { close(); throw e; }
        if (http.port() != port) {
            LOG.warn("Preferred MCP HTTP port {} is in use; listening on {}", port, http.port());
        }
        LOG.info("MCBot MCP listening at http://127.0.0.1:{}/mcp", http.port());
    }

    static McpHttpServer listen(McpController controller, int port) throws IOException {
        return new McpHttpServer(port, controller, Map.of("/mcp/status", controller::status));
    }

    @Override
    public void close() { http.close(); }
}
