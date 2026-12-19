package mcbot.platform.storage.constant;

/**
 * Single source for mcbot path <em>segments and file names</em> under the MC game directory and
 * world save. Loader code resolves these to absolute {@link java.nio.file.Path}s; no TOML or key
 * parsing belongs here.
 */
public final class StorageLayout {

    /** Marker file at game directory root when MCP loopback is active (dev smoke reads this). */
    public static final String MCP_MARKER_FILE = "mcbot-mcp.json";

    /**
     * World-relative folder for server-only config (Forge {@code LevelResource} id
     * {@code "serverconfig"}).
     */
    public static final String SERVER_CONFIG_SEGMENT = "serverconfig";

    /** Workspace under each separate storage root. */
    public static final String WORKSPACE_SEGMENT = "mcbot-workspace";
    public static final String AGENT_WORKSPACE_SEGMENT = WORKSPACE_SEGMENT;

    /** Primary mcbot server TOML under {@link #SERVER_CONFIG_SEGMENT}. */
    public static final String SERVER_CONFIG_FILE = "mcbot-server.toml";

    /** Rolling log directory relative to game directory when {@code mcbot.log.directory} is unset. */
    public static final String LOG_DIRECTORY_RELATIVE = "logs/mcbot";

    public static final String LOG_FILE_NAME = "mcbot.log";

    /** Directory under the game directory for JSON table files ({@code *.json} arrays). */
    public static final String JSON_TABLE_DATA_SEGMENT = "mcbot-data";

    private StorageLayout() {}
}
