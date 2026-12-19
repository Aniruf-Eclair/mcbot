package mcbot.agent.runtime;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.List;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.exception.AgentException;
import mcbot.agent.context.domain.StructuredObservationPack;
import mcbot.agent.context.domain.StructuredObservationPack.SectionStatus;
import mcbot.agent.context.domain.StructuredObservationPack.ThreatRow;
import org.junit.Test;

public class StructuredObservationDeliveryTest {

    @Test
    public void windowShrinkKeepsMustKeepThreatFields() {
        var pack = packWithThreat();
        var receipt = new ChatMessage();
        receipt.setRole("tool");
        receipt.setContent("{\"visible\":[]}");
        StructuredObservationDelivery.pin(receipt, pack);
        receipt.setContent(ToolReceiptPreview.plain("{\"visible\":[]}" + "x".repeat(8_000), 256));
        StructuredObservationDelivery.assertMustKeepPresent(pack, receipt.getStructuredObservation());
        var wire = StructuredObservationDelivery.wireCopy(List.of(user("u"), receipt));
        assertTrue(wire.get(1).getContent().contains("CURRENT_CONFIRMED"));
        assertTrue(wire.get(1).getContent().contains("ref-1"));
    }

    @Test
    public void minimumPackDroppedUsesBudgetFailure() {
        var pack = packWithThreat();
        var receipt = new ChatMessage();
        receipt.setRole("tool");
        receipt.setContent("x".repeat(20_000));
        StructuredObservationDelivery.pin(receipt, pack);
        var conversation = List.of(user("u"), receipt);
        assertThrows(AgentException.class,
                () -> StructuredObservationDelivery.requireMustKeepFits(conversation, "sys".repeat(5_000), List.of(), 200));
    }

    @Test
    public void wireCopyEmbedsFactsWithoutImage() {
        var pack = packWithThreat();
        var receipt = new ChatMessage();
        receipt.setRole("tool");
        receipt.setContent("{}");
        StructuredObservationDelivery.pin(receipt, pack);
        var wire = StructuredObservationDelivery.wireCopy(List.of(receipt)).get(0).getContent();
        assertTrue(wire.contains("<structured_observation>"));
        assertTrue(wire.contains("CURRENT_CONFIRMED"));
    }

    private static ChatMessage user(String text) {
        var message = new ChatMessage();
        message.setRole("user");
        message.setContent(text);
        return message;
    }

    private static StructuredObservationPack packWithThreat() {
        return new StructuredObservationPack(StructuredObservationPack.DELIVERY_STRUCTURED_FIRST, null,
                List.of(new ThreatRow(1, "CURRENT_CONFIRMED", 42, 8.5, List.of(1d, 0d, 2d), List.of(0.1, 0d, 0d),
                        99L, "measured", "ref-1", "minecraft:zombie", 99L, null, null)),
                new SectionStatus("not_available", "no_aligned_continuous_samples"),
                new SectionStatus("not_sampled", null),
                new StructuredObservationPack.SelfItemsSection("not_sampled", null, null, null, List.of()),
                new StructuredObservationPack.PredictionSection("unavailable", "no_history", List.of()),
                null);
    }
}