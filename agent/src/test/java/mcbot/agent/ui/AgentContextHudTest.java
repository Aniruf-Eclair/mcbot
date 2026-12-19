package mcbot.agent.ui;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import mcbot.agent.catalog.AgentCatalogDocuments;
import java.util.Map;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.provider.domain.TokenUsage;
import org.junit.Test;

public class AgentContextHudTest extends AgentTest {
    @Test public void percentagesUseTheFullAgentWindowAndKeepSmallReadingsVisible() {
        int window = QueryLimits.UNKNOWN_MODEL_WINDOW_TOKENS;
        assertEquals("上下文 0.0%", AgentContextHud.format(0, window));
        assertEquals("上下文 <0.1%", AgentContextHud.format(1, window));
        assertEquals("上下文 <0.1%", AgentContextHud.format(127, window));
        assertEquals("上下文 0.1%", AgentContextHud.format(128, window));
        assertEquals("上下文 100.0%", AgentContextHud.format(window, window));
        assertEquals("上下文 100.0%", AgentContextHud.format(Integer.MAX_VALUE, window));
    }

    @Test public void modelSwitchClearsThePreviousSampleAndUsesTheNewRequestWindow() {
        var displayed = new ArrayList<String>();
        var hud = new AgentContextHud(Runnable::run, displayed::add);
        var usage = new TokenUsage();
        usage.setInputTokens(9035);
        var bailian = AgentProvider.BAILIAN;
        var qwen = AgentCatalogDocuments.of(bailian.id(), Map.of(bailian,
                AgentCatalogDocuments.slot("", "", "qwen3.8-flash", false, false)), false, false, 0L);
        hud.observe(hud.getRevision(), qwen).accept(usage);
        var next = hud.observe(hud.getRevision(), AgentCatalogDocuments.empty());
        assertEquals(List.of("上下文 0.9%", ""), displayed);
        next.accept(usage);
        assertEquals("上下文 7.1%", hud.getLabel());
    }

    @Test public void clearingDropsQueuedAndInFlightSamplesWithoutBlockingTheNextModel() {
        var pending = new ArrayDeque<Runnable>();
        var displayed = new ArrayList<String>();
        var hud = new AgentContextHud(pending::add, displayed::add);
        var first = hud.observe(hud.getRevision(), AgentCatalogDocuments.empty());
        var usage = new TokenUsage();
        first.accept(null);
        first.accept(usage);
        usage.setInputTokens(-1);
        first.accept(usage);
        usage.setInputTokens(8192);
        usage.setTotalTokens(40);
        first.accept(usage);
        assertTrue(pending.isEmpty());
        usage.setTotalTokens(9200);
        first.accept(usage);
        pending.remove().run();
        first.accept(usage);
        pending.remove().run();
        assertEquals(List.of("上下文 6.4%"), displayed);
        usage.setInputTokens(4096);
        first.accept(usage);
        hud.clear();
        pending.remove().run();
        first.accept(usage);
        assertTrue(pending.isEmpty());
        assertEquals(List.of("上下文 6.4%", ""), displayed);
        hud.observe(hud.getRevision(), AgentCatalogDocuments.empty()).accept(usage);
        pending.remove().run();
        assertEquals("上下文 3.2%", hud.getLabel());
        var closed = new AgentContextHud(task -> { throw new RejectedExecutionException(); }, displayed::add);
        closed.observe(closed.getRevision(), AgentCatalogDocuments.empty()).accept(usage);
        assertEquals("", closed.getLabel());
    }
}
