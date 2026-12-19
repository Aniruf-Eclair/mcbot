package mcbot.agent.provider;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

final class LocalHttpStub implements AutoCloseable {

    private final HttpServer server;
    private final String baseUrl;

    LocalHttpStub(String path, Function<HttpExchange, byte[]> handler) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(path, new Handler(handler));
        server.start();
        int port = server.getAddress().getPort();
        baseUrl = "http://127.0.0.1:" + port + path;
    }

    String baseUrl() {
        return baseUrl;
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private static final class Handler implements HttpHandler {
        private final Function<HttpExchange, byte[]> handler;

        private Handler(Function<HttpExchange, byte[]> handler) {
            this.handler = handler;
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            byte[] body = handler.apply(exchange);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
    }

    static final class CapturedRequest {
        final AtomicReference<String> body = new AtomicReference<>("");
        final AtomicReference<String> authorization = new AtomicReference<>("");
        final AtomicReference<String> xApiKey = new AtomicReference<>("");

        void record(HttpExchange exchange) {
            try {
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                xApiKey.set(exchange.getRequestHeaders().getFirst("x-api-key"));
                body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException ex) {
                throw new RuntimeException(ex);
            }
        }
    }
}