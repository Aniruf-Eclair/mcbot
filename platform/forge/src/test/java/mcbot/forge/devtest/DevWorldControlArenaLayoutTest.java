package mcbot.forge.devtest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DevWorldControlArenaLayoutTest {

    @Test
    public void consoleCommands_coverRunwaySpawnAndTeleport() {
        var commands = DevWorldControlArenaLayout.consoleCommands();
        assertEquals(6, commands.size());
        assertTrue(commands.get(0).startsWith("fill "));
        assertTrue(commands.stream().anyMatch(c -> c.startsWith("setworldspawn ")));
        assertTrue(commands.stream().anyMatch(c -> c.contains("minecraft:cobblestone")));
        assertTrue(commands.stream().anyMatch(c -> c.contains("name=Aniruf")));
    }
}