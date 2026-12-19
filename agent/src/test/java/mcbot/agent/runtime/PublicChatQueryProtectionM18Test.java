package mcbot.agent.runtime;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.constant.ChatLimits;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.memory.ChatJournal;
import mcbot.agent.memory.domain.ChatCheckpoint;
import mcbot.agent.protection.domain.ProtectionLease;
import mcbot.agent.protection.enums.ProtectionReason;
import mcbot.agent.protection.enums.ProtectionSubset;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.session.PublicChatSession;
import mcbot.agent.session.domain.PublicChatFrame;
import mcbot.agent.workspace.WorkspaceRoot;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** M1.8 — cross-source timeline order and paginated archive recovery. */
public class PublicChatQueryProtectionM18Test extends AgentTest {
    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void frameSubsetOrdersAfterFullSessionTurnsWhenRecoveringEarlierWork() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var session = new PublicChatSession(root.transcript());
            session.protection()
                    .register(ProtectionLease.builder()
                            .leaseId("work")
                            .subset(ProtectionSubset.WORK)
                            .owner("task:1")
                            .reason(ProtectionReason.WORK_DEPENDENCY)
                            .eventIds(Set.of("a-p", "a-a"))
                            .sessionGeneration(session.protection().sessionGeneration())
                            .build());
            PublicChatTurn a = turn("a-p", "a-a", "work A");
            PublicChatTurn b = turn("b-p", "b-a", "later B");
            injectTurns(session, List.of(a, b));

            var frame = new PublicChatFrame(
                    new PublicChatLine("current-p", null, "Dev", "now"),
                    "",
                    List.of(b),
                    "",
                    0);
            var conversation = new ArrayList<ChatMessage>();
            conversation.addAll(PublicChatProjection.history(b));
            conversation.add(PublicChatProjection.current(frame.getCurrent(), frame.getSummary(), null));

            List<ChatMessage> merged = session.conversationSnapshotForProtection(conversation, frame);
            assertIndexOrder(merged, "a-p", "a-a", "b-p", "current-p");
            assertEquals(1, countEvent(merged, "a-p"));
        }
    }

    @Test
    public void paginatedArchiveIndexRecoversOldestProtectedTurnWithoutFalseOverflow() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var store = root.transcript();
            var session = new PublicChatSession(store);
            PublicChatTurn work = turn("work-p", "work-a", "archived blueprint");
            PublicChatTurn filler = turn("filler-p", "filler-a", "live filler");
            ChatJournal journal = journal(session);
            archiveTurn(store, journal, work);
            for (int i = 0; i < ChatLimits.MAX_INDEX_PAGE; i++) {
                archiveTurn(
                        store,
                        journal,
                        turn("pad-p" + i, "pad-a" + i, "pad"));
            }
            session.protection()
                    .register(ProtectionLease.builder()
                            .leaseId("work")
                            .subset(ProtectionSubset.WORK)
                            .owner("task:1")
                            .reason(ProtectionReason.WORK_DEPENDENCY)
                            .eventIds(Set.of("work-p", "work-a"))
                            .sessionGeneration(session.protection().sessionGeneration())
                            .build());
            injectTurns(session, List.of(filler));

            var frame = new PublicChatFrame(
                    new PublicChatLine("current-p", null, "Dev", "now"),
                    "",
                    List.of(filler),
                    "",
                    0);
            var options = QueryOptions.builder()
                    .transcript(store)
                    .publicChat(true)
                    .publicSession(session)
                    .userText("<Dev> now")
                    .modelClient(stubModel())
                    .build();
            var query = new PublicChatQuery(options, () -> false);
            injectFrame(query, frame);

            var conversation = new ArrayList<ChatMessage>();
            conversation.addAll(PublicChatProjection.history(filler));
            conversation.add(PublicChatProjection.current(frame.getCurrent(), frame.getSummary(), null));

            List<ChatMessage> merged = session.conversationSnapshotForProtection(conversation, frame);
            assertEquals(1, countEvent(merged, "work-p"));
            assertEquals(1, countEvent(merged, "work-a"));
            assertIndexOrder(merged, "work-p", "work-a", "filler-p", "current-p");

            int workPair = ConversationWindow.estimateTokens(
                    List.of(findByEvent(merged, "work-p"), findByEvent(merged, "work-a")), "", List.of());
            int tail = ConversationWindow.estimateTokens(
                    List.of(findByEvent(merged, "filler-p"), findByEvent(merged, "current-p")), "", List.of());
            int budget = workPair + tail + 8;

            var window = query.queryWindow(conversation, "", List.of(), budget, 32_000);
            assertTrue(window.stream().anyMatch(row -> contains(row, "work-p")));
            query.guardModelRequest(window, conversation, "", List.of(), budget);
            assertFalse(window.stream().anyMatch(row -> contains(row, "pad-p0")));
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

    private static void assertIndexOrder(List<ChatMessage> messages, String... eventIds) {
        int last = -1;
        for (String eventId : eventIds) {
            int index = indexOf(messages, eventId);
            assertTrue("missing " + eventId, index >= 0);
            assertTrue(eventId + " should follow timeline", index > last);
            last = index;
        }
    }

    private static int indexOf(List<ChatMessage> messages, String eventId) {
        for (int i = 0; i < messages.size(); i++) {
            if (contains(messages.get(i), eventId)) return i;
        }
        return -1;
    }

    private static int countEvent(List<ChatMessage> messages, String eventId) {
        int count = 0;
        for (ChatMessage row : messages) {
            if (contains(row, eventId)) count++;
        }
        return count;
    }

    private static ChatMessage findByEvent(List<ChatMessage> messages, String eventId) {
        for (ChatMessage row : messages) {
            if (contains(row, eventId)) return row;
        }
        throw new AssertionError("missing " + eventId);
    }

    private static boolean contains(ChatMessage row, String eventId) {
        return row != null && row.getWireEventIds() != null && row.getWireEventIds().contains(eventId);
    }

    private static PublicChatTurn turn(String playerId, String assistantId, String text) {
        return new PublicChatTurn(
                new PublicChatLine(playerId, "t", "A", text),
                new PublicChatLine(assistantId, "t", null, "ack"),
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

    private static ChatJournal journal(PublicChatSession session) throws Exception {
        var field = PublicChatSession.class.getDeclaredField("journal");
        field.setAccessible(true);
        return (ChatJournal) field.get(session);
    }

    private static void archiveTurn(TranscriptStore store, ChatJournal journal, PublicChatTurn turn)
            throws Exception {
        var user = turn.getPlayer();
        store.appendPublic(
                new Message(
                        user.getUuid(),
                        "user",
                        List.of(new TextBlock("<" + user.getSender() + "> " + user.getText()))),
                user.getPlayerUuid());
        var reply = turn.getAssistant();
        store.appendPublic(new Message(reply.getUuid(), "assistant", List.of(new TextBlock(reply.getText()))));
        long size = store.size();
        var checkpoint = new ChatCheckpoint(
                size,
                ChatJournal.digest(store.boundary(size)),
                journal.lastId(),
                "",
                List.of(),
                List.of());
        journal.archive(List.of(turn), checkpoint);
    }
}