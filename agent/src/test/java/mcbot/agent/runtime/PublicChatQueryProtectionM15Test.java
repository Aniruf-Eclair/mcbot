package mcbot.agent.runtime;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.QueryWindowProtection;
import mcbot.agent.exception.AgentException;
import mcbot.agent.protection.domain.ProtectionLease;
import mcbot.agent.protection.enums.ProtectionReason;
import mcbot.agent.protection.enums.ProtectionSubset;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.runtime.domain.QueryLoopResult;
import mcbot.agent.runtime.enums.PublicChatReplyFormat;
import mcbot.agent.runtime.enums.PublicChatReplyType;
import mcbot.agent.session.PublicChatSession;
import mcbot.agent.session.domain.PublicChatFrame;
import mcbot.agent.workspace.WorkspaceRoot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** M1.5 — WORK recovery in query windows, orphan assistant trimming, correction guard. */
public class PublicChatQueryProtectionM15Test extends AgentTest {
    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void mandatoryWorkRecoveredIntoQueryWindowBeforeBudgeting() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var session = new PublicChatSession(root.transcript());
            session.protection()
                    .register(ProtectionLease.builder()
                            .leaseId("work")
                            .subset(ProtectionSubset.WORK)
                            .owner("task:1")
                            .reason(ProtectionReason.WORK_DEPENDENCY)
                            .eventIds(Set.of("work-p", "work-a"))
                            .sessionGeneration(session.protection().sessionGeneration())
                            .build());
            PublicChatTurn work = turn("work-p", "work-a", "dependency evidence");
            injectTurns(session, List.of(work));
            var frame = new PublicChatFrame(
                    new PublicChatLine("c", null, "Dev", "now"),
                    "",
                    List.of(work),
                    "",
                    0);
            var options = QueryOptions.builder()
                    .transcript(root.transcript())
                    .publicChat(true)
                    .publicSession(session)
                    .userText("<Dev> now")
                    .modelClient(stubModel())
                    .build();
            var query = new PublicChatQuery(options, () -> false);
            injectFrame(query, frame);
            var conversation = new ArrayList<ChatMessage>();
            conversation.add(PublicChatProjection.current(frame.getCurrent(), frame.getSummary(), null));

