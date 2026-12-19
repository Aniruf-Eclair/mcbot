package mcbot.agent.runtime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.runtime.QuerySkills;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.StructuredObservationPack;
import mcbot.agent.context.domain.StructuredObservationPack.ThreatRow;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.runtime.domain.QueryLoopResult;
import mcbot.agent.runtime.domain.ToolImage;
import mcbot.agent.runtime.enums.QueryTerminalReason;
import mcbot.agent.runtime.port.QueryToolExecutor;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.common.contrib.ToolContributionIndex.Group;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class QueryLoopObservationRollbackTest {

    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void ordinaryImageRollbackKeepsStructuredFactsWithoutImage() throws Exception {
        var pack = highThreatPack();
        var images = new AtomicInteger();
        QueryToolExecutor executor = rollbackExecutor(ObservationDeliveryRollback.ORDINARY_IMAGES, pack, images);
        var attached = new AtomicReference<ModelImage>();
        var wire = new AtomicReference<List<ChatMessage>>();
        QueryModelClient model = perceptionThenReply(wire, attached, true);
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = runLoop(root.transcript(), executor, model);
            assertEquals(QueryTerminalReason.COMPLETED, result.getReason());
            assertEquals(0, images.get());
            assertEquals(null, attached.get());
            assertTrue(lastToolBody(wire).contains("<structured_observation>"));
            assertTrue(lastToolBody(wire).contains("CURRENT_CONFIRMED"));
        }
    }

    @Test
    public void fullRollbackUsesPlainToolPathWithoutStructuredMarker() throws Exception {
        var pack = highThreatPack();
        var images = new AtomicInteger();
        QueryToolExecutor executor = rollbackExecutor(ObservationDeliveryRollback.FULL, pack, images);
        var attached = new AtomicReference<ModelImage>();
        var wire = new AtomicReference<List<ChatMessage>>();
        QueryModelClient model = perceptionThenReply(wire, attached, true);
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            runLoop(root.transcript(), executor, model);
            assertEquals(0, images.get());
            assertFalse(anyMessage(wire).contains("<structured_observation>"));
            assertFalse(anyMessage(wire).contains("structured_first"));
        }
    }

    @Test
    public void fullRollbackReserveDoesNotUseStructuredPlaceholder() throws Exception {
        var tools = List.of(perceptionTool());
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var skills = new QuerySkills(tools, QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                    .transcript(root.transcript()).userText("hi").build());
            ToolCallRunner runner = new ToolCallRunner(assistantWithPerception(), tools, skills, null, "hi");
            runner.reserve(List.of(user("look")), "sys", tools, 8000, ObservationDeliveryRollback.FULL);
            var receipts = runner.run((name, args) -> "{\"ok\":true}", () -> false, null, null);
            assertEquals(1, receipts.size());
            assertFalse(receipts.get(0).getContent().contains("structured_first"));
            assertFalse(receipts.get(0).getContent().contains("<structured_observation>"));
        }
    }

    private static QueryLoopResult runLoop(TranscriptStore transcript, QueryToolExecutor executor, QueryModelClient model)
            throws Exception {
        return QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty()).transcript(transcript)
                .userText("look").toolExecutor(executor).modelClient(model).maxTurns(4).build());
    }

    private static QueryToolExecutor rollbackExecutor(ObservationDeliveryRollback rollback,
            StructuredObservationPack pack, AtomicInteger takeImages) {
        return new QueryToolExecutor() {
            @Override public String execute(String name, Map<String, Object> arguments) { return "{\"seen\":true}"; }

            @Override public StructuredObservationPack structuredObservationPack() { return pack; }

            @Override public boolean structuredFirstDelivery() { return pack.structuredFirst(); }

            @Override public ObservationDeliveryRollback observationDeliveryRollback() { return rollback; }

            @Override public ToolImage takeImage(String receipt) {
                takeImages.incrementAndGet();
                return new ToolImage(new ModelImage(new byte[] {9}, "cap"), "short");
            }
        };
    }

    private static StructuredObservationPack highThreatPack() {
        return new StructuredObservationPack(StructuredObservationPack.DELIVERY_STRUCTURED_FIRST, null,
                List.of(new ThreatRow(null, "CURRENT_CONFIRMED", 10, null, null, null, null, null, null,
                        "minecraft:husk", 1L, null, null)),
                null, null, null, null, null);
    }

    private static QueryModelClient perceptionThenReply(AtomicReference<List<ChatMessage>> wire,
            AtomicReference<ModelImage> image, boolean supportsImages) {
        var calls = new AtomicInteger();
        return new QueryModelClient() {
            @Override public boolean supportsImageInput() { return supportsImages; }

            @Override public ModelTurn complete(String system, List<ChatMessage> conversation, List<ToolDefinition> tools,
                    ModelImage modelImage) {
                image.set(modelImage);
                return complete(system, conversation);
            }

            @Override public ModelTurn complete(String system, List<ChatMessage> conversation) {
                if (calls.incrementAndGet() == 1) {
                    var turn = new ModelTurn();
                    var call = new ToolCall();
                    call.setId("c1");
                    call.setName("perception");
                    turn.setToolCalls(List.of(call));
                    return turn;
                }
                wire.set(conversation);
                var done = new ModelTurn();
                done.setText("done");
                return done;
            }
        };
    }

    private static String lastToolBody(AtomicReference<List<ChatMessage>> wire) {
        if (wire.get() == null) return "";
        for (int i = wire.get().size() - 1; i >= 0; i--) {
            var row = wire.get().get(i);
            if ("tool".equals(row.getRole())) return row.getContent();
        }
        return "";
    }

    private static String anyMessage(AtomicReference<List<ChatMessage>> wire) {
        if (wire.get() == null) return "";
        var joined = new StringBuilder();
        for (ChatMessage row : wire.get()) {
            if (row.getContent() != null) joined.append(row.getContent());
        }
        return joined.toString();
    }

    private static ChatMessage user(String text) {
        var message = new ChatMessage();
        message.setRole("user");
        message.setContent(text);
        return message;
    }

    private static ChatMessage assistantWithPerception() {
        var assistant = new ChatMessage();
        assistant.setRole("assistant");
        var call = new ToolCall();
        call.setId("x");
        call.setName("perception");
        assistant.setToolCalls(List.of(call));
        return assistant;
    }

    private static ToolDefinition perceptionTool() {
        return new ToolDefinition("perception", "Scene", Group.SENSE, ToolCapability.PERCEPTION, Map.of(), null, null);
    }
}