package mcbot.agent.provider;

import mcbot.agent.AgentTest;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.agent.AgentHost;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.runtime.AgentPublicChat;
import mcbot.agent.runtime.domain.QueryTools;
import mcbot.agent.runtime.enums.LuaOutcome;
import mcbot.agent.runtime.port.PublicChatLua;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class PublicChatLuaTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private static final String PLAN = """
            <message>开始验证</message>
            <lua id="a">assert(3 < 5)</lua>
            <message lua="a" on="success">结果正确</message>
            <message lua="a" on="interrupted">被打断了</message>
            <message lua="a" on="failed">验证失败</message>
            """;
    private final FakeLua lua = new FakeLua();
    private final LinkedBlockingQueue<String> responses = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<JsonObject> requests = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<String> replies = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<String> notices = new LinkedBlockingQueue<>();
    private LocalHttpStub provider;
    private AgentHost host;
    private AgentPublicChat chat;

    private void open(Executor server, PublicChatLua port) throws Exception {
        provider = new LocalHttpStub("/", exchange -> {
            var request = new LocalHttpStub.CapturedRequest();
            request.record(exchange);
            requests.add(JsonParser.parseString(request.body.get()).getAsJsonObject());
            var message = new JsonObject();
            message.addProperty("content", responses.remove());
            return ("{\"choices\":[{\"message\":" + message + "}]}").getBytes(UTF_8);
        });
        host = AgentHost.open(temporary.newFolder().toPath(), temporary.newFolder().toPath());
        host.catalog().save(AgentCatalogDocuments.of("ds",
                Map.of(AgentProvider.DS, AgentCatalogDocuments.slot("fixture", provider.baseUrl(), "model", false, false)),
                false, false, 0L));
        chat = new AgentPublicChat(host, server, replies::add, notices::add, policy -> new QueryTools(null, null), port);
    }

    @After public void close() {
        if (chat != null) chat.close();
        if (host != null) host.close();
        if (provider != null) provider.close();
    }

    private JsonObject ask(String line, String response) throws InterruptedException {
        responses.add(response);
        chat.submit("Alice", line);
        return take(requests);
    }

    @Test public void eachOutcomeSpeaksOnceAndReplaysOnlyTheDeliveredLines() throws Exception {
        open(Runnable::run, lua);
        for (var outcome : LuaOutcome.values()) {
            var request = ask("验证一下", PLAN);
            String system = request.getAsJsonArray("messages").get(0).getAsJsonObject().get("content").getAsString();
            assertTrue(system.contains("受限 Lua"));
            var completion = take(lua.batches).get(0);
            assertEquals(List.of("assert(3 < 5)"), take(lua.sources));
            assertEquals("开始验证", take(replies));
            assertTrue(replies.isEmpty() && notices.isEmpty() && requests.isEmpty());
            assertTrue(completion.complete(outcome));
            assertFalse(completion.complete(LuaOutcome.SUCCESS));
            String expected = switch (outcome) {
                case SUCCESS -> "结果正确";
                case INTERRUPTED -> "被打断了";
                case FAILED -> "验证失败";
            };
            assertEquals(expected, take(replies));
            var rows = ask("继续", "<message>好</message>").getAsJsonArray("messages");
            var previous = JsonParser.parseString(rows.get(rows.size() - 3).getAsJsonObject()
                    .get("content").getAsString()).getAsJsonObject();
            var actions = previous.getAsJsonArray("actions");
            assertEquals(1, actions.size());
            assertEquals("lua", actions.get(0).getAsJsonObject().get("tool").getAsString());
            assertEquals(outcome.name(), actions.get(0).getAsJsonObject().get("status").getAsString());
            assertFalse(previous.toString().contains("assert("));
            assertEquals("<message>开始验证</message>\n<message>" + expected + "</message>",
                    rows.get(rows.size() - 2).getAsJsonObject().get("content").getAsString());
            assertEquals("好", take(replies));
            var history = host.workspace().transcript().load();
            assertEquals("开始验证\n" + expected, history.get(history.size() - 3).getContent().get(0).getText());
            assertTrue(replies.isEmpty() && notices.isEmpty() && requests.isEmpty());
        }
    }

    @Test public void scriptIdsRemainIndependentAndMissingBranchesUseOnlySafeNotices() throws Exception {
        open(Runnable::run, lua);
        ask("算一算", """
                <lua id="a">return false</lua><lua id="b">error("PRIVATE")</lua>
                <message lua="a" on="success">第一句</message>
                <message lua="a" on="success">第二句</message>
                <message lua="b" on="success">不应发送</message>
                """);
        var futures = take(lua.batches);
        assertEquals(2, futures.size());
        assertTrue(replies.isEmpty());
        futures.get(0).complete(LuaOutcome.SUCCESS);
        assertEquals("第一句", take(replies));
        assertEquals("第二句", take(replies));
        assertTrue(notices.isEmpty());
        futures.get(1).complete(LuaOutcome.FAILED);
        assertEquals("脚本执行失败。", take(notices));
        var rows = ask("下一轮", "<lua id=\"a\">return nil</lua>").getAsJsonArray("messages");
        assertEquals("<message>第一句</message>\n<message>第二句</message>",
                rows.get(2).getAsJsonObject().get("content").getAsString());
        take(lua.batches).get(0).complete(LuaOutcome.INTERRUPTED);
        assertEquals("脚本执行被中断。", take(notices));
        var next = ask("再算一次", PLAN).getAsJsonArray("messages");
        var action = JsonParser.parseString(next.get(3).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
        assertEquals("history_actions", action.get("kind").getAsString());
        assertFalse(action.has("text"));
        assertEquals("INTERRUPTED", action.getAsJsonArray("actions").get(0).getAsJsonObject().get("status").getAsString());
        var failure = take(lua.batches).get(0);
        assertEquals("开始验证", take(replies));
        failure.completeExceptionally(new RuntimeException("PRIVATE"));
        assertEquals("未能取得脚本执行结果。", take(notices));
        var history = ask("确认", "<message>收到</message>").getAsJsonArray("messages");
        assertFalse(history.toString().contains("PRIVATE"));
        assertFalse(history.toString().contains("不应发送"));
        assertEquals("<message>开始验证</message>",
                history.get(history.size() - 2).getAsJsonObject().get("content").getAsString());
        assertEquals("收到", take(replies));
        assertTrue(replies.isEmpty() && requests.isEmpty());
    }

    @Test public void immediateAndConditionalSpeechShareOneCodePointBudget() throws Exception {
        open(Runnable::run, lua);
        String prefix = "🙂".repeat(QueryLimits.MAX_PUBLIC_REPLY_CODE_POINTS - 4);
        ask("计算", PLAN.replace("开始验证", "&lt;Alice&gt; " + prefix));
        var completion = take(lua.batches).get(0);
        assertEquals(prefix, take(replies));
        completion.complete(LuaOutcome.SUCCESS);
        assertEquals("结果…", take(replies));
        var rows = ask("继续", "<message>好</message>").getAsJsonArray("messages");
        assertEquals("<message>" + prefix + "</message>\n<message>结果…</message>",
                rows.get(2).getAsJsonObject().get("content").getAsString());
        assertEquals("好", take(replies));
    }

    @Test public void progressBeforeAScriptCannotStandInForItsMissingResult() throws Exception {
        open(Runnable::run, lua);
        responses.add("<message>我来算</message><continue/>");
        responses.add("<lua id=\"a\">return 1</lua><message lua=\"a\" on=\"failed\">不应发送</message>");
        chat.submit("Alice", "请先计算一遍");
        take(requests);
        assertEquals("我来算", take(replies));
        take(requests);
        take(lua.batches).get(0).complete(LuaOutcome.SUCCESS);
        assertEquals("工具调用后未收到有效的结果说明。", take(notices));
        var rows = ask("怎么样了", "在呢").getAsJsonArray("messages");
        assertEquals(3, rows.size());
        var previous = JsonParser.parseString(rows.get(1).getAsJsonObject().get("content").getAsString()).getAsJsonObject();
        assertEquals("history_actions", previous.get("kind").getAsString());
        assertEquals(JsonParser.parseString("""
                [{"sequence":1,"tool":"lua","status":"SUCCESS"}]
                """), previous.get("actions"));
        assertFalse(previous.has("text"));
        assertEquals("在呢", take(replies));
        assertTrue(replies.isEmpty() && notices.isEmpty() && requests.isEmpty());
    }

    @Test public void oldStampDoesNotSpreadToNewMessagesOrTheNextPlayersReplay() throws Exception {
        open(Runnable::run, lua);
        var store = host.workspace().transcript();
        store.appendPublic(new Message("p", "user", List.of(new TextBlock("<Dev> 我回来了"))));
        store.appendPublic(new Message("a", "assistant", List.of(new TextBlock("<Dev> 欢迎回来"))));
        responses.add("<message>&lt;Dev&gt; 又来？</message><message><Dev> 在呢。</message>");
        chat.submit("Dev", "在吗");
        var first = take(requests).getAsJsonArray("messages");
        assertEquals("<message>欢迎回来</message>", first.get(2).getAsJsonObject().get("content").getAsString());
        assertEquals("又来？", take(replies));
        assertEquals("在呢。", take(replies));
        assertEquals("又来？\n在呢。", store.load().get(3).getContent().get(0).getText());
        var next = ask("我也来了", "好").getAsJsonArray("messages");
        assertEquals("<message>又来？</message>\n<message>在呢。</message>",
                next.get(4).getAsJsonObject().get("content").getAsString());
        assertEquals("好", take(replies));
        assertTrue(lua.batches.isEmpty() && notices.isEmpty());
    }

    @Test public void emptyOrEchoedStampedBranchesCannotSendPartialMessagesOrStartLua() throws Exception {
        open(Runnable::run, lua);
        for (String stamp : List.of("<Alice> ", "&lt;Alice&gt; ")) {
            ask("原话", PLAN.replace("验证失败", stamp));
            assertTrue(take(notices).contains("发言标签格式有误"));
            ask("原话", PLAN.replace("验证失败", stamp + "原话"));
            assertEquals("我没听明白，能再说具体一点吗？", take(replies));
        }
        assertTrue(host.workspace().transcript().load().stream().allMatch(entry -> "user".equals(entry.getRole())));
        assertTrue(lua.batches.isEmpty() && replies.isEmpty() && notices.isEmpty() && requests.isEmpty());
    }

    @Test public void stampedMessagesAreCleanedBeforeDeliveryWithoutRewritingLuaOrOtherSpeakers() throws Exception {
        open(Runnable::run, lua);
        String source = "return '<Alice> &lt;Alice&gt; 原样'";
        ask("计算", "<message>&lt;Alice&gt; 又来？</message><lua id=\"check\">" + source
                + "</lua><message lua=\"check\" on=\"success\"><Alice> 好了</message>"
                + "<message lua=\"check\" on=\"success\">&lt;Bob&gt; 是别人</message>");
        assertEquals(List.of(source), take(lua.sources));
        assertEquals("又来？", take(replies));
        take(lua.batches).get(0).complete(LuaOutcome.SUCCESS);
        assertEquals("好了", take(replies));
        assertEquals("&lt;Bob&gt; 是别人", take(replies));
        var rows = ask("然后呢", "好").getAsJsonArray("messages");
        assertEquals("<message>又来？</message>\n<message>好了</message>\n<message>&lt;Bob&gt; 是别人</message>",
                rows.get(2).getAsJsonObject().get("content").getAsString());
        assertEquals("好", take(replies));
        assertTrue(notices.isEmpty());
    }

    @Test public void invalidOrCopiedScriptsHaveNoSideEffects() throws Exception {
        open(Runnable::run, lua);
        for (var invalid : List.of(PLAN.replace("on=\"failed\"", "on=\"wrong\""),
                PLAN.replace("id=\"a\"", "id=\"b\""), PLAN + "<tool/>", "  " + PLAN)) {
            ask(PLAN.strip(), invalid);
            assertTrue(take(notices).contains("发言标签格式有误"));
            assertTrue(replies.isEmpty() && lua.batches.isEmpty() && requests.isEmpty());
        }
    }

    @Test public void missingPortRejectsTheWholePlan() throws Exception {
        open(Runnable::run, null);
        var request = ask("计算", PLAN);
        assertFalse(request.toString().contains("Lua"));
        assertTrue(take(notices).contains("发言标签格式有误"));
        assertTrue(replies.isEmpty());
    }

    @Test public void leavingAndClosingRevokePendingScriptsAndQueuedReplies() throws Exception {
        var server = new LinkedBlockingQueue<Runnable>();
        open(server::add, lua);
        ask("第一轮", PLAN);
        var old = take(lua.batches).get(0);
        var queued = take(server);
        chat.silence();
        assertTrue(lua.cancellations.get() > 0);
        queued.run();
        old.complete(LuaOutcome.SUCCESS);
        chat.activate();
        ask("第二轮", PLAN);
        var next = take(lua.batches).get(0);
        take(server).run();
        assertEquals("开始验证", take(replies));
        next.complete(LuaOutcome.SUCCESS);
        var late = take(server);
        chat.close();
        chat = null;
        assertTrue(lua.closed);
        late.run();
        assertTrue(server.isEmpty() && replies.isEmpty() && notices.isEmpty());
    }

    @Test public void resetRevokesScriptAndQueuedSpeechBeforeTheNextMessage() throws Exception {
        var server = new LinkedBlockingQueue<Runnable>();
        open(server::add, lua);
        ask("验证旧问题", PLAN);
        var old = take(lua.batches).get(0);
        var queued = take(server);
        assertTrue(chat.resetContext().toCompletableFuture().get(5, TimeUnit.SECONDS));
        assertTrue(lua.cancellations.get() > 0);
        queued.run();
        old.complete(LuaOutcome.SUCCESS);
        assertEquals(2, ask("新会话", "你好").getAsJsonArray("messages").size());
        take(server).run();
        assertEquals("你好", take(replies));
        assertTrue(server.isEmpty() && replies.isEmpty() && notices.isEmpty());
    }

    @Test(timeout = 15000)
    public void silenceAndShutdownResolveResetsThatCannotStart() throws Exception {
        var entered = new CompletableFuture<Void>();
        var release = new CompletableFuture<Void>();
        open(action -> {
            // Hold the owner in a delivery that cannot unwind until the server gives it back.
            entered.complete(null);
            release.join();
            action.run();
        }, lua);
        try {
            ask("验证", PLAN);
            entered.get(5, TimeUnit.SECONDS);
            var pending = chat.resetContext().toCompletableFuture();
            assertFalse(pending.isDone());
            chat.silence();
            assertFalse(pending.get(1, TimeUnit.SECONDS));
            var next = chat.resetContext().toCompletableFuture();
            chat.close();
            assertFalse(next.get(1, TimeUnit.SECONDS));
            assertFalse(chat.resetContext().toCompletableFuture().get(1, TimeUnit.SECONDS));
            chat = null;
        } finally {
            release.complete(null);
        }
    }

    private static <T> T take(LinkedBlockingQueue<T> queue) throws InterruptedException {
        var value = queue.poll(5, TimeUnit.SECONDS);
        assertNotNull(value);
        return value;
    }

    private static final class FakeLua implements PublicChatLua {
        final LinkedBlockingQueue<List<String>> sources = new LinkedBlockingQueue<>();
        final LinkedBlockingQueue<List<CompletableFuture<LuaOutcome>>> batches = new LinkedBlockingQueue<>();
        final AtomicInteger cancellations = new AtomicInteger();
        volatile boolean closed;

        @Override public List<CompletableFuture<LuaOutcome>> submitAll(List<String> scripts) {
            var futures = scripts.stream().map(source -> new CompletableFuture<LuaOutcome>()).toList();
            sources.add(scripts);
            batches.add(futures);
            return futures;
        }

        @Override public void cancelAll() { cancellations.incrementAndGet(); }
        @Override public void close() { closed = true; }
    }
}
