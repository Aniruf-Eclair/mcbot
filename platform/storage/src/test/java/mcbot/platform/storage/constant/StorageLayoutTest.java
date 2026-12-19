package mcbot.platform.storage.constant;

import java.nio.file.Path;
import mcbot.platform.storage.WorldStorage;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class StorageLayoutTest {

    @Test
    public void layoutConstants_matchEstablishedPaths() {
        assertEquals("mcbot-mcp.json", StorageLayout.MCP_MARKER_FILE);
        assertEquals("serverconfig", StorageLayout.SERVER_CONFIG_SEGMENT);
        assertEquals("mcbot-workspace", StorageLayout.AGENT_WORKSPACE_SEGMENT);
        assertEquals("mcbot-server.toml", StorageLayout.SERVER_CONFIG_FILE);
        assertEquals("logs/mcbot", StorageLayout.LOG_DIRECTORY_RELATIVE);
        assertEquals("mcbot.log", StorageLayout.LOG_FILE_NAME);
        assertEquals("mcbot-data", StorageLayout.JSON_TABLE_DATA_SEGMENT);
    }

    @Test
    public void workspaceAndServerConfigAreSiblingsUnderEachWorld() {
        WorldStorage first = () -> Path.of("saves", "first");
        WorldStorage second = () -> Path.of("saves", "second");
        assertEquals(Path.of("saves", "first", "mcbot-workspace"), first.agentWorkspaceDirectory());
        assertEquals(Path.of("saves", "second", "mcbot-workspace"), second.agentWorkspaceDirectory());
        assertEquals(Path.of("saves", "first", "serverconfig", "mcbot-server.toml"), first.serverConfigFile());
    }
}