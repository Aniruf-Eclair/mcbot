package mcbot.agent.session;

import mcbot.agent.AgentTest;

import static java.util.concurrent.TimeUnit.SECONDS;
import static mcbot.agent.session.PublicChatSessionTest.summary;
import static org.junit.Assert.*;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.context.ChatCompaction;
import mcbot.agent.context.ChatConfig;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.constant.ChatConfigKeys;
import mcbot.agent.context.constant.ChatLimits;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.PublicChatInput;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.PublicChatSummaryInput;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.runtime.QueryLoop;
import mcbot.agent.runtime.QueryOptions;
import mcbot.agent.task.AgentCompactionQueue;
import mcbot.agent.task.AgentQueryQueue;
import mcbot.agent.workspace.WorkspaceRoot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class BackgroundChatCompactionTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void idlePriorityAndHardProjectionDependOnHistoryPressureAlone() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var store = root.transcript();
            seed(store, 18);
            var base = new PublicChatSession(store).begin(
                    new PublicChatInput("<Dev> baseline", 32_000, ConversationWindow::estimateTokens, null, () -> false));
            int cost = base.getTurns().stream().mapToInt(turn -> ConversationWindow.estimateTokens(
                    PublicChatProjection.history(turn), null, null)).sum();
            for (int percent : List.of(38, 40, 64, 65, 92)) {
                var priority = new AtomicReference<Boolean>();
                var session = new PublicChatSession(store, (first, work) -> priority.set(first));
                var frame = session.begin(new PublicChatInput("<Dev> current", cost * 100 / percent,
                        ConversationWindow::estimateTokens, page -> summary(page, "pending"), () -> false));
                if (percent < 40) assertNull(priority.get());
                else assertEquals(percent >= 65, priority.get().booleanValue());
                if (percent < 85) assertEquals(18, frame.getTurns().size());
                else assertTrue(frame.getTurns().size() >= 6 && frame.getTurns().size() < 18);
                assertTrue(session.archives(0, 1).isEmpty());
            }
        }
    }

    @Test
    public void recoveryAndProjectionApplyTheSelectedProtectionAndTarget() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var store = root.transcript();
            seed(store, 2 * ChatLimits.MAX_TURNS);
            var session = new PublicChatSession(store);
            var config = ChatConfig.REGISTRY.snapshot(Map.of(
                    ChatConfigKeys.PROTECTED_TURNS, 18, ChatConfigKeys.MIN_BATCH, 3));
            var input = new PublicChatInput("<Dev> now", 32_000, ConversationWindow::estimateTokens, null, () -> false);
            var frame = session.begin(input, config);
            var turns = frame.getTurns();
            assertEquals(18, turns.size());
            assertFalse(session.archives(0, 1).isEmpty());
            assertEquals("line-102", turns.get(0).getPlayer().getText());

            int cost = turns.stream().mapToInt(turn -> ConversationWindow.estimateTokens(
                    PublicChatProjection.history(turn), null, null)).sum();
            input.setCompactionTokens(cost * 2);
            var high = new ChatCompaction(input, ChatConfig.REGISTRY.snapshot(Map.of(
                    ChatConfigKeys.TRIGGER_PERCENT, 50, ChatConfigKeys.TARGET_PERCENT, 49,
                    ChatConfigKeys.MIN_BATCH, 3)));
            assertEquals(3, high.retirementCount(turns));
            var low = new ChatCompaction(input, ChatConfig.REGISTRY.snapshot(Map.of(
                    ChatConfigKeys.TARGET_PERCENT, 1, ChatConfigKeys.PROTECTED_TURNS, 7)));
            assertEquals(11, low.retirementCount(turns));
        }
    }

    @Test
    public void ratiosUseTheModelWindowAndPreserveIndependentCharAndTurnPressure() {
        var input = new PublicChatInput("<Dev> now", 32_000, ConversationWindow::estimateTokens, null, () -> false);
        input.setSummaryInputTokens(32_000);
        var ten = IntStream.range(0, 10).mapToObj(i -> legacyTurn(i, "内容".repeat(100))).toList();
        int tokens = ten.stream().mapToInt(turn ->
                ConversationWindow.estimateTokens(PublicChatProjection.history(turn), null, null)).sum();
        input.setCompactionTokens(tokens * 5 / 2);
        var budget = new ChatCompaction(input, ChatConfig.DEFAULTS);
        assertEquals(40, budget.pressure(ten, ""));
        input.setCompactionTokens(tokens * 5 / 2 + 2);
        assertEquals(39, budget.pressure(ten, ""));

        var moderate = IntStream.range(0, 25).mapToObj(i -> legacyTurn(i, "内容".repeat(100))).toList();
        input.setCompactionTokens(10_000);
        assertEquals(19, budget.retirementCount(moderate)); // Protected six exceed the 2,000-token target.
        input.setCompactionTokens(1_000_000);
        assertEquals(ChatLimits.MIN_BATCH, budget.retirementCount(moderate));

        var longTurns = IntStream.range(0, 20).mapToObj(i -> legacyTurn(i, "x".repeat(2000))).toList();
        assertTrue(budget.pressure(longTurns, "") >= ChatLimits.IDLE_PERCENT);
        int retired = budget.retirementCount(longTurns);
        assertTrue(retired >= ChatLimits.MIN_BATCH);
        assertTrue(budget.pressure(longTurns.subList(retired, longTurns.size()), "") < ChatLimits.IDLE_PERCENT);
        var sixty = IntStream.range(0, ChatLimits.MAX_TURNS).mapToObj(i -> legacyTurn(i, "ok")).toList();
        assertEquals(ChatLimits.PRIORITY_PERCENT, budget.pressure(sixty, ""));
    }

    private static PublicChatTurn legacyTurn(int i, String reply) {
        return new PublicChatTurn(new PublicChatLine("player-" + i, "2026-12-15T00:00:00Z", "Dev", "question"),
                new PublicChatLine("assistant-" + i, "2026-12-15T00:00:00Z", null, reply), false);
    }

    @Test
    public void largeActivePrefixIsSummarizedInWholeBoundedPages() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var store = root.transcript();
            for (int i = 0; i < 40; i++) {
                for (var role : List.of("user", "assistant")) {
                    String line = role.equals("user") ? "<Dev> line-" + i : "文".repeat(700);
                    store.appendPublic(new Message(UUID.randomUUID().toString(), role, List.of(new TextBlock(line))));
                }
            }
            var sent = new AtomicReference<PublicChatSummaryInput>();
            var session = new PublicChatSession(store, (priority, work) -> work.get().run());
            var input = new PublicChatInput("<Dev> now", 32_000, ConversationWindow::estimateTokens, page -> {
                sent.set(page);
                return summary(page, "summary");
            }, () -> false);
            input.setSummaryPromptTokens(300);
            var active = session.begin(input).getTurns();
            var page = sent.get().getTurns();
            assertTrue(page.size() > 1 && page.size() < 34);
            assertTrue(ConversationWindow.estimateTokens(PublicChatProjection.summaryMessage(page))
                    + 300 <= ChatLimits.MAX_SUMMARY_INPUT_TOKENS);
            assertEquals("line-" + page.size(), active.get(0).getPlayer().getText());
            assertEquals(40, active.size() + page.size());
            assertEquals(page, session.readArchive(session.archives(0, 1).get(0).getId()));
        }
    }

    @Test
    public void stalledSummaryDoesNotBlockRepliesOrLoseTheNewTailOnReopen() throws Exception {
        var path = temporary.newFolder().toPath();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var published = new CountDownLatch(1);
        var calls = new AtomicInteger();
        var replies = new AtomicInteger();
        var payload = new AtomicReference<String>();
        try (var root = WorkspaceRoot.open(path);
             var owner = new AgentQueryQueue();
             var background = new AgentCompactionQueue(owner)) {
            var store = root.transcript();
            seed(store, 60);
            var session = new PublicChatSession(store, (priority, compute) -> background.submit(priority, () -> {
                var commit = compute.get();
                return () -> {
                    commit.run();
                    published.countDown();
                };
            }));
            var model = new QueryModelClient() {
                @Override
                public ModelTurn complete(String system, List<ChatMessage> messages) {
                    return turn("<message>answer-" + replies.incrementAndGet() + "</message>");
                }

                @Override
                public ModelTurn completeSummary(String system, List<ChatMessage> messages, int maxTokens) throws IOException {
                    calls.incrementAndGet();
                    payload.set(messages.get(0).getContent());
                    started.countDown();
                    try {
                        if (!release.await(8, SECONDS)) throw new IOException("timeout");
                    } catch (InterruptedException e) {
                        throw new IOException(e);
                    }
                    var row = JsonParser.parseString(payload.get()).getAsJsonObject().getAsJsonArray("turns")
                            .get(0).getAsJsonObject();
                    return turn("""
                            {"summary":"compacted","items":[{"message_id":"%s","source":"player",
                            "kind":"fact","quote":"line-0"}]}
                            """.formatted(row.get("message_id").getAsString()));
                }
            };
            try {
                for (int i = 1; i <= 3; i++) {
                    var options = QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                            .transcript(store).userText("<Dev> question-" + i).publicChat(true)
                            .publicSession(session).modelClient(model).build();
                    assertEquals("answer-" + i, onOwner(owner, () -> QueryLoop.run(options).getAssistantText()));
                    assertTrue(started.await(2, SECONDS));
                    assertTrue(onOwner(owner, () -> session.archives(0, 1).isEmpty()));
                }
                assertEquals(1, calls.get());
                assertFalse(payload.get().contains("question-"));
                assertFalse(payload.get().contains("earlier_summary"));
                assertTrue(payload.get().contains("line-29"));
                assertFalse(payload.get().contains("line-30"));
            } finally {
                release.countDown();
            }
            assertTrue(published.await(2, SECONDS));
            assertEquals(1, onOwner(owner, () -> session.archives(0, 2).size()).intValue());
        }
        try (var root = WorkspaceRoot.open(path)) {
            var restored = new PublicChatSession(root.transcript()).begin(
                    new PublicChatInput("<Dev> reopened", 32_000, ConversationWindow::estimateTokens, null, () -> false));
            assertEquals("compacted", restored.getSummary());
            assertEquals(33, restored.getTurns().size());
            assertEquals("line-30", restored.getTurns().get(0).getPlayer().getText());
            for (int i = 1; i <= 3; i++) {
                var tail = restored.getTurns().get(29 + i);
                assertEquals("question-" + i, tail.getPlayer().getText());
                assertEquals("answer-" + i, tail.getAssistant().getText());
            }
        }
    }

    @Test
    public void cancellingTheLaneInterruptsSummaryAndKeepsTheOwnerUsable() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath());
             var owner = new AgentQueryQueue();
             var background = new AgentCompactionQueue(owner)) {
            var store = root.transcript();
            seed(store, 60);
            var started = new CountDownLatch(1);
            var interrupted = new CountDownLatch(1);
            var generation = new AtomicInteger();
            var session = new PublicChatSession(store, background);
            var input = new PublicChatInput("<Dev> question", 32_000, ConversationWindow::estimateTokens, page -> {
                started.countDown();
                try {
                    new CountDownLatch(1).await(8, SECONDS);
                } catch (InterruptedException e) {
                    interrupted.countDown();
                }
                return summary(page, "stale");
            }, () -> generation.get() != 0);
            onOwner(owner, () -> session.begin(input));
            assertTrue(started.await(2, SECONDS));
            generation.incrementAndGet();
            owner.cancelAll();
            background.cancelAll();
            assertTrue(interrupted.await(2, SECONDS));
            assertTrue(onOwner(owner, () -> session.archives(0, 1).isEmpty()));
        }
    }

    private static ModelTurn turn(String text) {
        var turn = new ModelTurn();
        turn.setText(text);
        return turn;
    }

    private static <T> T onOwner(AgentQueryQueue queue, Callable<T> work) throws Exception {
        var task = new FutureTask<>(work);
        queue.submit(task);
        return task.get(3, SECONDS);
    }

    private static void seed(TranscriptStore store, int count) throws IOException {
        for (int i = 0; i < count; i++) {
            for (var role : List.of("user", "assistant")) {
                String line = role.equals("user") ? "<Dev> line-" + i : "reply-" + i;
                store.appendPublic(new Message(UUID.randomUUID().toString(), role, List.of(new TextBlock(line))));
            }
        }
    }
}
