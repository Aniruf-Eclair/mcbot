package mcbot.common.http;

import com.sun.net.httpserver.Filter;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Owns a loopback HTTP listener and the workers serving its context. */
public final class LoopbackHttpServer implements AutoCloseable {
    private static final String LOOPBACK = "127.0.0.1";
    private static final int MAX_PORT = 65_535;
    private static final int MAX_BIND_ATTEMPTS = 128;

    private final HttpServer http;
    private final ExecutorService workers;
    private final int port;
    private boolean closed;

    /** Starts the context with the loopback policy first, followed by any supplied filters. */
    public LoopbackHttpServer(int port, String contextPath, HttpHandler handler, Filter... filters) {
        workers = Executors.newFixedThreadPool(3);
        BindAttempt bound;
        try {
            bound = bindWithRetry(port);
        } catch (HttpException | Error failure) {
            workers.shutdownNow();
            throw failure;
        } catch (RuntimeException failure) {
            workers.shutdownNow();
            throw HttpException.startFailed(port, failure);
        }
        http = bound.http();
        this.port = bound.port();
        try {
            var context = http.createContext(contextPath, handler);
            context.getFilters().add(new LocalRequestFilter());
            context.getFilters().addAll(List.of(filters));
            http.setExecutor(workers);
            http.start();
        } catch (HttpException | Error failure) {
            closeAfterFailedStart(failure);
            throw failure;
        } catch (RuntimeException failure) {
            closeAfterFailedStart(failure);
            throw HttpException.startFailed(this.port, failure);
        }
    }

    public int port() { return port; }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        try {
            http.stop(0);
        } finally {
            workers.shutdownNow();
        }
    }

    private static BindAttempt bindWithRetry(int requestedPort) {
        Throwable lastInUse = null;
        for (int attempt = 0; attempt < MAX_BIND_ATTEMPTS; attempt++) {
            int tryPort = requestedPort + attempt;
            if (tryPort > MAX_PORT) break;
            HttpServer server = createServer(tryPort);
            try {
                return new BindAttempt(server, tryBind(server, tryPort));
            } catch (IOException | RuntimeException cause) {
                discardServer(server);
                if (isAddressInUse(cause)) {
                    lastInUse = cause;
                    continue;
                }
                throw HttpException.bindFailed(tryPort, cause);
            }
        }
        throw HttpException.bindFailed(
                requestedPort,
                lastInUse != null ? lastInUse : new IOException("No free loopback port in retry range"));
    }

    private static HttpServer createServer(int port) {
        try {
            return HttpServer.create();
        } catch (IOException | RuntimeException cause) {
            throw HttpException.startFailed(port, cause);
        }
    }

    private static int tryBind(HttpServer http, int requestedPort) throws IOException {
        http.bind(new InetSocketAddress(LOOPBACK, requestedPort), 8);
        return http.getAddress().getPort();
    }

    private static boolean isAddressInUse(Throwable failure) {
        for (Throwable cursor = failure; cursor != null; cursor = cursor.getCause()) {
            if (cursor instanceof BindException) return true;
        }
        return false;
    }

    private static void discardServer(HttpServer server) {
        try {
            server.stop(0);
        } catch (RuntimeException ignored) {
            // Unstarted or partially bound listener; best-effort cleanup before retry.
        }
    }

    private void closeAfterFailedStart(Throwable failure) {
        try {
            close();
        } catch (RuntimeException | Error cleanup) {
            failure.addSuppressed(cleanup);
        }
    }

    private record BindAttempt(HttpServer http, int port) {}

    private static final class LocalRequestFilter extends Filter {
        @Override
        public String description() { return "Require the loopback host and origin"; }

        @Override
        public void doFilter(HttpExchange exchange, Chain chain) throws IOException {
            try (exchange) {
                var headers = exchange.getRequestHeaders();
                String origin = headers.getFirst("Origin");
                String local = LOOPBACK + ":" + exchange.getLocalAddress().getPort();
                if (!local.equals(headers.getFirst("Host")) || origin != null && !origin.equals("http://" + local)) {
                    exchange.sendResponseHeaders(HttpStatus.FORBIDDEN.code(), -1);
                    return;
                }
                chain.doFilter(exchange);
            }
        }
    }
}