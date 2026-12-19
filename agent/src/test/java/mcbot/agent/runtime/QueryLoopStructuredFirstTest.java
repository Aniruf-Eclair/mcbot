package mcbot.agent.runtime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.runtime.domain.QueryLoopResult;
import mcbot.agent.context.domain.StructuredObservationPack;
import mcbot.agent.context.domain.StructuredObservationPack.ThreatRow;
import mcbot.agent.runtime.domain.ToolImage;
import mcbot.agent.runtime.enums.QueryTerminalReason;
import mcbot.agent.runtime.port.QueryToolExecutor;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.mcp.catalog.domain.ToolDefinition;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class QueryLoopStructuredFirstTest {

    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void turnZeroRequestCarriesPassiveFactsWithoutScreenshot() throws Exception {
        var screenshots = new AtomicInteger();
        QueryToolExecutor executor = new QueryToolExecutor() {
            private StructuredObservationPack loaded;

            @Override public String execute(String name, Map<String, Object> arguments) { return "observed"; }

            @Override public void prepareAuthorizedPassiveObservation(UUID speaker) { loaded = structuredPack(); }

            @Override public ModelImage initialImage(UUID speaker) {
                screenshots.incrementAndGet();
                return null;
            }

            @Override public StructuredObservationPack structuredObservationPack() { return loaded; }

            @Override public boolean structuredFirstDelivery() { return loaded != null; }
        };
        var sawOnFirstSend = new AtomicInteger();
        QueryModelClient model = new QueryModelClient() {
            @Override public boolean supportsImageInput() { return true; }

            @Override public ModelTurn complete(String system, List<ChatMessage> conversation,
                    List<ToolDefinition> tools, ModelImage image) {
                assertEquals(0, screenshots.get());
                assertTrue(image == null);
                return complete(system, conversation);
            }

            @Override public ModelTurn complete(String system, List<ChatMessage> conversation) {
                if (sawOnFirstSend.incrementAndGet() == 1) {
                    var wire = StructuredObservationDelivery.wireCopy(conversation);
                    assertTrue(wire.get(0).getContent().contains("CURRENT_CONFIRMED"));
                    assertTrue(wire.get(0).getContent().contains("<structured_observation>"));
                    var turn = new ModelTurn();
                    turn.setText("done");
                    return turn;
                }
                throw new AssertionError("unexpected model call");
            }
        };
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            runLoop(root.transcript(), executor, model);
        }
    }

    @Test
    public void structuredFirstNeverCallsTakeImageWhenFuturePending() throws Exception {
        var takeImages = new AtomicInteger();
        var renders = new AtomicInteger();
        var pack = structuredPack();
        QueryToolExecutor executor = new QueryToolExecutor() {
            @Override public String execute(String name, Map<String, Object> arguments) { return "observed"; }

            @Override public StructuredObservationPack structuredObservationPack() { return pack; }

            @Override public boolean structuredFirstDelivery() { return true; }

            @Override public ToolImage takeImage(String receipt) {
                takeImages.incrementAndGet();
                renders.incrementAndGet();
                CompletableFuture<Object> pending = new CompletableFuture<>();
                return new ToolImage(new ModelImage(new byte[] {1, 2, 3}, "legend"), "short");
            }
        };
        QueryModelClient model = structuredFirstModel(pack);
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = runLoop(root.transcript(), executor, model);
            assertEquals(QueryTerminalReason.COMPLETED, result.getReason());
            assertEquals(0, takeImages.get());
            assertEquals(0, renders.get());
        }
    }

    @Test
    public void nullRendererStillSendsStructuredFacts() throws Exception {
        var pack = structuredPack();
        QueryToolExecutor executor = new QueryToolExecutor() {
            @Override public String execute(String name, Map<String, Object> arguments) { return "observed"; }
            @Override public StructuredObservationPack structuredObservationPack() { return pack; }
            @Override public boolean structuredFirstDelivery() { return true; }
            @Override public boolean offersImageEvidence() { return false; }
        };
        var sawFacts = new AtomicInteger();
        var calls = new AtomicInteger();
        QueryModelClient model = new QueryModelClient() {
            @Override public boolean supportsImageInput() { return false; }
            @Override public ModelTurn complete(String system, List<ChatMessage> conversation) {
                int n = calls.incrementAndGet();
                if (n == 1) {
                    var turn = new ModelTurn();
                    var call = new ToolCall();
                    call.setId("c1");
                    call.setName("perception");
                    turn.setToolCalls(List.of(call));
                    return turn;
                }
                sawFacts.incrementAndGet();
                assertTrue(conversation.get(conversation.size() - 1).getContent().contains("CURRENT_CONFIRMED"));
                var turn = new ModelTurn();
                turn.setText("ok");
                return turn;
            }
        };
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            runLoop(root.transcript(), executor, model);
            assertEquals(1, sawFacts.get());
        }
    }

    @Test
    public void laterOrdinaryToolCannotRestoreImageWait() throws Exception {
        var threat = deliveryPack("minecraft:husk", StructuredObservationPack.DELIVERY_STRUCTURED_FIRST);
        var ordinary = deliveryPack("minecraft:sheep", StructuredObservationPack.DELIVERY_ORDINARY);
        var step = new AtomicInteger();
        var takeImages = new AtomicInteger();
        var flag = new AtomicBoolean();
        var pack = new AtomicReference<StructuredObservationPack>();
        QueryToolExecutor executor = new QueryToolExecutor() {
            @Override public String execute(String name, Map<String, Object> arguments) {
                if (step.incrementAndGet() == 1) {
                    pack.set(threat);
                    flag.set(true);
                    return "{\"husk\":1}";
                }
                pack.set(ordinary);
                flag.set(false);
                return "{\"sheep\":1}";
            }

            @Override public StructuredObservationPack structuredObservationPack() { return pack.get(); }

            @Override public boolean structuredFirstDelivery() { return flag.get(); }

            @Override public boolean offersImageEvidence() { return true; }

            @Override public ToolImage takeImage(String receipt) {
                takeImages.incrementAndGet();
                return new ToolImage(new ModelImage(new byte[] {1}, "cap"), "short");
            }
        };
        var calls = new AtomicInteger();
        QueryModelClient model = new QueryModelClient() {
            @Override public boolean supportsImageInput() { return true; }

            @Override public ModelTurn complete(String system, List<ChatMessage> conversation,
                    List<ToolDefinition> tools, ModelImage image) {
                throw new AssertionError("ordinary image wait ran after an earlier structured-first receipt");
            }

            @Override public ModelTurn complete(String system, List<ChatMessage> conversation) {
                if (calls.incrementAndGet() == 1) {
                    var turn = new ModelTurn();
                    turn.setToolCalls(List.of(toolCall("a", "visible"), toolCall("b", "inventory")));
                    return turn;
                }
                assertFalse(flag.get());
                assertEquals(0, takeImages.get());
                String joined = conversation.stream().map(ChatMessage::getContent).reduce("", String::concat);
                assertTrue(joined.contains("minecraft:husk"));
                assertTrue(joined.contains("minecraft:sheep"));
                assertTrue(joined.contains(StructuredObservationPack.DELIVERY_STRUCTURED_FIRST));
                var done = new ModelTurn();
                done.setText("done");
                return done;
            }
        };
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = runLoop(root.transcript(), executor, model);
            assertEquals(QueryTerminalReason.COMPLETED, result.getReason());
            assertEquals(0, takeImages.get());
            assertEquals(2, calls.get());
        }
    }

    @Test
    public void clearAssociationOnAbort() throws Exception {
        var cleared = new AtomicInteger();
        QueryToolExecutor executor = new QueryToolExecutor() {
            @Override public String execute(String name, Map<String, Object> arguments) { return "x"; }
            @Override public void clearObservationAssociation() { cleared.incrementAndGet(); }
        };
        QueryModelClient model = (system, conversation) -> {
            var turn = new ModelTurn();
            turn.setText("done");
            return turn;
        };
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty()).transcript(root.transcript())
                    .userText("go").toolExecutor(executor).modelClient(model).aborted(() -> true).build());
            assertEquals(1, cleared.get());
        }
    }

    private static QueryLoopResult runLoop(TranscriptStore transcript, QueryToolExecutor executor,
            QueryModelClient model) throws Exception {
        return QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty()).transcript(transcript)
                .userText("look").toolExecutor(executor).modelClient(model).maxTurns(4).build());
    }

    private static QueryModelClient structuredFirstModel(StructuredObservationPack pack) {
        var calls = new AtomicInteger();
        return new QueryModelClient() {
            @Override public boolean supportsImageInput() { return true; }
            @Override public ModelTurn complete(String system, List<ChatMessage> conversation,
                    List<ToolDefinition> tools, ModelImage image) {
                assertFalse("structured-first must not attach new image", image != null);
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
                assertTrue(conversation.get(conversation.size() - 1).getContent().contains("<structured_observation>"));
                var done = new ModelTurn();
                done.setText("done");
                return done;
            }
        };
    }

    private static ToolCall toolCall(String id, String name) {
        var call = new ToolCall();
        call.setId(id);
        call.setName(name);
        return call;
    }

    private static StructuredObservationPack deliveryPack(String type, String delivery) {
        return new StructuredObservationPack(delivery, null,
                List.of(new ThreatRow(null, "CURRENT_CONFIRMED", 10, null, null, null, null, null, null,
                        type, 1L, null, null)),
                null, null, null, null, null);
    }

    private static StructuredObservationPack structuredPack() {
        return new StructuredObservationPack(StructuredObservationPack.DELIVERY_STRUCTURED_FIRST, null,
                List.of(new ThreatRow(null, "CURRENT_CONFIRMED", 10, null, null, null, null, null, null,
                        "minecraft:husk", 1L, null, null)),
                null, null, null, null, null);
    }
}