package mcbot.agent.tool;

import mcbot.agent.AgentTest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.agent.tool.domain.ToolPolicyParam;
import mcbot.mcp.catalog.domain.ToolCatalogSnapshot;
import mcbot.common.contrib.ToolContributionIndex.Group;
import org.junit.Test;

import static org.junit.Assert.*;

public class ToolCatalogTest extends AgentTest {
    private static ToolDefinition tool(Group group, ToolCapability capability) {
        return new ToolDefinition("fixture", "description", group, capability, Map.of(), null, null);
    }

    @Test public void publicChatFiltersDiscoveryWithoutChangingTheWorldCatalog() {
        var tools = new LinkedHashMap<String, ToolDefinition>();
        for (var group : Group.values()) {
            tools.put(group.name(), tool(group, ToolCapability.NONE));
        }
        tools.put("unlisted", tool(null, ToolCapability.NONE));
        var snapshot = new ToolCatalogSnapshot("epoch", 1L, tools);
        assertEquals(List.of(tools.get("SENSE"), tools.get("CHAT")),
                ToolCatalog.modelTools(snapshot, ToolCatalog.PUBLIC_CHAT));
        assertFalse(ToolCatalog.visible(null, ToolCatalog.PUBLIC_CHAT));
        assertFalse(ToolCatalog.visible(tools.get("CHAT"), null));
        assertEquals(List.copyOf(tools.values()),
                ToolCatalog.modelTools(snapshot, new ToolPolicyParam(false, false, false)));
        assertEquals(List.copyOf(tools.values()),
                ToolCatalog.modelTools(snapshot, new ToolPolicyParam(true, true, true)));
    }

    @Test public void walkingOnlyExposesTheDedicatedActionAndNeverForPunctuation() {
        for (var group : Group.values()) {
            var moveTo = new ToolDefinition("move_to", "Walk", group, ToolCapability.MOVE_TO, Map.of(), null, null);
            assertEquals(group == Group.ACTION, ToolCatalog.visible(moveTo, ToolCatalog.PUBLIC_CHAT));
            assertFalse(ToolCatalog.visible(moveTo, ToolCatalog.PUBLIC_OBSERVATION));
            var walk = new ToolDefinition("walk", "Walk", group, ToolCapability.WALK, Map.of(), null, null);
            assertFalse(ToolCatalog.visible(walk, ToolCatalog.PUBLIC_CHAT));
            assertFalse(ToolCatalog.visible(walk, ToolCatalog.PUBLIC_OBSERVATION));
            for (String name : List.of("walk_to", "walk_relative")) {
                var legacy = new ToolDefinition(name, "Walk", group, ToolCapability.NONE, Map.of(), null, null);
                assertFalse(ToolCatalog.visible(legacy, ToolCatalog.PUBLIC_CHAT));
                assertFalse(ToolCatalog.visible(legacy, ToolCatalog.PUBLIC_OBSERVATION));
            }
            assertEquals(group == Group.SENSE,
                    ToolCatalog.visible(tool(group, ToolCapability.NONE), ToolCatalog.PUBLIC_OBSERVATION));
        }
    }

    @Test public void nonChatCallersStillSeeWalkAndRunCommand() {
        var walk = new ToolDefinition("walk", "Walk", Group.ACTION, ToolCapability.WALK, Map.of(), null, null);
        var command = new ToolDefinition("run_command", "Cmd", Group.CHAT, ToolCapability.COMMAND, Map.of(), null, null);
        var direct = new ToolPolicyParam(false, false, false);
        assertTrue(ToolCatalog.visible(walk, direct));
        assertTrue(ToolCatalog.visible(command, direct));
    }

    @Test public void observationProjectsOnlyTheSelectedPerceptionAndItsSkills() {
        var tool = new ToolDefinition("inspect", "look_at", Group.SENSE, ToolCapability.PERCEPTION,
                Map.of("properties", Map.of("direction", Map.of(), "look_at", Map.of())), "look_at", "look_at");
        var snapshot = new ToolCatalogSnapshot("world", 1L, Map.of("inspect", tool));
        var restricted = ToolCatalog.modelTools(snapshot, ToolCatalog.PUBLIC_OBSERVATION).get(0);
        var properties = (Map<?, ?>) restricted.getInputSchema().get("properties");
        assertEquals(List.of("direction"), List.copyOf(properties.keySet()));
        assertThrows(UnsupportedOperationException.class, properties::clear);
        assertFalse(restricted.getDescription().contains("look_at"));
        assertFalse(restricted.getSkill().contains("look_at"));
        assertNull(restricted.getAgentSkill());
        assertSame(tool, ToolCatalog.modelTools(snapshot, ToolCatalog.PUBLIC_CHAT).get(0));
        assertTrue(((Map<?, ?>) tool.getInputSchema().get("properties")).containsKey("look_at"));
    }

    @Test public void capabilityTagsDoNotGrantPublicAccess() {
        assertFalse(ToolCatalog.visible(tool(Group.ACTION, ToolCapability.PUBLIC_CHAT), ToolCatalog.PUBLIC_CHAT));
        assertFalse(ToolCatalog.visible(tool(null, ToolCapability.PERCEPTION), ToolCatalog.PUBLIC_CHAT));
        assertTrue(ToolCatalog.visible(tool(Group.SENSE, ToolCapability.NONE), ToolCatalog.PUBLIC_CHAT));
    }
}
