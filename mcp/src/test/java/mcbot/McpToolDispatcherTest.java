package mcbot;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import mcbot.mcp.annotation.Skill;
import mcbot.mcp.annotation.McpTool;
import mcbot.common.tool.ToolThread;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.mcp.registry.McpToolRegistry;
import mcbot.mcp.wire.ModJson;
import org.junit.Test;

import static org.junit.Assert.*;

public class McpToolDispatcherTest {
    // Keep the real timed get, using a 1 ms window and deterministic progress at each expiry.
    private static final long SHORT_EXTRA_WAIT_MS = 1 - 5000;

    private static final class Tools {
        Supplier<CompletableFuture<?>> pending;

        @McpTool(description = "Task that returns a ticket")
        CompletableFuture<?> awaitTask() { return pending.get(); }

        @McpTool(resultFormat = McpTool.ResultFormat.PNG)
        @Skill
        CompletableFuture<byte[]> preview() {
            return CompletableFuture.completedFuture(new byte[]{1, 2, 3});
        }

        @McpTool(thread = ToolThread.WORKER, resultFormat = McpTool.ResultFormat.PNG)
        @Skill
        byte[] workerPreview() { return new byte[]{1, 2, 3}; }

        @McpTool(resultFormat = McpTool.ResultFormat.PNG)
        @Skill
        CompletableFuture<byte[]> unavailablePreview() {
            return CompletableFuture.failedFuture(new TimeoutException());
        }
    }

    @Test public void declaredImageFormatControlsImmediateReplies() {
        var session = new Session();
        var dispatcher = dispatcher(session);
        var image = call(dispatcher, "preview", "{}").getAsJsonArray("content").get(0).getAsJsonObject();
        assertEquals("image", image.get("type").getAsString());
        assertEquals("image/png", image.get("mimeType").getAsString());
        assertEquals("AQID", image.get("data").getAsString());
        assertEquals(image, call(dispatcher, "worker_preview", "{}").getAsJsonArray("content").get(0));
        assertEquals("mcp.capture_timeout", call(dispatcher, "unavailable_preview", "{}")
                .getAsJsonObject("_meta").getAsJsonObject("mcbot/error").get("code").getAsString());
    }

    @Test public void unknownToolReturnsError() {
        var dispatcher = dispatcher(new Session());
        var unknown = call(dispatcher, "unknown_tool", "{}");
        assertTrue(unknown.get("isError").getAsBoolean());
    }

    @Test public void tickTimeoutCancelsTheReturnedTicket() {
        var tools = new Tools();
        var ticket = new CompletableFuture<>() {
            @Override public Object get(long timeout, TimeUnit unit) throws TimeoutException {
                assertEquals(5000, unit.toMillis(timeout));
                throw new TimeoutException();
            }
        };
        tools.pending = () -> ticket;
        try (var dispatcher = dispatcher(new Session(), tools)) {
            var result = call(dispatcher, "await_task", "{}");
            assertEquals("mcp.server_tick_timeout", result.getAsJsonObject("_meta")
                    .getAsJsonObject("mcbot/error").get("code").getAsString());
            assertTrue(ticket.isCancelled());
        }
    }

    @Test(timeout = 3000) public void progressRenewsTheSameTicketAcrossMultipleWaits() {
        var tools = new Tools();
        var progress = new LongSupplier() {
            int reads;
            final McpTool.ResultFuture<String> ticket = new McpTool.ResultFuture<>(SHORT_EXTRA_WAIT_MS, this);
            @Override public long getAsLong() {
                if (++reads == 3) ticket.complete("finished");
                return reads - 1;
            }
        };
        tools.pending = () -> progress.ticket;
        try (var dispatcher = dispatcher(new Session(), tools)) {
            var result = call(dispatcher, "await_task", "{}");
            assertEquals(new JsonPrimitive("finished"), JsonParser.parseString(result.getAsJsonArray("content")
                    .get(0).getAsJsonObject().get("text").getAsString()));
            assertEquals(3, progress.reads);
            assertFalse(progress.ticket.isCancelled());
        }
    }

