package mcbot.agent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Supplier;
import mcbot.agent.catalog.mapper.AgentCatalogMapper;
import mcbot.agent.context.ChatConfig;
import mcbot.agent.context.mapper.ChatConfigMapper;
import mcbot.agent.exception.AgentException;
import mcbot.agent.protection.ContextProtection;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.common.config.ConfigSnapshot;
import mcbot.workspace.session.WorkspaceSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Binds one instance catalog directory with one world workspace root. Opening does not
 * activate the agent; call {@link #activate()} when a session should run.
 */
public final class AgentHost implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(AgentHost.class);
    private final Path catalogDirectory;
    private final Supplier<WorkspaceRoot> openWorkspace;
    private AgentCatalogMapper catalogMapper;
    private final ChatConfigMapper chatConfigMapper;
    private WorkspaceRoot workspace;
    private final ContextProtection contextProtection = new ContextProtection();
    private volatile boolean active;

    private AgentHost(Path catalogDirectory, Supplier<WorkspaceRoot> openWorkspace) {
        this.catalogDirectory = catalogDirectory.toAbsolutePath().normalize();
        this.openWorkspace = openWorkspace;
        chatConfigMapper = new ChatConfigMapper(this.catalogDirectory);
    }

    /** Opens resources and marks the host active (test and direct callers). */
    public static AgentHost open(Path catalogDirectory, Path workspaceDirectory) throws IOException {
        AgentHost host = bind(catalogDirectory, workspaceDirectory);
        host.activate();
        return host;
    }

    /** Paths only; stays inactive until {@link #activate()}. */
    public static AgentHost bind(Path catalogDirectory, Path workspaceDirectory) {
        return new AgentHost(catalogDirectory, () -> WorkspaceRoot.open(workspaceDirectory));
    }

    /** The world owns this session. Each activation borrows fresh handles for the agent. */
    public static AgentHost bind(Path catalogDirectory, WorkspaceSession session) {
        return new AgentHost(catalogDirectory, () -> WorkspaceRoot.attach(session));
    }

    public Path catalogDirectory() {
        return catalogDirectory;
    }

    public boolean isActive() {
        return active;
    }

    public synchronized void activate() throws IOException {
        if (active) {
            return;
        }
        Files.createDirectories(catalogDirectory);
        catalogMapper = new AgentCatalogMapper(catalogDirectory);
        try {
            catalogMapper.initializeIfMissing();
        } catch (RuntimeException error) {
            // Template creation is optional. The next turn will still load any locally supplied table.
            LOG.warn("Cannot initialize mcbot-data/agent_catalog.json ({})", error.getClass().getSimpleName());
        }
        try {
            chatConfigMapper.initializeIfMissing();
        } catch (RuntimeException error) {
            LOG.warn("Cannot initialize mcbot-data/agent_context.json ({})", error.getClass().getSimpleName());
        }
        workspace = openWorkspace.get();
        active = true;
    }

    public synchronized void silence() {
        if (!active) {
            return;
        }
        if (workspace != null) {
            workspace.close();
        }
        workspace = null;
        catalogMapper = null;
        active = false;
    }

    public AgentCatalogMapper catalog() {
        requireActive();
        return catalogMapper;
    }

    /** Read once on the query lane. A bad local edit must not stop public chat or change the file. */
    public ConfigSnapshot chatConfig() {
        requireActive();
        try {
            return chatConfigMapper.load();
        } catch (RuntimeException error) {
            LOG.warn("Cannot read mcbot-data/agent_context.json ({}), using defaults", error.getClass().getSimpleName());
            return ChatConfig.DEFAULTS;
        }
    }

    public WorkspaceRoot workspace() {
        requireActive();
        return workspace;
    }

    public ContextProtection contextProtection() {
        requireActive();
        return contextProtection;
    }

    @Override
    public void close() {
        silence();
    }

    private void requireActive() {
        if (!active) {
            throw AgentException.invalidArgument("Agent host is not active");
        }
    }
}
