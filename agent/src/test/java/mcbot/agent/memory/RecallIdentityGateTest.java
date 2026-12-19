package mcbot.agent.memory;

import static org.junit.Assert.*;

import java.util.Set;
import java.util.UUID;
import mcbot.agent.context.domain.PublicChatLine;
import org.junit.Test;

public class RecallIdentityGateTest {
    private static final UUID ALICE = UUID.randomUUID();
    private static final UUID BOB = UUID.randomUUID();

    @Test
    public void renameKeepsOwnershipViaUuid() {
        var current = line("c", "Renamed", ALICE, "还记得我吗");
        var archived = line("a", "Alice", ALICE, "原话-0");
        assertTrue(RecallIdentityGate.own(current, archived));
        assertFalse(RecallIdentityGate.skipArchivedPlayerTurn(current, archived));
    }

    @Test
    public void impersonationSkipsWhenDisplayNameMatchesOtherUuid() {
        var current = line("c", "Alice", BOB, "原话是什么");
        var archived = line("a", "Alice", ALICE, "原话-0");
        assertFalse(RecallIdentityGate.own(current, archived));
        assertTrue(RecallIdentityGate.skipArchivedPlayerTurn(current, archived));
    }

    @Test
    public void namedQueryAllowsThirdPartyLocationRecall() {
        var current = line("c", "Bob", BOB, "Dev 的冰原灯塔");
        var archived = line("a", "Dev", UUID.randomUUID(), "冰原灯塔");
        Set<String> query = RecallCandidateScorer.queryTerms(current);
        assertTrue(RecallIdentityGate.namedInQuery(query, RecallIdentityGate.lowerText(current), archived));
        assertTrue(RecallIdentityGate.offerVisible(
                current, archived, query, RecallIdentityGate.lowerText(current), false, "冰原灯塔", "location", false));
    }

    @Test
    public void locationKindVisibleWithoutNamedWhenNotPersonal() {
        var current = line("c", "Bob", BOB, "火柴盒基地在哪");
        var archived = line("a", "Dev", UUID.randomUUID(), "火柴盒基地在东边");
        Set<String> query = RecallCandidateScorer.queryTerms(current);
        assertTrue(RecallIdentityGate.offerVisible(
                current,
                archived,
                query,
                RecallIdentityGate.lowerText(current),
                false,
                "火柴盒基地在东边",
                "location",
                false));
    }

    private static PublicChatLine line(String id, String sender, UUID uuid, String text) {
        return new PublicChatLine(id, "1700000000000", sender, text, uuid);
    }
}