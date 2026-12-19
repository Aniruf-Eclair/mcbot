package mcbot.mcp.http;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.function.Supplier;
import mcbot.common.http.HttpStatus;
import mcbot.mcp.rpc.McpRpcHandler;

public final class McpHttpHandler implements HttpHandler {
    static final String PATH = "/mcp";
    private static final int MAX_REQUEST_BYTES = 1024 * 1024;
    private static final String SESSION_HEADER = "Mcp-Session-Id";
    private final McpRpcHandler rpc;
    private final Map<String, Supplier<JsonObject>> getRoutes;

    public McpHttpHandler(McpRpcHandler rpc, Map<String, Supplier<JsonObject>> getRoutes) {
        this.rpc = rpc;
        this.getRoutes = Map.copyOf(getRoutes);
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        if (method.equals("GET")) {
            var route = getRoutes.get(path);
            if (route != null) {
                sendJson(exchange, route.get());
                return;
            }
        }
        if (!path.equals(PATH)) {
            exchange.sendResponseHeaders(HttpStatus.NOT_FOUND.code(), -1);
            return;
        }
        String session = exchange.getRequestHeaders().getFirst(SESSION_HEADER);
        if (session != null && !rpc.isSessionActive(session)) {
            exchange.sendResponseHeaders(HttpStatus.NOT_FOUND.code(), -1);
            return;
        }
        if (method.equals("DELETE") && session != null) {
            rpc.observeRequest(session, "DELETE", null);
            exchange.sendResponseHeaders(HttpStatus.NO_CONTENT.code(), -1);
            return;
        }
        if (!method.equals("POST")) {
            exchange.sendResponseHeaders(HttpStatus.METHOD_NOT_ALLOWED.code(), -1);
            return;
        }
        receiveRpc(exchange, session);
    }

    private void receiveRpc(HttpExchange exchange, String session) throws IOException {
        byte[] input = exchange.getRequestBody().readNBytes(MAX_REQUEST_BYTES + 1);
        if (input.length > MAX_REQUEST_BYTES) {
            exchange.sendResponseHeaders(HttpStatus.CONTENT_TOO_LARGE.code(), -1);
            return;
        }
        var reply = rpc.receive(session, new String(input, StandardCharsets.UTF_8));
        if (reply == null) {
            exchange.sendResponseHeaders(HttpStatus.ACCEPTED.code(), -1);
            return;
        }
        if (reply.initializedSession() != null) {
            exchange.getResponseHeaders().set(SESSION_HEADER, reply.initializedSession());
        }
        boolean delivered = false;
        try {
            sendJson(exchange, reply.body());
            delivered = true;
        } finally {
            if (!delivered && reply.onDeliveryFailure() != null) reply.onDeliveryFailure().run();
        }
    }

    private static void sendJson(HttpExchange exchange, JsonObject response) throws IOException {
        byte[] bytes = response.toString().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(HttpStatus.OK.code(), bytes.length);
        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
