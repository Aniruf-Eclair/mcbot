package mcbot.forge.console;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import mcbot.agent.integration.lua.QueuedPublicChatLua;
import mcbot.agent.integration.lifecycle.AgentServerBootstrap;
import mcbot.agent.integration.workspace.AgentWorkspace;
import mcbot.agent.integration.workspace.WorkspaceBindings;
import mcbot.agent.tool.ToolCatalog;
import mcbot.mcp.catalog.domain.ToolCatalogSnapshot;
import mcbot.aniruf.behavior.look.LookBehavior;
import mcbot.aniruf.behavior.move.MoveBehavior;
import mcbot.agent.integration.mcp.AgentWorldMcpTools;
import mcbot.aniruf.behavior.move.mcp.MoveMcpController;
import mcbot.aniruf.behavior.runtime.BehaviorRuntime;
import mcbot.McpToolContributions;
import mcbot.mcp.wire.ModJson;
import mcbot.platform.console.mcp.ConsoleCommandMcpController;
import mcbot.aniruf.experience.catalog.ExperienceCatalog;
import mcbot.aniruf.experience.catalog.domain.TopicParam;
import mcbot.aniruf.experience.catalog.enums.TopicStatus;
import mcbot.aniruf.experience.workspace.ExperienceWorkspace;
import mcbot.aniruf.hook.workspace.HookWorkspace;
import mcbot.attention.focus.AttentionFocus;
import mcbot.common.contrib.ToolContributionIndex;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.common.PerceptionQueries;
import mcbot.aniruf.perception.mcp.PerceptionMcpController;
import mcbot.platform.console.mcp.ConsoleCommandMcpController;
import mcbot.platform.console.mcp.ConsoleMessageMcpController;
import mcbot.workspace.file.lua.WorkspaceFileLuaController;
import mcbot.workspace.file.mcp.WorkspaceFileMcpController;
import mcbot.workspace.filesystem.OverlayFileSystem;
import mcbot.workspace.shell.mcp.WorkspaceShellMcpController;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ForgeDevContributionsTest {
    @Test public void devRunsMountBehaviorAndAgentIntegration() throws IOException {
        for (var run : List.of("client", "clientDevControlTest", "server")) {
            var loader = devLoader(System.getProperty("mcbot.modClasses." + run));
            for (var type : List.of(BehaviorRuntime.class, MoveBehavior.class, LookBehavior.class, AgentServerBootstrap.class,
                    AgentWorkspace.class, WorkspaceBindings.class, QueuedPublicChatLua.class, AttentionFocus.class,
                    HookWorkspace.class, ExperienceWorkspace.class, OverlayFileSystem.class,
                    WorkspaceFileMcpController.class, WorkspaceShellMcpController.class, WorkspaceFileLuaController.class)) {
                String resource = type.getName().replace('.', '/') + ".class";
                assertTrue(run + ": " + resource, loader.getResources(resource).hasMoreElements());
            }
            assertEquals(run, TopicStatus.FOUND,
                    ExperienceCatalog.load(loader).read(new TopicParam("edge_movement")).getStatus());
        }
    }

    @Test public void devRunsExposeObservationAndWalkingIndependentlyOfConsole() {
        for (var run : List.of("client", "clientDevControlTest", "server")) {
            var loader = devLoader(System.getProperty("mcbot.modClasses." + run));
            var groups = ToolContributionIndex.load(loader).groupsByType();
            assertEquals(run, Group.WORKSPACE, groups.get(WorkspaceFileMcpController.class));
            assertEquals(run, Group.WORKSPACE, groups.get(WorkspaceShellMcpController.class));
            assertEquals(run, Group.WORKSPACE, groups.get(WorkspaceFileLuaController.class));
            assertEquals(run, Group.CHAT, groups.get(ConsoleCommandMcpController.class));
            assertEquals(run, Group.ACTION, groups.get(ConsoleMessageMcpController.class));
            assertEquals(run, Group.SENSE, groups.get(PerceptionMcpController.class));
            assertEquals(run, Group.ACTION, groups.get(MoveMcpController.class));
            // Only register the controllers. Neither a server nor a query queue should be used.
            var world = AgentWorldMcpTools.table(null, null, new SceneReferenceResolver(), null, null,
                    Runnable::run, null);
            for (boolean enabled : List.of(true, false)) {
                var commands = enabled ? new ConsoleCommandMcpController(param -> { throw new AssertionError(); }) : null;
                var registry = McpToolContributions.load(loader).worldRegistry(type -> {
                    if (type == ConsoleCommandMcpController.class) {
                        return commands;
                    }
                    if (type == PerceptionMcpController.class) {
                        return new PerceptionMcpController(null, null, new SceneReferenceResolver());
                    }
                    if (type == MoveMcpController.class) {
                        return new MoveMcpController(null, Runnable::run);
                    }
                    return world.apply(type);
                }, (entry, args) -> entry.invoke(args, ModJson.toMap(args)), ignored -> null);
                assertNull(run, registry.find("walk_to"));
                assertNull(run, registry.find("walk_relative"));
                assertNull(run, registry.resolveMcpCall("walk_to"));
                assertNull(run, registry.resolveMcpCall("walk_relative"));
                var tools = registry.worldDefinitions();
                assertTrue(run, tools.get("perception") != null);
                assertTrue(run, ToolCatalog.visible(tools.get("perception"), ToolCatalog.PUBLIC_CHAT));
                assertNull(run, registry.find("observe_environment"));
                var snapshot = new ToolCatalogSnapshot(run, 1L, tools);
                var visible = ToolCatalog.modelTools(snapshot, ToolCatalog.PUBLIC_CHAT);
                assertFalse(run, visible.stream().anyMatch(tool -> "walk".equals(tool.getName())));
                assertFalse(run, ToolCatalog.visible(tools.get("walk"), ToolCatalog.PUBLIC_CHAT));
                var move = visible.stream().filter(tool -> tool.getName().equals("move_to")).findFirst().orElseThrow();
                assertEquals(run, Group.ACTION, move.getContributionGroup());
                var fields = (Map<?, ?>) move.getInputSchema().get("properties");
                assertEquals(run, Set.of("x", "y", "z", "explore", "direction", "radius", "distance", "reference_id"),
                        fields.keySet());
                assertFalse(run, move.getInputSchema().containsKey("required"));
                assertEquals(run, List.of("forward", "backward", "left", "right"),
                        ((Map<?, ?>) fields.get("direction")).get("enum"));
                assertEquals(run, "string", ((Map<?, ?>) fields.get("reference_id")).get("type"));
                var walk = tools.get("walk");
                assertEquals(run, Group.ACTION, walk.getContributionGroup());
                fields = (Map<?, ?>) walk.getInputSchema().get("properties");
                assertEquals(run, Set.of("angle", "distance"), fields.keySet());
                assertFalse(run, ToolCatalog.visible(tools.get("run_command"), ToolCatalog.PUBLIC_CHAT));
                assertEquals(run, List.of("perception"), tools.values().stream()
                        .filter(tool -> ToolCatalog.visible(tool, ToolCatalog.PUBLIC_OBSERVATION))
                        .map(tool -> tool.getName()).toList());
            }
        }
    }

    // SecureJarHandler searches a mod's roots in reverse, returning only the first matching resource.
    private static ClassLoader devLoader(String modClasses) {
        String[] roots = modClasses.split(File.pathSeparator);
        return new ClassLoader(ForgeDevContributionsTest.class.getClassLoader()) {
            @Override public Enumeration<URL> getResources(String name) throws IOException {
                for (int i = roots.length - 1; i >= 0; i--) {
                    if (!roots[i].startsWith("mcbot%%")) continue;
                    var file = Path.of(roots[i].substring("mcbot%%".length()), name);
                    if (Files.isRegularFile(file)) return Collections.enumeration(List.of(file.toUri().toURL()));
                }
                return Collections.emptyEnumeration();
            }
        };
    }
}