    @Test(timeout = 3000) public void absentUnchangedOrRegressingMarkersCancelWithoutAnotherWindow() {
        var tools = new Tools();
        try (var dispatcher = dispatcher(new Session(), tools)) {
            for (var sequence : List.of(List.<Long>of(), List.of(0L, 0L), List.of(9L, 9L),
                    List.of(0L, 7L, 7L), List.of(0L, 7L, 6L))) {
                var markers = new ArrayDeque<>(sequence);
                var ticket = sequence.isEmpty() ? new McpTool.ResultFuture<String>(SHORT_EXTRA_WAIT_MS)
                        : new McpTool.ResultFuture<String>(SHORT_EXTRA_WAIT_MS, markers::remove);
                tools.pending = () -> ticket;
                var result = call(dispatcher, "await_task", "{}");
                assertEquals("mcp.server_tick_timeout", result.getAsJsonObject("_meta")
                        .getAsJsonObject("mcbot/error").get("code").getAsString());
                assertTrue(markers.isEmpty());
                assertTrue(ticket.isCancelled());
                assertFalse(ticket.complete("late"));
            }
        }
    }

    @Test(timeout = 3000) public void interruptDuringRenewedWaitStillCancelsTheTicket() {
        var tools = new Tools();
        var ticket = new McpTool.ResultFuture<String>(SHORT_EXTRA_WAIT_MS, new LongSupplier() {
            int reads;
            @Override public long getAsLong() {
                if (++reads == 2) Thread.currentThread().interrupt();
                return reads - 1;
            }
        });
        tools.pending = () -> ticket;
        try (var dispatcher = dispatcher(new Session(), tools)) {
            var result = call(dispatcher, "await_task", "{}");
            assertTrue(Thread.interrupted());
            assertEquals("mcp.interrupted", result.getAsJsonObject("_meta")
                    .getAsJsonObject("mcbot/error").get("code").getAsString());
            assertTrue(ticket.isCancelled());
        }
    }

    @Test(timeout = 10000) public void interruptDuringInvocationCancelsEvenALateTicket() throws Exception {
        var caller = Thread.currentThread();
        var tools = new Tools();
        var ticket = new McpTool.ResultFuture<String>(100);
        var release = new CompletableFuture<Void>();
        var cancelled = new CompletableFuture<Boolean>();
        ticket.whenComplete((value, error) -> cancelled.complete(ticket.isCancelled()));
        tools.pending = () -> {
            caller.interrupt();
            release.join(); // The outer submission is cancelled before the tick hands back its result.
            return ticket;
        };
        var session = new Session() {
            @Override public <T> CompletableFuture<T> submit(Supplier<T> operation) {
                return CompletableFuture.supplyAsync(operation);
            }
        };
        try (var dispatcher = dispatcher(session, tools)) {
            try {
                var result = call(dispatcher, "await_task", "{}");
                assertTrue(Thread.interrupted());
                assertEquals("mcp.interrupted", result.getAsJsonObject("_meta")
                        .getAsJsonObject("mcbot/error").get("code").getAsString());
            } finally {
                release.complete(null);
            }
            assertTrue(cancelled.get(2, TimeUnit.SECONDS));
        }
    }

    private static McpToolDispatcher dispatcher(McpToolDispatcher.Session session) {
        return dispatcher(session, new Tools());
    }

    private static McpToolDispatcher dispatcher(McpToolDispatcher.Session session, Tools tools) {
        var registry = new McpToolRegistry(List.of(List.of(Tools.class)), type -> tools,
                (entry, args) -> entry.invoke(args, ModJson.toMap(args)), McpToolRegistry.Bindings.NONE,
                McpToolDispatcherTest.class.getClassLoader());
        return new McpToolDispatcher(registry, session);
    }

    private static JsonObject call(McpToolDispatcher dispatcher, String name, String params) {
        return dispatcher.call(JsonParser.parseString(params).getAsJsonObject(), name, new JsonPrimitive(1)).result();
    }

    private static class Session implements McpToolDispatcher.Session {
        @Override public <T> CompletableFuture<T> submit(Supplier<T> operation) {
            try { return CompletableFuture.completedFuture(operation.get()); }
            catch (RuntimeException error) { return CompletableFuture.failedFuture(error); }
        }
        @Override public Executor worker() { return Runnable::run; }
    }
}