            int budget = 5_000;
            var window = query.queryWindow(conversation, "", List.of(), budget, 32_000);
            assertTrue(window.stream().anyMatch(row -> contains(row, "work-p")));
            assertTrue(window.stream().anyMatch(row -> contains(row, "work-a")));
            query.guardModelRequest(window, conversation, "", List.of(), budget);
        }
    }

    @Test
    public void tightBudgetSkipsOrphanAssistantFromRecentFiller() {
        var work = turn("work-p", "work-a", "house blueprint");
        var filler = turn("filler-p", "filler-a", "filler".repeat(40));
        var messages = new ArrayList<ChatMessage>();
        messages.addAll(PublicChatProjection.history(work));
        messages.addAll(PublicChatProjection.history(filler));
        messages.add(PublicChatProjection.current(new PublicChatLine("current-p", null, "Dev", "now"), "", null));

        var hint = new QueryWindowProtection();
        hint.setEventIds(Set.of("work-p", "work-a"));
        int workPair = ConversationWindow.estimateTokens(List.of(messages.get(0), messages.get(1)), "", List.of());
        int currentOnly = ConversationWindow.estimateTokens(List.of(messages.get(messages.size() - 1)), "", List.of());
        int orphanAssistant = ConversationWindow.estimateTokens(List.of(messages.get(3)), "", List.of());
        int budget = workPair + currentOnly + orphanAssistant + 4;
        assertTrue(budget >= 165 && budget <= 185);

        var window = ConversationWindow.forQuery(messages, "", List.of(), budget, 32_000, hint);
        assertTrue(window.stream().anyMatch(row -> contains(row, "work-p")));
        assertTrue(window.stream().anyMatch(row -> contains(row, "current-p")));
        assertFalse(window.stream().anyMatch(row -> contains(row, "filler-a")));
        assertFalse(window.stream().anyMatch(row -> contains(row, "filler-p")));
    }

    @Test
    public void correctionPathGuardsModelRequestBeforeComplete() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            TranscriptStore transcript = root.transcript();
            var session = new PublicChatSession(transcript);
            session.protection()
                    .register(ProtectionLease.builder()
                            .leaseId("work")
                            .subset(ProtectionSubset.WORK)
                            .owner("task:1")
                            .reason(ProtectionReason.WORK_DEPENDENCY)
                            .eventIds(Set.of("missing-work"))
                            .sessionGeneration(session.protection().sessionGeneration())
                            .build());
            var completes = new AtomicInteger();
            var options = QueryOptions.builder()
                    .transcript(transcript)
                    .publicChat(true)
                    .publicSession(session)
                    .userText("<Dev> now")
                    .modelClient(guardedModel(completes))
                    .build();
            var query = new PublicChatQuery(options, () -> false);
            ChatMessage current = PublicChatProjection.current(new PublicChatLine("c", null, "Dev", "x"), "", null);
            var conversation = new ArrayList<ChatMessage>();
            conversation.add(current);
            var window = List.of(current);
            var rejected = new QueryLoopResult();
            rejected.setModelTurns(1);
            rejected.setPublicReplyType(PublicChatReplyType.INVALID);
            rejected.setPublicReplyFormat(PublicChatReplyFormat.BLOCKED);

            Method correct = QueryLoop.class.getDeclaredMethod(
                    "correctPublicReply",
                    QueryOptions.class,
                    PublicChatQuery.class,
                    List.class,
                    List.class,
                    QueryLoopResult.class,
                    String.class,
                    boolean.class,
                    java.util.function.BooleanSupplier.class);
            correct.setAccessible(true);
            try {
                correct.invoke(
                        null,
                        options,
                        query,
                        conversation,
                        window,
                        rejected,
                        "<memory>private</memory>",
                        false,
                        (java.util.function.BooleanSupplier) () -> false);
                throw new AssertionError("expected guard before correction complete");
            } catch (java.lang.reflect.InvocationTargetException blocked) {
                assertTrue(blocked.getCause() instanceof AgentException);
            }
            assertEquals(0, completes.get());
        }
    }

    private static QueryModelClient stubModel() {
        return new QueryModelClient() {
            @Override
            public int inputBudget() {
                return 32_000;
            }

            @Override
            public ModelTurn complete(String system, List<ChatMessage> messages) {
                throw new AssertionError("No model call in protection test");
            }
        };
    }

    private static QueryModelClient guardedModel(AtomicInteger completes) {
        return new QueryModelClient() {
            @Override
            public int inputBudget() {
                return 32_000;
            }

            @Override
            public ModelTurn complete(String system, List<ChatMessage> messages) {
                completes.incrementAndGet();
                return new ModelTurn();
            }
        };
    }

    private static boolean contains(ChatMessage row, String eventId) {
        return row != null && row.getWireEventIds() != null && row.getWireEventIds().contains(eventId);
    }

    private static PublicChatTurn turn(String playerId, String assistantId, String text) {
        return new PublicChatTurn(
                new PublicChatLine(playerId, null, "A", text),
                new PublicChatLine(assistantId, null, null, "ack"),
                false,
                List.of(),
                false);
    }

    private static void injectTurns(PublicChatSession session, List<PublicChatTurn> turns) throws Exception {
        var field = PublicChatSession.class.getDeclaredField("turns");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<PublicChatTurn> live = (List<PublicChatTurn>) field.get(session);
        live.addAll(turns);
        var loaded = PublicChatSession.class.getDeclaredField("loaded");
        loaded.setAccessible(true);
        loaded.setBoolean(session, true);
    }

    private static void injectFrame(PublicChatQuery query, PublicChatFrame frame) throws Exception {
        var field = PublicChatQuery.class.getDeclaredField("frame");
        field.setAccessible(true);
        field.set(query, frame);
    }
}