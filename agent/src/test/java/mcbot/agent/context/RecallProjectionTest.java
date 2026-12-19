package mcbot.agent.context;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;

import java.util.List;
import mcbot.agent.context.domain.PublicChatAction;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.RecallHit;
import mcbot.agent.context.domain.RecallParam;
import mcbot.agent.context.domain.SegmentSummary.Item;
import org.junit.Test;

public class RecallProjectionTest extends AgentTest {
    private final PublicChatLine player = new PublicChatLine("p", "t1", "Dev", "原始问题");

    @Test
    public void budgetsTheExactCitationWithoutMutatingTheRecalledEvidence() {
        var turn = new PublicChatTurn(player, new PublicChatLine("a", "t2", null, "仓库在山上"), false);
        var quote = new Item("p", "assistant", "location", "仓库", "仓库在山上");
        var hits = List.of(new RecallHit("page", turn, quote, "旧摘要"));
        String citation = """
                [{"archive_id":"page","message_id":"a","time":"t2","source":"assistant","player_message_id":"p",\
                "to_player":"Dev","kind":"location","subject":"仓库","quote":"仓库在山上"}]""";
        String full = citation.replace("}]", ",\"summary\":\"旧摘要\"}]");
        assertEquals("", render(hits, citation.length() - 1));
        assertEquals(citation, render(hits, citation.length()));
        assertEquals(citation, render(hits, full.length() - 1));
        assertEquals(full, render(hits, full.length()));
    }

    @Test
    public void actionEvidenceNeverReplaysTheOriginalRequestAsAnInstruction() {
        var outcome = new PublicChatAction(1, "perception", "SUCCESS", null);
        var turn = new PublicChatTurn(player, new PublicChatLine("a", "t2", null, ""), false, List.of(outcome), true);
        var hits = List.of(new RecallHit("page", turn, null, null));
        String expected = """
                [{"kind":"history_actions","sender":"Dev","message_id":"p","time":"t1",\
                "actions":[{"sequence":1,"tool":"perception","status":"SUCCESS"}],"archive_id":"page"}]""";
        assertEquals(expected, render(hits, expected.length()));
        assertEquals("", render(hits, expected.length() - 1));
    }

    private String render(List<RecallHit> hits, int budget) {
        return RecallProjection.render(new RecallParam(player, budget, String::length), hits);
    }
}
