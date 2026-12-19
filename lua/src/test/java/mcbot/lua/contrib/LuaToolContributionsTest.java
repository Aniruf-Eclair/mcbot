package mcbot.lua.contrib;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import mcbot.lua.fixture.CrossPackageTools;
import org.junit.Test;

import static org.junit.Assert.*;

public class LuaToolContributionsTest {
    private static final String INDEX = "META-INF/mcbot/tool-contributions.txt";
    private static final String BINDINGS = "META-INF/services/mcbot.lua.LuaBindingProvider";

    @Test public void externalPackageContributesLuaToolsAndBindings() throws IOException, URISyntaxException {
        String rows = "ACTION 10 " + CrossPackageTools.class.getName() + "\n";
        Path module = Files.createTempDirectory("external-lua");
        var index = module.resolve(INDEX);
        Files.createDirectories(index.getParent());
        Files.writeString(index, rows);
        var descriptor = module.resolve(BINDINGS);
        Files.createDirectories(descriptor.getParent());
        Files.writeString(descriptor, CrossPackageTools.Binding.class.getName() + "\n");
        try (var loader = new URLClassLoader(new URL[] {module.toUri().toURL()}, getClass().getClassLoader())) {
            var contributions = LuaToolContributions.load(loader);
            var catalog = contributions.catalogRegistry(type -> null);
            assertTrue(catalog.readLuaToolSkill("read_fixture").contains("Read the fixture source."));
            assertEquals("read_alias", catalog.luaVariants().get(0).variant().name());

            var world = contributions.worldRegistry(type -> new CrossPackageTools(),
                    (entry, args) -> entry.invoke(args, Map.of()),
                    type -> type == CrossPackageTools.World.class ? new CrossPackageTools.World("live") : null);
            assertEquals("live", world.callLuaTool("read_fixture", new JsonObject()));
        } finally {
            deleteRecursively(module);
        }
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (var walk = Files.walk(root)) {
            walk.sorted((a, b) -> b.compareTo(a)).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    /* best effort */
                }
            });
        }
    }
}