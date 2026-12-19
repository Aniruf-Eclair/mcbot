package mcbot.agent.runtime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.agent.AgentTest;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.enums.ToolCapability;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class PublicChatUngroundedClaimTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    private static final ToolDefinition WALK = new ToolDefinition("move_to", "Pathfinding", Group.ACTION,
            ToolCapability.MOVE_TO, Map.of(), null, null);
    private static final ToolDefinition PERCEPTION = new ToolDefinition("perception", "Scene", Group.SENSE,
            ToolCapability.PERCEPTION, Map.of(), null, null);

    @Test public void firstClaimWithholdsSpeechAndAddsUngroundedContinuation() throws Exception {
        var spoken = new ArrayList<String>();
        var calls = new AtomicInteger();
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                    .transcript(root.transcript()).publicChat(true).userText("<Dev> 上来")
                    .modelTools(List.of(WALK)).publicProgress(spoken::add)
                    .toolExecutor((name, args) -> "{\"outcome\":\"SUCCESS\"}")
                    .modelClient((system, messages) -> {
                        if (calls.incrementAndGet() == 1) {
                            assertFalse(system.contains("不要把那句发到公屏"));
                            return reply("<message>我这就上来。</message>");
                        }
                        assertTrue(system.contains("不要把那句发到公屏"));
                        return reply("<message>我还没动呢，你在哪？</message>");
                    }).build());
            assertEquals(2, calls.get());
            assertEquals(List.of("我还没动呢，你在哪？"), spoken);
            assertEquals("我还没动呢，你在哪？", result.getAssistantText());
            var entries = root.transcript().load();
            assertEquals(2, entries.size());
            assertFalse(entries.get(1).getContent().contains("这就上来"));
        }
    }

    @Test public void secondClaimStillWithoutReceiptEndsNotExecuted() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                    .transcript(root.transcript()).publicChat(true).userText("<Dev> 上来")
                    .modelTools(List.of(WALK)).toolExecutor((name, args) -> "{\"outcome\":\"SUCCESS\"}")
                    .modelClient((system, messages) -> reply(
                            system.contains("不要把那句发到公屏")
                                    ? "<message>这就爬，等我。</message>"
                                    : "<message>来了来了，本鱼正往上爬。</message>")).build());
            assertEquals(2, result.getModelTurns());
            assertEquals(PublicToolIssue.NOT_EXECUTED, result.getPublicToolIssue());
            assertNull(result.getAssistantText());
            assertEquals(1, root.transcript().load().size());
        }
    }

    @Test public void nonMovementClaimWithSenseToolAlsoBlocks() throws Exception {
        var spoken = new ArrayList<String>();
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                    .transcript(root.transcript()).publicChat(true).userText("<Dev> 看看")
                    .modelTools(List.of(PERCEPTION)).publicProgress(spoken::add)
                    .toolExecutor((name, args) -> "{\"outcome\":\"SUCCESS\"}")
                    .modelClient((system, messages) -> system.contains("不要把那句发到公屏")
                            ? reply("<message>我还没看清。</message>")
                            : reply("<message>我已经看完周围了。</message>")).build());
            assertEquals(2, result.getModelTurns());
            assertEquals(List.of("我还没看清。"), spoken);
            assertEquals("我还没看清。", result.getAssistantText());
        }
    }

    @Test public void allowedStateStillSpeaksWithoutContinuation() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                    .transcript(root.transcript()).publicChat(true).userText("<Dev> 你在哪")
                    .modelTools(List.of(WALK)).toolExecutor((name, args) -> "{\"outcome\":\"SUCCESS\"}")
                    .modelClient((system, messages) -> reply("<message>我还在下面。</message>")).build());
            assertEquals(1, result.getModelTurns());
            assertEquals("我还在下面。", result.getAssistantText());
            assertNull(result.getPublicToolIssue());
        }
    }

    @Test public void claimWithContinueDoesNotPublishBeforeRetry() throws Exception {
        var spoken = new ArrayList<String>();
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                    .transcript(root.transcript()).publicChat(true).userText("<Dev> 来")
                    .modelTools(List.of(WALK)).publicProgress(spoken::add)
                    .toolExecutor((name, args) -> "{\"outcome\":\"SUCCESS\"}")
                    .modelClient((system, messages) -> system.contains("不要把那句发到公屏")
                            ? reply("<message>还没开始走。</message>")
                            : reply("<message>先过去。</message><continue/>")).build());
            assertEquals(List.of("还没开始走。"), spoken);
        }
    }

    @Test public void noToolsSkipsBlockingEvenForClaimText() throws Exception {
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath())) {
            var result = QueryLoop.run(QueryOptions.builder().catalog(AgentCatalogDocuments.empty())
                    .transcript(root.transcript()).publicChat(true).userText("<Dev> 来")
                    .modelTools(List.of()).modelClient((system, messages) -> reply("<message>我这就上来。</message>"))
                    .build());
            assertEquals(1, result.getModelTurns());
            assertEquals("我这就上来。", result.getAssistantText());
        }
    }

    private static ModelTurn reply(String text) {
        var turn = new ModelTurn();
        turn.setText(text);
        return turn;
    }

}