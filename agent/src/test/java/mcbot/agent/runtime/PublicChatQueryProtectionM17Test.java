package mcbot.agent.runtime;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.PublicChatProjection;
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

/** M1.7 — recovered WORK rows sort before later live conversation by turn timeline. */
public class PublicChatQueryProtectionM17Test extends AgentTest {
    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void recoveredWorkSortsBeforeLaterConversationSlice() throws Exception {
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
            PublicChatTurn early = turn("early-p", "early-a", "earlier chatter");
            PublicChatTurn work = turn("work-p", "work-a", "dependency evidence");
            PublicChatTurn filler = turn("filler-p", "filler-a", "recent context");
            injectTurns(session, List.of(early, work, filler));

            var frame = new PublicChatFrame(
                    new PublicChatLine("current-p", null, "Dev", "now"),
                    "",
                    List.of(early, work, filler),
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
            conversation.addAll(PublicChatProjection.history(filler));
            conversation.add(PublicChatProjection.current(frame.getCurrent(), frame.getSummary(), null));

            List<ChatMessage> merged = session.conversationSnapshotForProtection(conversation, frame);
            assertIndexOrder(merged, "work-p", "work-a", "filler-p", "current-p");
            assertEquals(1, countEvent(merged, "work-p"));
            assertEquals(1, countEvent(merged, "work-a"));

            int budget = 50_000;
            var window = query.queryWindow(conversation, "", List.of(), budget, 32_000);
            assertIndexOrder(window, "work-p", "filler-p", "current-p");
            query.guardModelRequest(window, conversation, "", List.of(), budget);
        }
    }

    @Test
    public void recoveredWorkBeforeCurrentWhenConversationIsOnlyPlayerLine() throws Exception {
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
            PublicChatTurn work = turn("work-p", "work-a", "blueprint");
            PublicChatTurn filler = turn("filler-p", "filler-a", "noise");
            injectTurns(session, List.of(work, filler));

            var frame = new PublicChatFrame(
                    new PublicChatLine("current-p", null, "Dev", "now"),
                    "",
                    List.of(work, filler),
                    "",
                    0);
            var conversation = new ArrayList<ChatMessage>();
            conversation.add(PublicChatProjection.current(frame.getCurrent(), frame.getSummary(), null));

            List<ChatMessage> merged = session.conversationSnapshotForProtection(conversation, frame);
            assertTrue(indexOf(merged, "work-p") >= 0);
            assertTrue(indexOf(merged, "current-p") > indexOf(merged, "work-a"));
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