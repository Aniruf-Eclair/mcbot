package mcbot.agent.integration.lua;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.agent.integration.chat.AgentChat;
import mcbot.agent.integration.workspace.AgentWorkspace;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.catalog.mapper.AgentCatalogMapper;
import mcbot.agent.runtime.enums.LuaOutcome;
import mcbot.lua.exception.LuaException;
import mcbot.lua.runtime.RestrictedLuaRunner;
import mcbot.agent.integration.lifecycle.AgentServerBootstrap;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.player.PlayerRef;
import mcbot.platform.api.server.ServerChatOutput;
import mcbot.platform.api.server.ServerEventListener;
import mcbot.platform.api.server.ServerEvents;
import mcbot.platform.api.server.event.PlayerJoined;
import mcbot.platform.api.server.event.PlayerLeft;
import mcbot.platform.api.server.event.PlayerPublicChat;
import mcbot.platform.api.server.event.ServerStopping;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class QueuedPublicChatLuaTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private final PlayerRef player = new PlayerRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));
    private final LinkedBlockingQueue<HttpExchange> requests = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<Runnable> serverThread = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<String> replies = new LinkedBlockingQueue<>();
    private ServerEventListener listener;
    private HttpServer model;
    private Path world;
    private AgentWorkspace workspace;

    @After public void close() {
        if (listener != null) listener.onServerEvent(new ServerStopping());
        if (model != null) model.stop(0);
    }

    @Test(timeout = 20000)
    public void realScriptsChooseOnlyMatchingMessagesAndReplayOnlyWhatWasSaid() throws Exception {
        install(new QueuedPublicChatLua());
        ask("计算", """
                <lua id="first">assert(2 + 2 == 4); return false</lua>
                <lua id="second">error('PRIVATE')</lua>
                <lua id="third">return )</lua>
                <message lua="first" on="success">运算成功</message>
                <message lua="second" on="failed">执行失败</message>
                <message lua="third" on="failed">语法错误</message>
                <message lua="third" on="success">不该发送</message>
                """);
        assertEquals("运算成功", deliver());
        assertEquals("执行失败", deliver());
        assertEquals("语法错误", deliver());

        var history = ask("继续", "<message>好的</message>").getAsJsonArray("messages");
        assertEquals("<message>运算成功</message>\n<message>执行失败</message>\n<message>语法错误</message>",
                history.get(history.size() - 2).getAsJsonObject().get("content").getAsString());
        assertEquals("好的", deliver());
        String transcript = Files.readString(world.resolve("context/transcript.jsonl"));
        assertFalse(transcript.contains("PRIVATE"));
        assertFalse(transcript.contains("<lua"));
        assertFalse(transcript.contains("不该发送"));
        assertTrue(requests.isEmpty() && serverThread.isEmpty() && replies.isEmpty());
    }

    @Test(timeout = 20000)
    public void cancellationSpeaksOnceButLeavingTheWorldSuppressesLateMessages() throws Exception {
        var blocked = new LinkedBlockingQueue<Boolean>();
        var runner = new RestrictedLuaRunner<CompletableFuture<LuaOutcome>>();
        var lua = new QueuedPublicChatLua((source, context, gate, trace) -> {
            if (source.contains("hold")) {
                blocked.add(true);
                new CountDownLatch(1).await(10, SECONDS);
            }
            return runner.run(source, context, gate, trace);
        });
        install(lua);
        String plan = """
                <message>准备好了</message>
                <lua id="work">return 'hold'</lua>
                <message lua="work" on="success">完成了</message>
                <message lua="work" on="interrupted">中断了</message>
                """;
        ask("开始", plan);
        take(blocked);
        var protection = workspace.host().contextProtection();
        var leases = protection.exportLeases();
        assertEquals(1, leases.size());
        String leaseId = leases.get(0).getLeaseId();
        assertFalse(lua.endedWork(leaseId));
        String eventId = JsonParser.parseString(Files.readAllLines(world.resolve("context/transcript.jsonl")).get(0))
                .getAsJsonObject().get("uuid").getAsString();
        assertEquals(java.util.Set.of(eventId), protection.aggregateMandatoryEventIds());
        assertEquals("准备好了", deliver());
        assertTrue(serverThread.isEmpty());
        lua.cancelAll();
        assertEquals("中断了", deliver());
        assertTrue(lua.endedWork(leaseId));
        assertFalse(lua.endedWork("lua:other-queue:1"));
        assertTrue(protection.aggregateMandatoryEventIds().isEmpty());
        var history = ask("再试", plan).getAsJsonArray("messages");
        assertEquals("<message>准备好了</message>\n<message>中断了</message>",
                history.get(history.size() - 2).getAsJsonObject().get("content").getAsString());
        take(blocked);
        var stale = take(serverThread);
        listener.onServerEvent(new PlayerLeft(player));
        stale.run();
        listener.onServerEvent(new PlayerJoined(player));
        ask("回来", """
                <lua id="again">local a=1</lua><message lua="again" on="success">重新开始</message>
                """);
        assertEquals("重新开始", deliver());
        listener.onServerEvent(new ServerStopping());
        assertNull(listener);
        assertThrows(LuaException.class, () -> lua.submitAll(List.of("return 1")));
        assertTrue(requests.isEmpty() && serverThread.isEmpty() && replies.isEmpty());
    }

    @Test(timeout = 10000)
    public void registrationPrecedesFastCompletionsAndInvalidBatchesNeverRun() throws Exception {
        var runs = new AtomicInteger();
        var runner = new RestrictedLuaRunner<CompletableFuture<LuaOutcome>>();
        try (var lua = new QueuedPublicChatLua((source, context, gate, trace) -> {
            runs.incrementAndGet();
            return runner.run(source, context, gate, trace);
        })) {
            assertThrows(LuaException.class, () -> lua.submitAll(List.of("return 1", " ")));
            for (int i = 0; i < 10; i++) {
                var receipts = lua.submitAll(List.of("return nil", "assert(false)", "return false"));
                assertEquals(3, receipts.size());
                assertEquals(LuaOutcome.SUCCESS, receipts.get(0).get(5, SECONDS));
                assertEquals(LuaOutcome.FAILED, receipts.get(1).get(5, SECONDS));
                assertEquals(LuaOutcome.SUCCESS, receipts.get(2).get(5, SECONDS));
            }
            assertEquals(30, runs.get());
        }
    }

    private void install(QueuedPublicChatLua lua) throws Exception {
        world = temporary.newFolder("world").toPath();
        var catalog = temporary.newFolder("catalog").toPath();
        model = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        model.createContext("/v1/chat/completions", requests::add);
        model.start();
        var url = "http://127.0.0.1:" + model.getAddress().getPort();
        var slot = AgentCatalogDocuments.slot("test-only", url, "stub", false, false);
        new AgentCatalogMapper(catalog).save(AgentCatalogDocuments.of(
                AgentProvider.OPENAI.id(), Map.of(AgentProvider.OPENAI, slot), false, false, 0L));
        var events = new ServerEvents() {
            @Override public void add(ServerEventListener added) {
                assertNull(listener);
                listener = added;
            }
            @Override public void remove(ServerEventListener removed) {
                assertSame(listener, removed);
                listener = null;
            }
        };
        var output = new ServerChatOutput() {
            @Override public void companion(String text) { replies.add(text); }
            @Override public void system(String text) { replies.add("system " + text); }
        };
        var bootstrap = new AgentServerBootstrap();
        bootstrap.install(events, () -> workspace = AgentWorkspace.openWorld(catalog, world, null),
                owner -> new AgentChat(owner, serverThread::add, output, null, null, lua));
        bootstrap.install(events, () -> { throw new AssertionError("duplicate world allocated a second queue"); },
                AgentChat::silent);
        listener.onServerEvent(new PlayerJoined(player));
    }

    private JsonObject ask(String question, String response) throws Exception {
        listener.onServerEvent(new PlayerPublicChat(player, "Alice", question));
        try (var request = take(requests)) {
            var body = JsonParser.parseString(new String(request.getRequestBody().readAllBytes(), UTF_8));
            var message = new JsonObject();
            message.addProperty("content", response);
            byte[] bytes = ("{\"choices\":[{\"message\":" + message + "}]}").getBytes(UTF_8);
            request.sendResponseHeaders(200, bytes.length);
            request.getResponseBody().write(bytes);
            return body.getAsJsonObject();
        }
    }

    private String deliver() throws InterruptedException {
        take(serverThread).run();
        return take(replies);
    }

    private static <T> T take(LinkedBlockingQueue<T> queue) throws InterruptedException {
        var value = queue.poll(5, SECONDS);
        assertNotNull(value);
        return value;
    }
}
