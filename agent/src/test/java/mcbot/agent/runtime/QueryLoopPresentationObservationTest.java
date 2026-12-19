package mcbot.agent.runtime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.StructuredObservationPack;
import mcbot.agent.context.domain.StructuredObservationPack.Observation;
import mcbot.agent.context.domain.StructuredObservationPack.SubjectForecast;
import mcbot.agent.context.domain.StructuredObservationPack.ThreatRow;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.runtime.domain.ToolImage;
import mcbot.agent.runtime.port.QueryToolExecutor;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.mcp.catalog.domain.ToolDefinition;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Ordinary image compaction must keep the structured pack pinned on the tool receipt. */
public class QueryLoopPresentationObservationTest {

    private static final String PNG =
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGP4z8AAAAMBAQDJ/pLvAAAAAElFTkSuQmCC";
    private static final String FULL_RECEIPT = "full visual receipt " + "x".repeat(64);

    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void presentationKeepsForecastWhenThreatsAreEmpty() throws Exception {
        var pack = new StructuredObservationPack(StructuredObservationPack.DELIVERY_ORDINARY,
                new Observation("8-observation", "minecraft:overworld", 108L, 8L, null, null, null, null, null),
                List.of(), null, null, null,
                new StructuredObservationPack.PredictionSection(null, null, List.of(
                        new SubjectForecast(null, "minecraft:player", null, List.of(5.2, 0d, 0d),
                                List.of(-0.1, 0d, 0d), "available", null, 4, List.of(0L, 4L, 8L), 100L, 108L, 112L,
                                "continuous_history", "unverified", List.of(-0.4, 0d, 0d)))),
                null);
        present(pack, sent -> {
            assertNotNull(sent.getThreats());
            assertTrue(sent.getThreats().isEmpty());
            assertEquals("minecraft:player", sent.getPrediction().getSubjects().get(0).getTypeKey());
            assertEquals(Integer.valueOf(4), sent.getPrediction().getSubjects().get(0).getHorizonTicks());
        });
    }

    @Test
    public void presentationKeepsHighThreatPack() throws Exception {
        var pack = new StructuredObservationPack(StructuredObservationPack.DELIVERY_ORDINARY,
                new Observation("8-observation", "minecraft:overworld", 108L, 8L, null, null, null, null, null),
                List.of(new ThreatRow(1, "CURRENT_CONFIRMED", 90, 3.5, List.of(1d, 0d, 0d), null, null, null,
                        "ref-husk", "minecraft:husk", 108L, 108L, true)),
                null, null, null, null, null);
        present(pack, sent -> {
            assertEquals("CURRENT_CONFIRMED", sent.getThreats().get(0).getMode());
            assertEquals(Integer.valueOf(90), sent.getThreats().get(0).getRiskScore());
            assertEquals("minecraft:husk", sent.getThreats().get(0).getTypeKey());
        });
    }

    private void present(StructuredObservationPack pack, Consumer<StructuredObservationPack> check) throws Exception {
        var image = new ModelImage(Base64.getDecoder().decode(PNG), "legend");
        var calls = new AtomicInteger();
        QueryToolExecutor executor = new QueryToolExecutor() {
            @Override public String execute(String name, Map<String, Object> arguments) {
                return FULL_RECEIPT;
            }

            @Override public StructuredObservationPack structuredObservationPack() {
                return pack;
            }

            @Override public ToolImage takeImage(String receipt) {
                return new ToolImage(image, "short");
            }
        };
        QueryModelClient model = new QueryModelClient() {
            @Override public boolean supportsImageInput() { return true; }

            @Override public ModelTurn complete(String system, List<ChatMessage> conversation) {
                assertEquals(1, calls.incrementAndGet());
                var call = new ToolCall();
                call.setId("view-1");
                call.setName("view");
                var turn = new ModelTurn();
                turn.setToolCalls(List.of(call));
                return turn;
            }

            @Override public ModelTurn complete(String system, List<ChatMessage> conversation,
                    List<ToolDefinition> tools, ModelImage attached) {
                assertEquals(2, calls.incrementAndGet());
                assertNotNull(attached);
                var providerMessage = conversation.get(conversation.size() - 1);
                assertTrue(providerMessage.getContent().startsWith("short"));
                assertTrue(providerMessage.getContent().contains("<structured_observation>"));
                var sent = providerMessage.getStructuredObservation();
                assertNotNull(sent);
                check.accept(sent);
                var turn = new ModelTurn();
                turn.setText("done");
                return turn;
            }
        };
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty()).transcript(root.transcript())
                    .userText("look").toolExecutor(executor).modelClient(model).maxTurns(3).build());
        }
        assertEquals(2, calls.get());
    }
}
