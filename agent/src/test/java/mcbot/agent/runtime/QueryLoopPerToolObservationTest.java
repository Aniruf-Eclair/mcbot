package mcbot.agent.runtime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.StructuredObservationPack;
import mcbot.agent.context.domain.StructuredObservationPack.ThreatRow;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.runtime.enums.QueryTerminalReason;
import mcbot.agent.runtime.port.QueryToolExecutor;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.mcp.catalog.domain.ToolDefinition;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class QueryLoopPerToolObservationTest {

    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void eachToolReceiptKeepsItsOwnStructuredPackInTheNextRequest() throws Exception {
        var zombie = pack("minecraft:zombie", "CURRENT_CONFIRMED", 11L);
        var inventory = pack("minecraft:apple", "not_sampled", 12L);
        var body = pack("minecraft:player", "not_sampled", 13L);
        var modelCalls = new AtomicInteger();
        var executions = new AtomicInteger();
        QueryToolExecutor executor = new QueryToolExecutor() {
            @Override public String execute(String name, Map<String, Object> arguments) {
                executions.incrementAndGet();
                return switch (name) {
                    case "visible" -> "{\"zombie\":1}";
                    case "inventory" -> "{\"items\":[]}";
                    case "body" -> "{\"hp\":20}";
                    default -> "{}";
                };
            }

            @Override public StructuredObservationPack structuredObservationPack() {
                return switch (executions.get()) {
                    case 1 -> zombie;
                    case 2 -> inventory;
                    default -> body;
                };
            }

            @Override public boolean structuredFirstDelivery() { return true; }
        };
        var sawAllPacks = new AtomicInteger();
        QueryModelClient model = new QueryModelClient() {
            @Override public ModelTurn complete(String system, List<ChatMessage> conversation) {
                if (modelCalls.incrementAndGet() == 1) {
                    var turn = new ModelTurn();
                    turn.setToolCalls(List.of(call("t1", "visible"), call("t2", "inventory"), call("t3", "body")));
                    return turn;
                }
                var wire = StructuredObservationDelivery.wireCopy(conversation);
                String joined = wire.stream().map(ChatMessage::getContent).reduce("", String::concat);
                assertTrue(joined.contains("minecraft:zombie"));
                assertTrue(joined.contains("minecraft:apple"));
                assertTrue(joined.contains("minecraft:player"));
                sawAllPacks.incrementAndGet();
                var turn = new ModelTurn();
                turn.setText("done");
                return turn;
            }
        };
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                    .transcript(root.transcript()).userText("look").toolExecutor(executor).modelClient(model)
                    .maxTurns(4).build());
            assertEquals(QueryTerminalReason.COMPLETED, result.getReason());
            assertEquals(1, sawAllPacks.get());
        }
    }

    private static ToolCall call(String id, String name) {
        var call = new ToolCall();
        call.setId(id);
        call.setName(name);
        return call;
    }

    private static StructuredObservationPack pack(String type, String mode, long tick) {
        return new StructuredObservationPack(StructuredObservationPack.DELIVERY_STRUCTURED_FIRST, null,
                List.of(new ThreatRow(null, mode, null, null, null, null, null, null, null, type, tick, null, null)),
                null, null, null, null, null);
    }
}