package mcbot;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import mcbot.mcp.catalog.ToolSelection;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.mcp.exception.McpException;
import mcbot.mcp.fixture.CrossPackageTools;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

public class McpToolContributionsTest {
    private static final String INDEX = "META-INF/mcbot/tool-contributions.txt";
    private static final String BINDINGS = "META-INF/services/mcbot.McpBindingProvider";
    private static final String SENSE = "SENSE 10 java.lang.String\n";
    private static final String CHAT = "CHAT 10 java.util.ArrayList\n";
    private static final String LUA = "LUA 10 java.util.HashMap\n";

    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test public void independentJarContributesItsOwnTools() throws IOException {
        try (var loader = loader(jar("workspace.jar", SENSE))) {
            assertEquals(List.of(List.of(String.class)), McpToolContributions.load(loader).worldGroups());
        }
    }

    @Test public void developmentAndPackagedIndexesHaveTheSameOrdersAndIgnoreIdenticalRows() throws IOException {
        var moduleDirectory = directory("behavior", SENSE + CHAT);
        var moduleJar = jar("lua.jar", LUA);
        var combinedJar = jar("platform.jar", LUA + CHAT + SENSE);
        var world = List.of(List.of(String.class), List.of(ArrayList.class));
        var catalog = List.of(List.of(String.class), List.of(ArrayList.class));
        try (var development = loader(moduleDirectory, moduleJar);
             var packaged = loader(combinedJar);
             var mixed = loader(combinedJar, moduleDirectory, moduleJar)) {
            for (var loader : List.of(development, packaged, mixed)) {
                var contributions = McpToolContributions.load(loader);
                assertEquals(world, contributions.worldGroups());
                assertEquals(catalog, contributions.catalogGroups());
            }
        }
    }

    @Test public void conflictingContributionsAreRejected() throws IOException {
        try (var loader = loader(directory("behavior", SENSE), jar("conflict.jar", "SENSE 10 java.lang.Integer\n"))) {
            assertThrows(IllegalStateException.class, () -> McpToolContributions.load(loader));
        }
    }

    @Test public void externalPackageContributesToolsAndBothCatalogBindingsWithoutMinecraft()
            throws IOException, URISyntaxException {
        String rows = "SENSE 10 " + CrossPackageTools.class.getName() + "\n";
        var module = directory("external", rows);
        var descriptor = Path.of(module.toURI()).resolve(BINDINGS);
        Files.createDirectories(descriptor.getParent());
        Files.writeString(descriptor, CrossPackageTools.Binding.class.getName() + "\n");
        try (var loader = new URLClassLoader(new URL[] {module}, getClass().getClassLoader())) {
            var contributions = McpToolContributions.load(loader);
            var catalog = contributions.catalogOnly();
            var offline = catalog.find("read_fixture");
            assertEquals("offline", offline.schema().getAsJsonObject("inputSchema").get("title").getAsString());
            var meta = offline.schema().getAsJsonObject("_meta");
            assertEquals(Set.of("mcbot/skill"), meta.keySet());
            assertEquals("Read the fixture source.", meta.get("mcbot/skill").getAsString().strip());
            assertThrows(McpException.class, () -> new McpToolDispatcher(catalog, null));
            var world = contributions.worldRegistry(type -> new CrossPackageTools(),
                    (entry, args) -> entry.invoke(args, Map.of()),
                    type -> type == CrossPackageTools.World.class ? new CrossPackageTools.World("live") : null);
            var live = world.find("read_fixture");
            assertEquals("live", live.schema().getAsJsonObject("inputSchema").get("title").getAsString());
            assertEquals(meta, live.schema().getAsJsonObject("_meta"));
            var snapshot = new McpToolDispatcher(world, null).snapshot();
            var tool = snapshot.getTools().get("read_fixture");
            assertEquals("live", tool.getInputSchema().get("title"));
            assertEquals(Group.SENSE, tool.getContributionGroup());
            assertEquals(List.of(tool), new ToolSelection(snapshot, row -> row.getContributionGroup() == Group.SENSE).getTools());
        }
    }

    @Test public void catalogCanRunWithoutFeatureModules() throws IOException {
        try (var loader = loader()) {
            assertEquals(0, McpToolContributions.load(loader).catalogOnly().catalog().size());
        }
    }

    private URL directory(String name, String rows) throws IOException {
        Path root = temporary.newFolder(name).toPath();
        var file = root.resolve(INDEX);
        Files.createDirectories(file.getParent());
        Files.writeString(file, rows);
        return root.toUri().toURL();
    }

    private URL jar(String name, String rows) throws IOException {
        Path root = temporary.newFile(name).toPath();
        try (var output = new JarOutputStream(Files.newOutputStream(root))) {
            output.putNextEntry(new JarEntry(INDEX));
            output.write(rows.getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
        return root.toUri().toURL();
    }

    private static URLClassLoader loader(URL... roots) {
        return new URLClassLoader(roots, ClassLoader.getPlatformClassLoader());
    }
}
