package mcbot.agent.provider;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import mcbot.agent.AgentHost;
import mcbot.agent.AgentTest;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.PublicChatInput;
import mcbot.agent.context.domain.PublicChatSelfResult;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.context.enums.PublicChatBinding;
import mcbot.agent.runtime.AgentPublicChat;
import mcbot.agent.session.PublicChatSession;
import mcbot.agent.runtime.domain.QueryTools;
import mcbot.agent.runtime.domain.QueryTrigger;
import mcbot.agent.runtime.enums.EnvironmentQueryOutcome;
import mcbot.agent.runtime.port.EnvironmentQueryChannel;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.common.domain.VecCoords;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class PublicChatEagerInboxTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test(timeout = 15000)
    public void environmentTurnYieldsAndPlayerLineIsWrittenBeforeItEnds() throws Exception {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var replies = new LinkedBlockingQueue<String>();
        var notices = new LinkedBlockingQueue<String>();
        var requests = new LinkedBlockingQueue<JsonObject>();
        try (var stub = new LocalHttpStub("/", exchange -> {
            var capture = new LocalHttpStub.CapturedRequest();
            capture.record(exchange);
            var body = JsonParser.parseString(capture.body.get()).getAsJsonObject();
            requests.add(body);
            if (body.toString().contains("environment_trigger")) {
                started.countDown();
                awaitRelease(release);
                return """
                        {"choices":[{"message":{"content":"<message>环境回复不应发送</message>"}}]}""".getBytes(UTF_8);
            }
            return """
                    {"choices":[{"message":{"content":"<message>你好呀</message>"}}]}""".getBytes(UTF_8);
        }); var host = AgentHost.open(temporary.newFolder().toPath(), temporary.newFolder().toPath());
             var chat = new AgentPublicChat(host, Runnable::run, replies::add, notices::add,
                     policy -> new QueryTools(null, null), null, PublicChatEagerInboxTest::self, null)) {
            saveCatalog(host, stub);
            try (chat) {
                EnvironmentQueryChannel channel = chat.environmentChannel();
                var environment = channel.submit(trigger("trig-eager")).toCompletableFuture();
                assertTrue(started.await(5, TimeUnit.SECONDS));

                chat.submit("Alice", "你好");

                var eager = host.workspace().transcript().load();
                assertEquals(1, eager.size());
                assertEquals("user", eager.get(0).getRole());
                assertEquals("<Alice> 你好", eager.get(0).getContent().get(0).getText());
                assertFalse(environment.isDone());

                release.countDown();
                assertEquals(EnvironmentQueryOutcome.ABORTED, environment.get(5, TimeUnit.SECONDS));
                assertEquals("你好呀", replies.poll(5, TimeUnit.SECONDS));
                assertTrue(replies.isEmpty());
                assertTrue(notices.isEmpty());
                assertEquals(2, requests.size());
                waitUntilIdle(channel);

                var saved = host.workspace().transcript().load();
                var users = saved.stream().filter(entry -> "user".equals(entry.getRole())).toList();
                assertEquals(1, users.size());
                assertEquals("<Alice> 你好", users.get(0).getContent().get(0).getText());
                assertEquals(2, saved.size());
                assertEquals("assistant", saved.get(1).getRole());
                assertEquals("你好呀", saved.get(1).getContent().get(0).getText());
            } finally {
                release.countDown();
            }
        }
    }

    @Test(timeout = 15000)
    public void queuedPlayerLinesStayOrderedAndAreConsumedOnce() throws Exception {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var replied = new LinkedBlockingQueue<String>();
        var notices = new LinkedBlockingQueue<String>();
        var modelOrder = new LinkedBlockingQueue<String>();
        try (var stub = new LocalHttpStub("/", exchange -> {
            var capture = new LocalHttpStub.CapturedRequest();
            capture.record(exchange);
            var body = JsonParser.parseString(capture.body.get()).getAsJsonObject();
            if (body.toString().contains("environment_trigger")) {
                started.countDown();
                awaitRelease(release);
                return """
                        {"choices":[{"message":{"content":"<message>环境回复不应发送</message>"}}]}""".getBytes(UTF_8);
            }
            var messages = body.getAsJsonArray("messages");
            var current = JsonParser.parseString(messages.get(messages.size() - 1)
                    .getAsJsonObject().get("content").getAsString()).getAsJsonObject();
            var sender = current.get("sender").getAsString();
            modelOrder.add(sender);
            if ("Alice".equals(sender)) {
                return """
                        {"choices":[{"message":{"content":"<message>回复Alice</message>"}}]}""".getBytes(UTF_8);
            }
            return """
                    {"choices":[{"message":{"content":"<message>回复Bob</message>"}}]}""".getBytes(UTF_8);
        }); var host = AgentHost.open(temporary.newFolder().toPath(), temporary.newFolder().toPath());
             var chat = new AgentPublicChat(host, Runnable::run, replied::add, notices::add,
                     policy -> new QueryTools(null, null), null, PublicChatEagerInboxTest::self, null)) {
            saveCatalog(host, stub);
            try (chat) {
                EnvironmentQueryChannel channel = chat.environmentChannel();
                var environment = channel.submit(trigger("trig-queue")).toCompletableFuture();
                assertTrue(started.await(5, TimeUnit.SECONDS));

                chat.submit("Alice", "第一条");
                chat.submit("Bob", "第二条");

                var eager = host.workspace().transcript().load();
                assertEquals(2, eager.size());
                assertEquals("<Alice> 第一条", eager.get(0).getContent().get(0).getText());
                assertEquals("<Bob> 第二条", eager.get(1).getContent().get(0).getText());

                release.countDown();
                assertEquals(EnvironmentQueryOutcome.ABORTED, environment.get(5, TimeUnit.SECONDS));
                assertEquals("回复Alice", replied.poll(5, TimeUnit.SECONDS));
                assertEquals("回复Bob", replied.poll(5, TimeUnit.SECONDS));
                assertTrue(replied.isEmpty());
                assertTrue(notices.isEmpty());
                assertEquals(List.of("Alice", "Bob"), List.copyOf(modelOrder));
                waitUntilIdle(channel);

                var saved = host.workspace().transcript().load();
                assertEquals(4, saved.size());
                var users = new ArrayList<String>();
                for (var entry : saved) {
                    if ("user".equals(entry.getRole())) users.add(entry.getContent().get(0).getText());
                }
                assertEquals(List.of("<Alice> 第一条", "<Bob> 第二条"), users);
                assertEquals("assistant", saved.get(2).getRole());
                assertEquals("回复Alice", saved.get(2).getContent().get(0).getText());
                assertEquals("assistant", saved.get(3).getRole());
                assertEquals("回复Bob", saved.get(3).getContent().get(0).getText());
            } finally {
                release.countDown();
            }
        }
    }

    @Test(timeout = 15000)
    public void replayAfterEagerAppendsKeepsFifoPairingWithoutCheckpoint() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var p1 = root.transcript().appendPublic(new Message("p1", "user",
                    List.of(new TextBlock("<Alice> 第一条"))), UUID.randomUUID());
            var p2 = root.transcript().appendPublic(new Message("p2", "user",
                    List.of(new TextBlock("<Bob> 第二条"))), UUID.randomUUID());
            var session = new PublicChatSession(root.transcript());
            var first = new PublicChatInput(
                    "<Alice> 第一条", 32_000, String::length, null, () -> false);
            first.setPrewrittenUser(p1);
            var frame = session.begin(first);
            assertTrue(frame.getTurns().isEmpty());
            assertEquals("p1", frame.getCurrent().getUuid());
            session.accept(frame, "回复Alice");
            var nextInput = new PublicChatInput(
                    "<Bob> 第二条", 32_000, String::length, null, () -> false);
            nextInput.setPrewrittenUser(p2);
            var next = session.begin(nextInput);
            assertEquals(1, next.getTurns().size());
            assertEquals("p2", next.getCurrent().getUuid());
            session.accept(next, "回复Bob");
            assertEquals(4, root.transcript().load().size());

            var replayed = new PublicChatSession(root.transcript());
            var restored = replayed.begin(new PublicChatInput(
                    "<Alice> 重新进入", 32_000, String::length, null, () -> false));
            assertEquals(2, restored.getTurns().size());
            assertEquals("第一条", restored.getTurns().get(0).getPlayer().getText());
            assertEquals("回复Alice", restored.getTurns().get(0).getAssistant().getText());
            assertEquals("第二条", restored.getTurns().get(1).getPlayer().getText());
            assertEquals("回复Bob", restored.getTurns().get(1).getAssistant().getText());
        }
    }

    private static void saveCatalog(AgentHost host, LocalHttpStub stub) {
        host.catalog().save(AgentCatalogDocuments.of("ds",
                Map.of(AgentProvider.DS, AgentCatalogDocuments.slot("fixture", stub.baseUrl(), "model", false, false)),
                false, false, 0L));
    }

    private static QueryTrigger trigger(String id) {
        var trigger = new QueryTrigger();
        trigger.setTriggerId(id);
        trigger.setSourceId("perception");
        trigger.setReason("block_changed");
        trigger.setSubject("nearby");
        trigger.setTaskId("task-1");
        trigger.setObservedTick(100L);
        trigger.setExpiresTick(200L);
        trigger.setEvidence("block update");
        trigger.setDimensionKey("minecraft:overworld");
        return trigger;
    }

    private static PublicChatSelfResult self() {
        var self = new PublicChatSelfResult(PublicChatBinding.BOUND);
        self.setName("Aniruf");
        self.setDimension("minecraft:overworld");
        self.setPosition(VecCoords.of(100.2, 64, 3));
        self.setSampleTick(888L);
        return self;
    }

    private static void awaitRelease(CountDownLatch release) {
        try {
            release.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static void waitUntilIdle(EnvironmentQueryChannel channel) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (channel.busy() && System.nanoTime() < deadline) Thread.sleep(10);
        assertFalse("Channel stayed busy", channel.busy());
    }
}
