package mcbot.mcp.catalog.port;

import mcbot.mcp.catalog.domain.ToolCatalogSnapshot;

/**
 * World-scoped read-only directory. Pass the issued snapshot back to the in-process dispatcher
 * for execution. After close, a world change or a registry refresh, old snapshots are display-only.
 */
@FunctionalInterface
public interface ToolCatalogSource {
    ToolCatalogSnapshot snapshot();
}
