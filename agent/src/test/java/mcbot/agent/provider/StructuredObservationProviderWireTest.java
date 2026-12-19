package mcbot.agent.provider;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import java.util.List;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.runtime.StructuredObservationDelivery;
import mcbot.agent.context.domain.StructuredObservationPack;
import mcbot.agent.context.domain.StructuredObservationPack.ThreatRow;
import mcbot.agent.provider.domain.ModelImage;
import org.junit.Test;

public class StructuredObservationProviderWireTest {

    @Test
    public void openAiWireKeepsFactsAndOmitsUnauthorizedImage() throws Exception {
        assertWireHasFactsNoImage(wireForPack(samplePack()));
    }

    @Test
    public void googleWireKeepsFactsAndOmitsUnauthorizedImage() throws Exception {
        var wire = wireForPack(samplePack());
        JsonObject body = new JsonObject();
        var rows = GoogleHttpClientTestSupport.contents(body, wire);
        String text = rows.toString();
        assertTrue(text.contains("structured_observation"));
        assertTrue(text.contains("UNKNOWN"));
        assertFalse(text.contains("inlineData"));
    }

    @Test
    public void claudeWireKeepsFactsAndOmitsUnauthorizedImage() throws Exception {
        var wire = wireForPack(samplePack());
        JsonObject body = new JsonObject();
        String text = ClaudeHttpClientTestSupport.messages(body, wire).toString();
        assertTrue(text.contains("structured_observation"));
        assertFalse(text.contains("\"type\":\"image\""));
    }

    @Test
    public void providerBodyShowsSubjectKeyBesideDisplacement() {
        var pack = new StructuredObservationPack(StructuredObservationPack.DELIVERY_STRUCTURED_FIRST, null,
                List.of(new ThreatRow(null, "UNKNOWN", null, null, null, null, null, null, null,
                        "minecraft:spider", 2L, null, null)),
                null, null, null,
                new StructuredObservationPack.PredictionSection(null, null, List.of(
                        new StructuredObservationPack.SubjectForecast(null, "minecraft:sheep", 2, null,
                                List.of(-0.1, 0., 0.), "available", null, 4,
                                List.of(0L, 4L, 8L), 100L, 108L, 112L, "continuous_history", "unverified",
                                List.of(-0.4, 0., 0.)))),
                null);
        var body = ProviderHttpSupport.chatMessagesJson(wireForPack(pack), false).toString();
        assertTrue(body.contains("minecraft:sheep"));
        assertTrue(body.contains("-0.4"));
    }

    @Test
    public void turnZeroUserRowProjectsThreatModeIntoProviderBody() {
        var pack = samplePack();
        var user = new ChatMessage();
        user.setRole("user");
        user.setContent("look around");
        var wire = StructuredObservationDelivery.withTurnZeroFacts(List.of(user), pack,
                mcbot.agent.runtime.ObservationDeliveryRollback.NONE);
        var rows = ProviderHttpSupport.chatMessagesJson(StructuredObservationDelivery.wireCopy(wire), false);
        String body = rows.toString();
        assertTrue(body.contains("structured_observation"));
        assertTrue(body.contains("UNKNOWN"));
        assertFalse(body.contains("image_url"));
    }

  @Test
    public void summaryPathNeverEmbedsProviderImage() throws Exception {
        var wire = wireForPack(samplePack());
        var support = new ProviderHttpSupport(null, 64, new ModelImage(new byte[] {1, 2, 3}, "cap"));
        var rows = ProviderHttpSupport.chatMessagesJson(wire, false);
        assertFalse(rows.toString().contains("image_url"));
    }

    private static List<ChatMessage> wireForPack(StructuredObservationPack pack) {
        var receipt = new ChatMessage();
        receipt.setRole("tool");
        receipt.setContent("{}");
        receipt.setStructuredObservation(pack);
        return StructuredObservationDelivery.wireCopy(List.of(receipt));
    }

    private static StructuredObservationPack samplePack() {
        return new StructuredObservationPack(StructuredObservationPack.DELIVERY_STRUCTURED_FIRST, null,
                List.of(new ThreatRow(null, "UNKNOWN", null, null, null, null, null, null, null,
                        "minecraft:spider", 2L, null, null)),
                null, null, null, null, null);
    }

    private static void assertWireHasFactsNoImage(List<ChatMessage> wire) {
        var rows = ProviderHttpSupport.chatMessagesJson(wire, false);
        String body = rows.toString();
        assertTrue(body.contains("structured_observation"));
        assertTrue(body.contains("UNKNOWN"));
        assertFalse(body.contains("image_url"));
    }
}