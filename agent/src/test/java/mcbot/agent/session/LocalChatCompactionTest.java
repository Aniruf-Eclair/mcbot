package mcbot.agent.session;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.ChatCompaction;
import mcbot.agent.context.ChatConfig;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.TranscriptHistory;
import mcbot.agent.context.constant.ChatLimits;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.PublicChatInput;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatPlayerPlacement;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.task.ChatCompactionDispatcher;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.common.spatial.LookOrientation;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class LocalChatCompactionTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    private static final PublicChatPlayerPlacement PLACE = new PublicChatPlayerPlacement("minecraft:overworld",
            15.325123, 103, 48.42132, LookOrientation.fromAngles(16.12345f, -34.12567f));

    @Test
    public void millionWindowCanReachQuietCompressionWithBothTextAndPlacementPreserved() {
        var budget = new ChatCompaction(input(1_000_000), ChatConfig.DEFAULTS);
        var history = new ArrayList<PublicChatTurn>();
        int tokens = 0;
        while (tokens < 250_000) {
            var turn = turn(PLACE, "保持最近一次谈话与动作");
            tokens += cost(turn, false);
            history.add(turn);
        }
        assertTrue(history.size() > 120);
        assertEquals(0, budget.firstVisible(history, ""));
        assertTrue(budget.pressure(history, "") >= 20 && budget.pressure(history, "") < 40);
        int prefix = budget.localPrefix(history, "");
        assertTrue(prefix > 0 && prefix <= history.size() - ChatLimits.PROTECTED_TURNS);
        int saved = history.subList(0, prefix).stream().mapToInt(turn -> cost(turn, false) - cost(turn, true)).sum();
        assertTrue(saved >= 40_000);
        var original = PublicChatProjection.history(history.get(0));
        var compact = PublicChatProjection.history(history.get(0), true);
        assertEquals(original.get(1), compact.get(1));
        assertTrue(compact.get(0).getContent().contains("保持最近一次谈话与动作"));
        assertTrue(compact.get(0).getContent().contains("position"));
        assertTrue(compact.get(0).getContent().contains("yaw"));
        assertFalse(compact.get(0).getContent().contains("vector"));
        assertTrue(original.get(0).getContent().contains("vector"));

        var narrowerProjection = new ChatCompaction(input(1_000_000, 210_000), ChatConfig.DEFAULTS);
        String brief = "持续保留的旧摘要".repeat(45);
        assertTrue(narrowerProjection.firstVisible(history, brief) > 0);
        assertEquals(0, narrowerProjection.localPrefix(history, brief));
    }

    @Test
    public void characterPressureAndUnprofitableTextDoNotTriggerLocalCompaction() {
        var budget = new ChatCompaction(input(1_000_000), ChatConfig.DEFAULTS);
        var below = turn(null, "a".repeat(1200));
        var prose = turn(null, "序".repeat(800));
        assertEquals(0, budget.localPrefix(Collections.nCopies(400, below), ""));
        assertEquals(0, budget.localPrefix(Collections.nCopies(300, prose), ""));
        var high = Collections.nCopies(650, prose);
        assertTrue(budget.pressure(high, "") >= 40);
        assertEquals(0, budget.localPrefix(high, ""));
        assertTrue(budget.retirementCount(high) > ChatLimits.MIN_BATCH);
        assertTrue(budget.page(high, budget.retirementCount(high)).getTurns().size() < 30);
    }

    @Test
    public void quietCommitAndCooldownSurviveReopenAndLeaveRawTurnsInPlace() throws Exception {
        var path = temporary.newFolder().toPath();
        var clock = new AtomicLong(1000);
        try (var root = WorkspaceRoot.open(path)) {
            var store = root.transcript();
            for (int i = 0; i < 47; i++) {
                String player = PublicChatProjection.stampPlayerLine("Dev", "保留说过的话", PLACE);
                store.appendPublic(new Message(UUID.randomUUID().toString(), "user", List.of(new TextBlock(player))));
                store.appendPublic(new Message(UUID.randomUUID().toString(), "assistant", List.of(new TextBlock("收到"))));
            }
            int tokens = 47 * cost(turn(PLACE, "保留说过的话"), false);
            int window = tokens * 4;
            var idle = new IdleDispatcher();
            var session = new PublicChatSession(store, idle, System::nanoTime, clock::get);
            var frame = session.begin(input(window));
            assertEquals(0, frame.getCompactedTurns().intValue());
            session.accept(frame, "继续");
            assertEquals(1, idle.work.size());

            var checkpoint = path.resolve("context/session-context.json");
            var backup = checkpoint.resolveSibling("checkpoint-for-test.json");
            Files.move(checkpoint, backup);
            Files.createDirectory(checkpoint);
            Files.writeString(checkpoint.resolve("block-write"), "fixture");
            idle.work.remove().run();
            Files.delete(checkpoint.resolve("block-write"));
            Files.delete(checkpoint);
            Files.move(backup, checkpoint);
            var retry = session.begin(input(window));
            assertEquals(0, retry.getCompactedTurns().intValue());
            session.accept(retry, "再试");
            assertTrue(idle.work.isEmpty());
            assertEquals(0, session.begin(input(window)).getCompactedTurns().intValue());

            clock.addAndGet(ChatLimits.LOCAL_COOLDOWN_MILLIS);
            var wait = session.begin(input(window));
            session.accept(wait, "继续");
            idle.work.remove().run();
            var next = session.begin(input(window));
            int prefix = next.getCompactedTurns();
            assertTrue(prefix > 0 && prefix <= 50 - ChatLimits.PROTECTED_TURNS);
            assertEquals("保留说过的话", next.getTurns().get(0).getPlayer().getText());
            assertEquals(PLACE, next.getTurns().get(0).getPlayer().getPlacement());
            assertTrue(session.archives(0, 10).isEmpty());
            session.accept(next, "第二条");
            assertTrue(idle.work.isEmpty());
            assertEquals(prefix, session.begin(input(window)).getCompactedTurns().intValue());

            var reopened = new PublicChatSession(store, idle, System::nanoTime, clock::get);
            var restored = reopened.begin(input(window));
            assertEquals(prefix, restored.getCompactedTurns().intValue());
            reopened.accept(restored, "第三条");
            assertTrue(idle.work.isEmpty());
            assertEquals(prefix, reopened.begin(input(window)).getCompactedTurns().intValue());
            var small = reopened.begin(input(16_000, 2_000));
            assertTrue(small.getTurns().size() < restored.getTurns().size());
            var wide = reopened.begin(input(window));
            assertEquals(prefix, wide.getCompactedTurns().intValue());
            assertEquals("保留说过的话", wide.getTurns().get(0).getPlayer().getText());
            assertTrue(Files.size(path.resolve("context/session-context.json")) < 4L * 1024 * 1024);
            assertTrue(store.load().size() >= 94);
        }
    }

    @Test
    public void widerReplayAndHardRecoveryKeepCompletePairsAndOriginalText() throws Exception {
        var path = temporary.newFolder().toPath();
        try (var root = WorkspaceRoot.open(path)) {
            var store = root.transcript();
            for (int i = 0; i < 70; i++) {
                store.append(new Message("private-" + i, "user", List.of(new TextBlock("question-" + i))));
                store.append(new Message("reply-" + i, "assistant", List.of(new TextBlock("reply-" + i))));
            }
            var large = TranscriptHistory.loadConversationMessages(store, 790_000, 1_000_000);
            assertEquals(140, large.size());
            assertEquals("question-0", large.get(0).getContent());
            var small = TranscriptHistory.loadConversationMessages(store, 95_000, 128_000);
            assertEquals(120, small.size());
            assertEquals("question-10", small.get(0).getContent());

            for (int i = 0; i < 7; i++) {
                String original = "<Dev> " + i + "中".repeat(130_000);
                store.appendPublic(new Message("long-" + i, "user", List.of(new TextBlock(original))));
                store.appendPublic(new Message("answer-" + i, "assistant", List.of(new TextBlock("保留回复"))));
            }
            var recovered = new PublicChatSession(store);
            var frame = recovered.begin(input(1_000_000));
            assertTrue(frame.getTurns().size() < 6);
            var id = recovered.archives(0, 1).get(0).getId();
            var archived = recovered.readArchive(id).get(0);
            assertEquals("0" + "中".repeat(130_000), archived.getPlayer().getText());
            assertEquals("保留回复", archived.getAssistant().getText());
            assertTrue(Files.size(path.resolve("context/context-index.json")) < 4L * 1024 * 1024);
            assertEquals(155, store.load().size());
            assertEquals(archived, new PublicChatSession(store).readArchive(id).get(0));
        }
    }

    private static int cost(PublicChatTurn turn, boolean compact) {
        return ConversationWindow.estimateTokens(PublicChatProjection.history(turn, compact), null, null);
    }

    private static PublicChatTurn turn(PublicChatPlayerPlacement place, String text) {
        return new PublicChatTurn(new PublicChatLine("00000000-0000-0000-0000-000000000000",
                "2026-12-16T00:00:00.123456789Z", "Dev", text, null, place),
                new PublicChatLine("assistant", "2026-12-16T00:00:00Z", null, "收到"), false);
    }

    private static PublicChatInput input(int window) {
        return input(window, window * 3 / 4);
    }

    private static PublicChatInput input(int window, int historyTokens) {
        var input = new PublicChatInput("<Dev> 继续", historyTokens, ConversationWindow::estimateTokens,
                page -> { throw new AssertionError("No model call expected"); }, () -> false);
        input.setCompactionTokens(window);
        input.setHistoryChars(QueryLimits.historyChars(window));
        input.setHistoryEntries(QueryLimits.historyEntries(window));
        return input;
    }

    private static final class IdleDispatcher implements ChatCompactionDispatcher {
        private final ArrayDeque<Runnable> work = new ArrayDeque<>();
        @Override public void submit(boolean priority, Supplier<Runnable> compute) {
            throw new AssertionError("No provider summary expected");
        }
        @Override public void submitIdle(Supplier<Runnable> job) {
            work.addLast(() -> {
                var commit = job.get();
                if (commit != null) commit.run();
            });
        }
    }
}
