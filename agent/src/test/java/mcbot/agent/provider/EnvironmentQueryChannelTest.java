package mcbot.agent.provider;

import mcbot.agent.AgentTest;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import mcbot.agent.AgentHost;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.PublicChatSelfResult;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.context.enums.PublicChatBinding;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.runtime.AgentPublicChat;
import mcbot.agent.runtime.QueryLoop;
import mcbot.agent.runtime.QueryOptions;
import mcbot.agent.runtime.domain.QueryTools;
import mcbot.agent.runtime.domain.QueryTrigger;
import mcbot.agent.runtime.enums.EnvironmentQueryOutcome;
import mcbot.agent.runtime.enums.PublicChatReplyFormat;
import mcbot.agent.runtime.enums.PublicChatReplyType;
import mcbot.agent.runtime.enums.QueryTerminalReason;
import mcbot.agent.runtime.port.EnvironmentQueryChannel;
import mcbot.agent.tool.ToolCatalog;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.common.domain.VecCoords;
import mcbot.mcp.catalog.domain.ToolCatalogSnapshot;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.enums.ToolCapability;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class EnvironmentQueryChannelTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    private static final ToolDefinition INSPECT = tool("inspect", Group.SENSE, ToolCapability.NONE, "description");
    private static final ToolDefinition MOVE_TO = tool("move_to", Group.ACTION, ToolCapability.MOVE_TO, "description");

    @Test(timeout = 15000)
    public void silenceReplySettlesFailedWithNoticeWithoutReplyOrPlayerLine() throws Exception {
        var requests = new LinkedBlockingQueue<JsonObject>();
        var replies = new LinkedBlockingQueue<String>();
        var notices = new LinkedBlockingQueue<String>();
        try (var stub = new LocalHttpStub("/", exchange -> {
            var capture = new LocalHttpStub.CapturedRequest();
            capture.record(exchange);
            requests.add(JsonParser.parseString(capture.body.get()).getAsJsonObject());
            return """
                    {"choices":[{"message":{"content":"<silence/>"}}]}""".getBytes(UTF_8);
        }); var host = AgentHost.open(temporary.newFolder().toPath(), temporary.newFolder().toPath());
             var chat = new AgentPublicChat(host, Runnable::run, replies::add, notices::add,
                     policy -> new QueryTools(ToolCatalog.select(
                             new ToolCatalogSnapshot("epoch", 1L, Map.of("inspect", INSPECT)), policy), null),
                     null, EnvironmentQueryChannelTest::self, null)) {
            saveCatalog(host, stub);
            var settled = new CountDownLatch(1);
            chat.onSettled(settled::countDown);
            EnvironmentQueryChannel channel = chat.environmentChannel();
            assertFalse(channel.busy());
            assertEquals(chat.generation(), channel.generation());
            var outcome = channel.submit(trigger("trig-silent")).toCompletableFuture().get(5, TimeUnit.SECONDS);
            assertEquals(EnvironmentQueryOutcome.FAILED, outcome);
            assertTrue(settled.await(5, TimeUnit.SECONDS));
            assertFalse(channel.busy());
            assertTrue(replies.isEmpty());
            assertEquals("模型没有返回文字，请再试一次。", notices.poll(1, TimeUnit.SECONDS));
            assertTrue(notices.isEmpty());
            assertTrue(host.workspace().transcript().load().isEmpty());

            var request = requests.poll(1, TimeUnit.SECONDS);
            assertNotNull(request);
            var messages = request.getAsJsonArray("messages");
            String system = messages.get(0).getAsJsonObject().get("content").getAsString();
            assertTrue(system.contains("environment_trigger"));
            assertFalse(system.contains("<silence/>"));
            assertFalse(system.contains("优先沉默"));
            assertTrue(system.contains("<message>"));
            assertFalse(system.contains("当前是 Minecraft 多人公屏"));
            assertEquals(2, messages.size());
            var user = messages.get(1).getAsJsonObject();
            assertEquals("user", user.get("role").getAsString());
            String content = user.get("content").getAsString();
            var row = JsonParser.parseString(content).getAsJsonObject();
            assertEquals("environment_trigger", row.get("kind").getAsString());
            assertEquals("trig-silent", row.get("trigger_id").getAsString());
            assertEquals("perception", row.get("source_id").getAsString());
            assertEquals("block_changed", row.get("reason").getAsString());
            assertEquals("nearby", row.get("subject").getAsString());
            assertEquals("task-7", row.get("task_id").getAsString());
            assertEquals(100L, row.get("observed_tick").getAsLong());
            assertEquals("block update", row.get("evidence").getAsString());
            assertEquals("minecraft:overworld", row.get("dimension_key").getAsString());
            assertEquals("Aniruf", row.getAsJsonObject("self").get("name").getAsString());
            assertFalse(row.has("sender"));
            assertFalse(row.has("message_id"));
            assertFalse(row.has("text"));
            assertFalse(row.has("player_uuid"));
            assertFalse(content.contains("Alice"));
            assertFalse(content.toLowerCase().contains("player"));
        }
    }

    @Test(timeout = 15000)
    public void autonomousTurnUsesFullPublicChatToolsAndNeverFabricatesPlayerIdentity() throws Exception {
        var requests = new LinkedBlockingQueue<JsonObject>();
        var replies = new LinkedBlockingQueue<String>();
        var notices = new LinkedBlockingQueue<String>();
        var executed = new LinkedBlockingQueue<String>();
        var appliedPolicies = new ArrayList<mcbot.agent.tool.domain.ToolPolicyParam>();
        var boundPlayer = new AtomicBoolean();
        var playerId = UUID.fromString("11111111-2222-3333-4444-555555555555");
        try (var stub = new LocalHttpStub("/", exchange -> {
            var capture = new LocalHttpStub.CapturedRequest();
            capture.record(exchange);
            requests.add(JsonParser.parseString(capture.body.get()).getAsJsonObject());
            return (requests.size() == 1 ? """
                    {"choices":[{"message":{"tool_calls":[
                     {"id":"go","function":{"name":"inspect","arguments":"{}"}}]}}]}"""
                    : """
                    {"choices":[{"message":{"content":"<message>到了</message>"}}]}""").getBytes(UTF_8);
        }); var host = AgentHost.open(temporary.newFolder().toPath(), temporary.newFolder().toPath())) {
            host.workspace().transcript().appendPublic(
                    new Message("old-user", "user", List.of(new TextBlock("<Alice> 之前的玩家消息"))), playerId);
            host.workspace().transcript().appendPublic(
                    new Message("old-assistant", "assistant", List.of(new TextBlock("之前的回复"))), playerId);
            var chat = new AgentPublicChat(host, Runnable::run, replies::add, notices::add, policy -> {
                appliedPolicies.add(policy);
                var snapshot = new ToolCatalogSnapshot("epoch", 1L,
                        Map.of("inspect", INSPECT, "move_to", MOVE_TO));
                var executor = new mcbot.agent.runtime.port.QueryToolExecutor() {
                    @Override public String execute(String name, Map<String, Object> arguments) {
                        executed.add(name);
                        return "receipt";
                    }

                    @Override public mcbot.agent.runtime.port.QueryToolExecutor withPublicPlayer(UUID player) {
                        boundPlayer.set(true);
                        return this;
                    }
                };
                return new QueryTools(ToolCatalog.select(snapshot, policy), executor);
            }, null, EnvironmentQueryChannelTest::self, null);
            try (chat) {
                saveCatalog(host, stub);
                var outcome = chat.submit(trigger("trig-tool")).toCompletableFuture().get(5, TimeUnit.SECONDS);
                assertEquals(EnvironmentQueryOutcome.REPLIED, outcome);
                assertEquals("到了", replies.poll(1, TimeUnit.SECONDS));
                assertTrue(replies.isEmpty());
                assertTrue(notices.isEmpty());
                assertEquals(List.of("inspect"), List.copyOf(executed));
                var firstRequest = requests.peek().toString();
                assertTrue(firstRequest.contains("\"inspect\""));
                assertTrue(firstRequest.contains("\"move_to\""));
                assertEquals(List.of(ToolCatalog.PUBLIC_CHAT), appliedPolicies);
                assertFalse(ToolCatalog.PUBLIC_CHAT.isObservationOnly());
                assertFalse(boundPlayer.get());

                var transcript = host.workspace().transcript().load();
                assertEquals(2, transcript.size());
                assertEquals("old-user", transcript.get(0).getUuid());
                assertEquals("old-assistant", transcript.get(1).getUuid());

                var first = requests.poll(1, TimeUnit.SECONDS);
                assertNotNull(first);
                var tools = first.getAsJsonArray("tools");
                assertNotNull(tools);
                assertTrue(tools.toString().contains("move_to"));
                assertTrue(tools.toString().contains("inspect"));
                var firstMessages = first.getAsJsonArray("messages");
                assertEquals(2, firstMessages.size());
                String firstPayload = firstMessages.get(1).toString();
                assertTrue(firstPayload.contains("environment_trigger"));
                assertTrue(firstPayload.contains("trig-tool"));
                assertFalse(firstPayload.contains("Alice"));
                assertFalse(firstPayload.contains(playerId.toString()));
                assertFalse(firstPayload.contains("之前的玩家消息"));
                String system = firstMessages.get(0).getAsJsonObject().get("content").getAsString();
                assertTrue(system.contains("environment_trigger"));
                assertTrue(system.contains("不是任何玩家的发言"));
                assertFalse(system.contains("current_message.sender 是当前玩家"));

                var second = requests.poll(1, TimeUnit.SECONDS);
                assertNotNull(second);
                var secondMessages = second.getAsJsonArray("messages");
                assertEquals("go", secondMessages.get(3).getAsJsonObject().get("tool_call_id").getAsString());
            }
        }
    }

    @Test(timeout = 15000)
    public void busyRejectsSecondSubmitImmediatelyWithoutCancellingFirst() throws Exception {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var replies = new LinkedBlockingQueue<String>();
        var requests = new AtomicInteger();
        try (var stub = new LocalHttpStub("/", exchange -> {
            requests.incrementAndGet();
            started.countDown();
            awaitRelease(release);
            return """
                    {"choices":[{"message":{"content":"<message>第一轮</message>"}}]}""".getBytes(UTF_8);
        }); var host = AgentHost.open(temporary.newFolder().toPath(), temporary.newFolder().toPath());
             var chat = new AgentPublicChat(host, Runnable::run, replies::add, replies::add)) {
            saveCatalog(host, stub);
            EnvironmentQueryChannel channel = chat.environmentChannel();
            var first = channel.submit(trigger("trig-1"));
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS));
                assertTrue(channel.busy());
                assertFalse(first.toCompletableFuture().isDone());
                var second = channel.submit(trigger("trig-2"));
                assertEquals(EnvironmentQueryOutcome.BUSY, second.toCompletableFuture().get(1, TimeUnit.SECONDS));
                assertFalse(first.toCompletableFuture().isDone());
                assertEquals(1, requests.get());
            } finally {
                release.countDown();
            }
            assertEquals(EnvironmentQueryOutcome.REPLIED, first.toCompletableFuture().get(5, TimeUnit.SECONDS));
            assertEquals("第一轮", replies.poll(1, TimeUnit.SECONDS));
            assertTrue(replies.isEmpty());
            assertEquals(1, requests.get());
            waitUntilIdle(channel);
            assertFalse(channel.busy());
        }
    }

    @Test(timeout = 15000)
    public void onSettledFiresAfterSettlementInvocationAndClose() throws Exception {
        var replies = new LinkedBlockingQueue<String>();
        var settled = new AtomicInteger();
        var settledLatch = new CountDownLatch(1);
        try (var stub = new LocalHttpStub("/", exchange -> """
                {"choices":[{"message":{"content":"<message>好</message>"}}]}""".getBytes(UTF_8));
             var host = AgentHost.open(temporary.newFolder().toPath(), temporary.newFolder().toPath());
             var chat = new AgentPublicChat(host, Runnable::run, replies::add, replies::add,
                     policy -> new QueryTools(null, null), null, null, null)) {
            saveCatalog(host, stub);
            chat.onSettled(() -> {
                settled.incrementAndGet();
                settledLatch.countDown();
            });
            assertEquals(EnvironmentQueryOutcome.REPLIED,
                    chat.submit(trigger("trig-settled")).toCompletableFuture().get(5, TimeUnit.SECONDS));
            assertTrue(settledLatch.await(5, TimeUnit.SECONDS));
            assertFalse(chat.busy());
            int afterQuery = settled.get();
            assertTrue(afterQuery >= 1);
            long generation = chat.generation();
            chat.silence();
            assertTrue(chat.generation() > generation);
            assertTrue(settled.get() > afterQuery);
            int afterSilence = settled.get();
            chat.close();
            assertTrue(settled.get() > afterSilence);
            assertEquals(EnvironmentQueryOutcome.REJECTED,
                    chat.submit(trigger("trig-after-close")).toCompletableFuture().get(1, TimeUnit.SECONDS));
            assertEquals("好", replies.poll(1, TimeUnit.SECONDS));
            assertTrue(replies.isEmpty());
        }
    }

    @Test(timeout = 15000)
    public void closedAndInactiveChannelsRejectAndExpiredOrInvalidTriggersAreRefused() throws Exception {
        var requests = new AtomicInteger();
        try (var stub = new LocalHttpStub("/", exchange -> {
            requests.incrementAndGet();
            return """
                    {"choices":[{"message":{"content":"<silence/>"}}]}""".getBytes(UTF_8);
        })) {
            var catalog = temporary.newFolder().toPath();
            var workspace = temporary.newFolder().toPath();
            var inactiveHost = AgentHost.bind(catalog, workspace);
            try (var inactiveChat = new AgentPublicChat(inactiveHost, Runnable::run, line -> {}, line -> {})) {
                assertFalse(inactiveChat.busy());
                assertEquals(EnvironmentQueryOutcome.REJECTED,
                        inactiveChat.submit(trigger("trig-inactive")).toCompletableFuture().get(1, TimeUnit.SECONDS));
            } finally {
                inactiveHost.close();
            }

            try (var host = AgentHost.open(temporary.newFolder().toPath(), temporary.newFolder().toPath());
                 var chat = new AgentPublicChat(host, Runnable::run, line -> {}, line -> {})) {
                saveCatalog(host, stub);
                assertEquals(EnvironmentQueryOutcome.REJECTED,
                        chat.submit(null).toCompletableFuture().get(1, TimeUnit.SECONDS));
                var invalid = trigger(" ");
                assertEquals(EnvironmentQueryOutcome.REJECTED,
                        chat.submit(invalid).toCompletableFuture().get(1, TimeUnit.SECONDS));
                var expired = trigger("trig-expired");
                expired.setObservedTick(300L);
                expired.setExpiresTick(300L);
                assertEquals(EnvironmentQueryOutcome.EXPIRED,
                        chat.submit(expired).toCompletableFuture().get(1, TimeUnit.SECONDS));
                chat.close();
                assertEquals(EnvironmentQueryOutcome.REJECTED,
                        chat.submit(trigger("trig-closed")).toCompletableFuture().get(1, TimeUnit.SECONDS));
                assertFalse(chat.busy());
            }
            assertEquals(0, requests.get());
        }
    }

    @Test(timeout = 15000)
    public void generationChangeAbortsInFlightQuery() throws Exception {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var stub = new LocalHttpStub("/", exchange -> {
            started.countDown();
            awaitRelease(release);
            return """
                    {"choices":[{"message":{"content":"<message>太晚了</message>"}}]}""".getBytes(UTF_8);
        }); var host = AgentHost.open(temporary.newFolder().toPath(), temporary.newFolder().toPath());
             var chat = new AgentPublicChat(host, Runnable::run, line -> {}, line -> {})) {
            saveCatalog(host, stub);
            var future = chat.submit(trigger("trig-abort")).toCompletableFuture();
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS));
                long before = chat.generation();
                chat.silence();
                assertTrue(chat.generation() > before);
                assertEquals(EnvironmentQueryOutcome.ABORTED, future.get(5, TimeUnit.SECONDS));
                waitUntilIdle(chat);
            } finally {
                release.countDown();
            }
        }
    }

    @Test(timeout = 15000)
    public void resetContextGenerationChangeAbortsInFlightQuery() throws Exception {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var stub = new LocalHttpStub("/", exchange -> {
            started.countDown();
            awaitRelease(release);
            return """
                    {"choices":[{"message":{"content":"<message>太晚了</message>"}}]}""".getBytes(UTF_8);
        }); var host = AgentHost.open(temporary.newFolder().toPath(), temporary.newFolder().toPath());
             var chat = new AgentPublicChat(host, Runnable::run, line -> {}, line -> {})) {
            saveCatalog(host, stub);
            var future = chat.submit(trigger("trig-reset")).toCompletableFuture();
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS));
                long before = chat.generation();
                var reset = chat.resetContext().toCompletableFuture();
                assertTrue(chat.generation() > before);
                assertEquals(EnvironmentQueryOutcome.ABORTED, future.get(5, TimeUnit.SECONDS));
                release.countDown();
                assertTrue(reset.get(5, TimeUnit.SECONDS));
                waitUntilIdle(chat);
            } finally {
                release.countDown();
            }
        }
    }

    @Test
    public void directQueryLoopEnvironmentTurnUsesPublicChatPolicyAndSkipsPlayerHistory() throws Exception {
        var trigger = trigger("trig-direct");
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            root.transcript().appendPublic(new Message("old", "user",
                    List.of(new TextBlock("<Alice> 旧玩家消息"))));
            root.transcript().appendPublic(new Message("old-reply", "assistant",
                    List.of(new TextBlock("旧回复"))));
            var requests = new AtomicInteger();
            var executions = new AtomicInteger();
            var options = QueryOptions.builder()
                    .catalog(AgentCatalogDocuments.empty())
                    .transcript(root.transcript())
                    .environmentTrigger(trigger)
                    .self(self())
                    .toolPolicy(ToolCatalog.PUBLIC_OBSERVATION)
                    .modelTools(List.of(INSPECT, MOVE_TO))
                    .modelClient(new QueryModelClient() {
                        @Override public ModelTurn complete(String system, List<ChatMessage> conversation,
                                List<ToolDefinition> tools) {
                            if (requests.get() == 0) {
                                var names = tools.stream().map(ToolDefinition::getName).toList();
                                assertTrue(names.contains("inspect"));
                                assertTrue(names.contains("move_to"));
                            }
                            return complete(system, conversation);
                        }

                        @Override public ModelTurn complete(String system, List<ChatMessage> conversation) {
                            int turn = requests.incrementAndGet();
                            assertTrue(system.contains("environment_trigger"));
                            assertFalse(system.contains("current_message.sender 是当前玩家"));
                            if (turn == 1) {
                                assertEquals(1, conversation.size());
                                var content = conversation.get(0).getContent();
                                var row = JsonParser.parseString(content).getAsJsonObject();
                                assertEquals("environment_trigger", row.get("kind").getAsString());
                                assertEquals("trig-direct", row.get("trigger_id").getAsString());
                                assertFalse(row.has("sender"));
                                assertFalse(content.contains("Alice"));
                                assertFalse(content.contains("旧玩家消息"));
                                var turnDecision = new ModelTurn();
                                var call = new ToolCall();
                                call.setId("id0");
                                call.setName("inspect");
                                call.setArguments(Map.of());
                                turnDecision.getToolCalls().add(call);
                                return turnDecision;
                            }
                            assertTrue(conversation.get(conversation.size() - 1).getContent(),
                                    conversation.get(conversation.size() - 1).getContent().contains("receipt"));
                            var answer = new ModelTurn();
                            answer.setText("<message>完成</message>");
                            return answer;
                        }
                    })
                    .toolExecutor((name, args) -> {
                        executions.incrementAndGet();
                        return "receipt";
                    })
                    .build();
            var result = QueryLoop.run(options);
            assertEquals(QueryTerminalReason.COMPLETED, result.getReason());
            assertEquals(PublicChatReplyType.MESSAGE, result.getPublicReplyType());
            assertEquals("完成", result.getAssistantText());
            assertEquals(1, result.getPublicActions().size());
            assertEquals(1, executions.get());
            assertEquals(2, requests.get());
            assertEquals(2, root.transcript().load().size());
        }
    }

    @Test
    public void directQueryLoopEnvironmentSilenceIsInvalidEmptyWithoutTranscriptMutation() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(QueryOptions.builder()
                    .catalog(AgentCatalogDocuments.empty())
                    .transcript(root.transcript())
                    .environmentTrigger(trigger("trig-loop-silence"))
                    .modelTools(List.of())
                    .modelClient((system, conversation) -> {
                        var turn = new ModelTurn();
                        turn.setText("<silence/>");
                        return turn;
                    })
                    .build());
            assertEquals(QueryTerminalReason.COMPLETED, result.getReason());
            assertEquals(PublicChatReplyType.INVALID, result.getPublicReplyType());
            assertEquals(PublicChatReplyFormat.EMPTY, result.getPublicReplyFormat());
            assertTrue(result.getPublicActions().isEmpty());
            assertTrue(root.transcript().load().isEmpty());
        }
    }

    @Test
    public void agentMainSourcesDoNotImportAttentionOrGameplay() throws IOException {
        Path mainJava = Path.of("src/main/java");
        assertTrue(Files.isDirectory(mainJava));
        var offenders = new ArrayList<String>();
        try (Stream<Path> files = Files.walk(mainJava)) {
            for (var path : files.filter(file -> file.toString().endsWith(".java")).toList()) {
                String relative = mainJava.relativize(path).toString().replace('\\', '/');
                List<String> lines;
                try {
                    lines = Files.readAllLines(path);
                } catch (IOException error) {
                    throw new RuntimeException(path.toString(), error);
                }
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i);
                    if (line.contains("mcbot.attention")) offenders.add(relative + ":" + (i + 1) + ": " + line.strip());
                }
            }
        }
        assertTrue("Agent main sources must not reference attention:\n" + String.join("\n", offenders),
                offenders.isEmpty());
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
        trigger.setTaskId("task-7");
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

    private static void waitUntilIdle(AgentPublicChat chat) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (chat.busy() && System.nanoTime() < deadline) Thread.sleep(10);
        assertFalse("Chat stayed busy", chat.busy());
    }

    private static ToolDefinition tool(String name, Group group, ToolCapability capability, String description) {
        return new ToolDefinition(name, description, group, capability, Map.of("type", "object"), null, null);
    }
}
