package mcbot.forge.console;

import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.forge.exception.ForgeException;
import mcbot.log.broadcast.PublicLogSettings;
import mcbot.log.broadcast.domain.PublicLogOptions;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ForgePublicLogConfigTest {
    private static final PublicLogOptions AGENT_ONLY = new PublicLogOptions(false, false, false, true);
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private Path file;

    @Before
    public void setUp() {
        file = folder.getRoot().toPath().resolve("serverconfig/mcbot-server.toml");
    }

    @After
    public void reset() {
        PublicLogSettings.reset();
    }

    @Test
    public void newWorldStartsDisabledAndApplyTakesEffectWithoutRestart() {
        var world = ForgePublicLogConfig.open(file);
        assertEquals(PublicLogSettings.disabled(), world.snapshot());
        assertTrue(Files.notExists(file));
        var saved = world.save(world.snapshot(), AGENT_ONLY, () -> true);
        assertSame(saved, PublicLogSettings.snapshot());
        assertTrue(saved.isAgentErrors());
        assertFalse(PublicLogSettings.shouldEmitToolCallLine(true));
        ForgePublicLogRuntime.stopQuietly();
        assertEquals(PublicLogSettings.disabled(), PublicLogSettings.snapshot());
        assertEquals(AGENT_ONLY, ForgePublicLogConfig.open(file).snapshot());
    }

    @Test
    public void legacyBroadcastStepsOnlyAppliesInTheAbsenceOfExplicitMcpKeys() throws IOException {
        Files.createDirectory(file.getParent());
        String legacy = "broadcastSteps = true\npublicLogAgentErrors = true\n";
        Files.writeString(file, legacy);
        assertEquals(new PublicLogOptions(true, false, true, true), ForgePublicLogConfig.open(file).snapshot());
        Files.writeString(file, legacy + "publicLogErrorsOnly = true\n");
        assertEquals(new PublicLogOptions(false, true, false, true), ForgePublicLogConfig.open(file).snapshot());
    }

    @Test
    public void patchPreservesCommentsOtherKeysAndTableScopedNames() throws IOException {
        Files.createDirectory(file.getParent());
        String root = "# 保留\r\n  'publicLogEnabled'  = false # comment\r\nother = [1, 2]\r\n";
        String nested = "[nested]\r\npublicLogAgentErrors = true\r\npublicLogEnabled = false";
        Files.writeString(file, root + nested);
        var world = ForgePublicLogConfig.open(file);
        assertEquals(PublicLogSettings.disabled(), world.snapshot());
        var changes = new PublicLogOptions(true, true, false, false);
        world.save(world.snapshot(), changes, () -> true);
        String rendered = Files.readString(file);
        assertTrue(rendered.endsWith(root.replace("false", "true") + nested));
        assertFalse(rendered.replace("\r\n", "").contains("\n"));
        assertEquals(changes, ForgePublicLogConfig.open(file).snapshot());
    }

    @Test
    public void invalidTomlAndAmbiguousMultilineEntriesAreNeverOverwritten() throws IOException {
        Files.createDirectory(file.getParent());
        for (String text : new String[]{
                "publicLogEnabled = 1\n",
                "publicLogEnabled = false\npublicLogEnabled = true\n",
                "broken = [\n",
                "other = '''\npublicLogAgentErrors = false\n'''\npublicLogAgentErrors = false\n"}) {
            Files.writeString(file, text);
            var world = ForgePublicLogConfig.open(file);
            var before = world.snapshot();
            assertEquals(PublicLogSettings.disabled(), before);
            assertThrows(ForgeException.class, () -> world.save(before, AGENT_ONLY, () -> true));
            assertSame(before, PublicLogSettings.snapshot());
            assertEquals(text, Files.readString(file));
        }
    }

    @Test
    public void staleEditorsAndPreviousWorldAreRejectedEvenWhenValuesMatch() throws IOException {
        var first = ForgePublicLogConfig.open(file);
        var initial = first.snapshot();
        var next = first.save(initial, initial, () -> true);
        assertThrows(ForgeException.class, () -> first.save(initial, AGENT_ONLY, () -> true));
        Path other = folder.newFolder("other").toPath().resolve("serverconfig/mcbot-server.toml");
        var second = ForgePublicLogConfig.open(other);
        assertEquals(next, second.snapshot());
        assertThrows(ForgeException.class, () -> first.save(next, AGENT_ONLY, () -> true));
        assertSame(second.snapshot(), PublicLogSettings.snapshot());
        assertTrue(Files.notExists(other));
        assertEquals(initial, ForgePublicLogConfig.open(file).snapshot());
    }

    @Test
    public void permissionRevokedDuringWriteDoesNotPublishOrLeaveTempFile() throws IOException {
        Files.createDirectory(file.getParent());
        String original = "broadcastSteps = true\n";
        Files.writeString(file, original);
        var world = ForgePublicLogConfig.open(file);
        var before = world.snapshot();
        AtomicInteger checks = new AtomicInteger();
        assertThrows(ForgeException.class, () -> world.save(before, AGENT_ONLY, () -> checks.incrementAndGet() == 1));
        assertSame(before, PublicLogSettings.snapshot());
        assertEquals(original, Files.readString(file));
        try (var files = Files.list(file.getParent())) {
            assertEquals(1, files.count());
        }
        assertEquals(AGENT_ONLY, world.save(before, AGENT_ONLY, () -> true));
    }

    @Test
    public void readOnlyConfigurationIsNotReplacedByAtomicRename() throws IOException {
        Files.createDirectory(file.getParent());
        String original = "publicLogEnabled = true\n";
        Files.writeString(file, original);
        var world = ForgePublicLogConfig.open(file);
        var before = world.snapshot();
        try {
            org.junit.Assume.assumeTrue(file.toFile().setReadOnly() && !Files.isWritable(file));
            assertThrows(ForgeException.class, () -> world.save(before, AGENT_ONLY, () -> true));
            assertSame(before, PublicLogSettings.snapshot());
            assertEquals(original, Files.readString(file));
        } finally {
            file.toFile().setWritable(true);
        }
    }

    @Test
    public void externalChangesAndNonRegularFilesAreRejected() throws IOException {
        var world = ForgePublicLogConfig.open(file);
        var before = world.snapshot();
        Files.createDirectory(file.getParent());
        String external = "publicLogEnabled = true\n";
        Files.writeString(file, external);
        assertThrows(ForgeException.class, () -> world.save(before, AGENT_ONLY, () -> true));
        assertEquals(external, Files.readString(file));
        Files.delete(file);
        Files.createDirectory(file);
        assertThrows(ForgeException.class, () -> world.save(before, AGENT_ONLY, () -> true));
        assertTrue(Files.isDirectory(file));
        assertSame(before, PublicLogSettings.snapshot());
    }

    @Test
    public void symlinksCannotRedirectWorldDirectoryOrFile() throws IOException {
        Path other = folder.newFolder("other").toPath();
        Path target = Files.createDirectory(other.resolve("serverconfig")).resolve(file.getFileName());
        String original = "publicLogEnabled = true\n";
        Files.writeString(target, original);
        Path linkedWorld = Files.createSymbolicLink(other.resolveSibling("linked"), other);
        assertRedirectDenied(linkedWorld.resolve("serverconfig").resolve(file.getFileName()));
        Files.createSymbolicLink(file.getParent(), target.getParent());
        assertRedirectDenied(file);
        Files.delete(file.getParent());
        Files.createDirectory(file.getParent());
        Files.createSymbolicLink(file, target);
        assertRedirectDenied(file);
        assertEquals(original, Files.readString(target));
    }

    private static void assertRedirectDenied(Path path) {
        var world = ForgePublicLogConfig.open(path);
        assertEquals(PublicLogSettings.disabled(), world.snapshot());
        assertThrows(ForgeException.class, () -> world.save(world.snapshot(), AGENT_ONLY, () -> true));
    }
}
