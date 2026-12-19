package mcbot.forge.server;

import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.server.MinecraftServer;
import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

public class ForgeServerIdleWindowTest {
    @Test public void hooksAreRegisteredAndTheWaitCallFollowsVanillaWork() throws IOException {
        try (var config = getClass().getResourceAsStream("/mcbot.aniruf.mixins.json")) {
            assertNotNull(config);
            var json = new String(config.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(json.contains("\"ServerIdleMixin\""));
            assertTrue(json.contains("\"LevelChunkTerrainMixin\""));
        }
        var type = new ClassNode();
        try (var bytes = MinecraftServer.class.getResourceAsStream("MinecraftServer.class")) {
            new ClassReader(bytes).accept(type, 0);
        }
        var wait = type.methods.stream().filter(method -> method.name.equals("waitUntilNextTick"))
                .findFirst().orElseThrow();
        var calls = new ArrayList<String>();
        for (var instruction : wait.instructions) {
            if (instruction instanceof MethodInsnNode call && call.owner.equals(type.name)) calls.add(call.name);
        }
        assertEquals(java.util.List.of("runAllTasks", "managedBlock"), calls);
    }

    @Test public void respectsReserveHardStopAndIncomingTasks() {
        var now = new AtomicLong();
        var idle = new AtomicBoolean(true);
        assertFalse(new ForgeServerIdleWindow(7, 3, now::get, idle::get).hasTime());
        var shortWindow = new ForgeServerIdleWindow(7, 4, now::get, idle::get);
        var longWindow = new ForgeServerIdleWindow(7, 47, now::get, idle::get);
        assertEquals(7, shortWindow.tick());
        assertTrue(shortWindow.hasTime());
        idle.set(false);
        assertFalse(longWindow.hasTime());
        idle.set(true);
        now.set(1_000_000L);
        assertFalse(shortWindow.hasTime());
        assertTrue(longWindow.hasTime());
        now.set(1_500_000L);
        assertFalse(longWindow.hasTime());
    }
}
