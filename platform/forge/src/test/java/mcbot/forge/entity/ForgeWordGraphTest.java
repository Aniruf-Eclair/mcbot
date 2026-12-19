package mcbot.forge.entity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.util.List;
import mcbot.attention.algorithm.domain.WordLabelQueryParam;
import mcbot.attention.algorithm.domain.WordPathQueryParam;
import mcbot.attention.exception.AttentionException;
import mcbot.common.information.domain.InfoPath;
import mcbot.common.information.domain.InfoPathKey;
import mcbot.platform.storage.Storage;
import mcbot.platform.storage.StorageRoots;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ForgeWordGraphTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void startupAssemblyLoadsBothProvidersAndReopensInTheSameInstance() throws Exception {
        var game = folder.newFolder().toPath();
        var firstSave = Files.createDirectories(game.resolve("saves/first"));
        var secondSave = Files.createDirectories(game.resolve("saves/second"));
        var mining = new InfoPathKey("aniruf", "mining_tool");
        var movement = new InfoPathKey("an-behavior", "movement_destination_position");
        var digTool = new WordLabelQueryParam("aniruf:digging_tool");
        try {
            Storage.install(new StorageRoots(() -> game, () -> firstSave));
            try (var runtime = ForgePlatformContext.openWordGraph()) {
                var graph = runtime.snapshot();
                assertEquals(List.of("aniruf:mining", "aniruf:digging_tool"), graph.path(mining).orElseThrow().getLabels());
                assertEquals("aniruf:mining", graph.incoming(digTool).get(0).getFrom());
                assertEquals("method:equipment", graph.outgoing(digTool).get(0).getTo());
                assertTrue(graph.startingWith(new WordPathQueryParam(
                        List.of("aniruf:mining", "aniruf:digging_tool", "method:equipment"))).isEmpty());
                assertEquals(List.of("method:movement", "param:destination", "param:position"),
                        graph.path(movement).orElseThrow().getLabels());
                runtime.close();
                assertThrows(AttentionException.class, runtime::snapshot);
            }

            Storage.install(new StorageRoots(() -> game, () -> secondSave));
            try (var runtime = ForgePlatformContext.openWordGraph()) {
                assertEquals(List.of(mining), runtime.snapshot()
                        .endingWith(new WordPathQueryParam(List.of("aniruf:digging_tool"))).stream().map(InfoPath::getKey).toList());
                assertTrue(runtime.snapshot().path(movement).isPresent());
                var file = Storage.instance().workspaceDirectory().resolve("attention/builtin-paths.json");
                assertTrue(Files.readString(file).contains("aniruf:digging_tool"));
                assertTrue(Files.notExists(Storage.world().agentWorkspaceDirectory().resolve("attention")));
            }
        } finally {
            Storage.clear();
        }
    }
}
