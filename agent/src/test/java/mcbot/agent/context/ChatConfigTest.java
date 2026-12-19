package mcbot.agent.context;

import mcbot.agent.AgentTest;

import static mcbot.agent.context.constant.ChatConfigKeys.*;
import static org.junit.Assert.*;

import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import mcbot.agent.AgentHost;
import mcbot.agent.context.mapper.ChatConfigMapper;
import mcbot.agent.exception.AgentException;
import mcbot.common.exception.CommonException;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ChatConfigTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test public void activationSeedsExactlyFiveInstanceValuesWithoutTouchingExistingFiles() throws Exception {
        var directory = temporary.newFolder().toPath();
        var file = directory.resolve("agent_context.json");
        var catalog = directory.resolve("agent_catalog.json");
        var mapper = new ChatConfigMapper(directory);
        var defaults = mapper.load();
        assertFalse(Files.exists(file));
        assertEquals(List.of(TRIGGER_PERCENT, TARGET_PERCENT, PROTECTED_TURNS, MIN_BATCH, MAX_SUMMARY_TOKENS),
                List.copyOf(defaults.getValues().keySet()));
        assertEquals(List.of(40, 10, 6, 4, 1024), List.copyOf(defaults.getValues().values()));
        Files.writeString(catalog, "leave this catalog alone");
        try (var first = AgentHost.bind(directory, temporary.newFolder().toPath())) {
            assertThrows(AgentException.class, first::chatConfig);
            first.activate();
            assertEquals(defaults, first.chatConfig());
            var row = mapper.selectById("minecraft");
            assertEquals(defaults.getValues(), row.getValues());
            assertEquals(row.getCreated_at(), row.getUpdated_at());
            assertFalse(Files.readString(file).contains("api_key"));
            mapper.save(defaults, Map.of(TRIGGER_PERCENT, 55), first::isActive);
        }
        var saved = Files.readString(file);
        try (var second = AgentHost.open(directory, temporary.newFolder().toPath())) {
            assertEquals(55, second.chatConfig().value(TRIGGER_PERCENT));
            assertEquals(saved, Files.readString(file));
            assertEquals("leave this catalog alone", Files.readString(catalog));
        }
    }

    @Test public void partialRowsInheritDefaultsAndBadTablesAreNeverReplaced() throws Exception {
        var directory = temporary.newFolder().toPath();
        var file = directory.resolve("agent_context.json");
        var mapper = new ChatConfigMapper(directory);
        String partial = """
                [{"id":"minecraft","created_at":17,"values":{"agent.session.target_percent":15}}]
                """;
        Files.writeString(file, partial);
        try (var host = AgentHost.open(directory, temporary.newFolder().toPath())) {
            var original = host.chatConfig();
            assertEquals(15, original.value(TARGET_PERCENT));
            assertEquals(6, original.value(PROTECTED_TURNS));
            assertEquals(partial, Files.readString(file));
            mapper.save(original, Map.of(PROTECTED_TURNS, 10), host::isActive);
            assertEquals(Long.valueOf(17), mapper.selectById("minecraft").getCreated_at());
            assertEquals(10, host.chatConfig().value(PROTECTED_TURNS));
            assertEquals(6, original.value(PROTECTED_TURNS));

            for (String broken : List.of("", "[]", "{broken", "[{\"id\":\"bad\"}]",
                    partial.replace(":15", ":40"), partial.replace(":15", ":3.5"),
                    partial.replace("target_percent", "unknown"))) {
                Files.writeString(file, broken);
                mapper.initializeIfMissing();
                assertThrows(RuntimeException.class, mapper::load);
                assertThrows(RuntimeException.class,
                        () -> mapper.save(ChatConfig.DEFAULTS, Map.of(MIN_BATCH, 3), host::isActive));
                assertEquals(ChatConfig.DEFAULTS, host.chatConfig());
                assertEquals(broken, Files.readString(file));
            }
            Files.writeString(file, partial);
            assertEquals(original, host.chatConfig());
        }
    }

    @Test public void rangeCrossFieldAndCancellationChecksPrecedeEveryWrite() throws Exception {
        var directory = temporary.newFolder().toPath();
        var mapper = new ChatConfigMapper(directory);
        mapper.initializeIfMissing();
        var original = mapper.load();
        var file = directory.resolve("agent_context.json");
        String unchanged = Files.readString(file);
        for (var invalid : List.of(Map.of(TRIGGER_PERCENT, 65), Map.of(TARGET_PERCENT, 0),
                Map.of(PROTECTED_TURNS, 31), Map.of(MIN_BATCH, 0), Map.of(MAX_SUMMARY_TOKENS, 255),
                Map.of(MAX_SUMMARY_TOKENS, 3201), Map.of("agent.session.priority_percent", 70))) {
            assertThrows(CommonException.class, () -> mapper.save(original, invalid, () -> true));
        }
        assertThrows(AgentException.class, () -> mapper.save(original, Map.of(TARGET_PERCENT, 40), () -> true));
        assertThrows(AgentException.class, () -> mapper.save(original,
                Map.of(PROTECTED_TURNS, 30, MIN_BATCH, 31), () -> true));
        assertThrows(AgentException.class, () -> mapper.save(original, Map.of(MIN_BATCH, 9), () -> false));
        assertEquals(unchanged, Files.readString(file));
        var boundary = Map.of(TRIGGER_PERCENT, 64, TARGET_PERCENT, 63,
                PROTECTED_TURNS, 30, MIN_BATCH, 30, MAX_SUMMARY_TOKENS, 3200);
        assertEquals(boundary, mapper.save(original, boundary, () -> true).getValues());
        assertEquals(boundary, mapper.load().getValues());
    }

    @Test public void concurrentEditorsCannotOverwriteTheSameOpenedSnapshot() throws Exception {
        var directory = temporary.newFolder().toPath();
        var first = new ChatConfigMapper(directory);
        var second = new ChatConfigMapper(directory.resolve("."));
        first.initializeIfMissing();
        var opened = second.load();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var writer = pool.submit(() -> first.save(opened, Map.of(MIN_BATCH, 5), () -> {
                entered.countDown();
                try {
                    return release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }));
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            var stale = pool.submit(() -> assertThrows(AgentException.class,
                    () -> second.save(opened, Map.of(PROTECTED_TURNS, 9), () -> true)));
            release.countDown();
            var saved = writer.get(5, TimeUnit.SECONDS);
            assertEquals("配置已更改，请重新打开设置。", stale.get(5, TimeUnit.SECONDS).getMessage());
            assertEquals(saved, second.load());
            assertEquals(5, saved.value(MIN_BATCH));
            assertEquals(6, saved.value(PROTECTED_TURNS));
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
}
