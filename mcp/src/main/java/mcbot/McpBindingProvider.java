package mcbot;

import java.util.function.Function;
import mcbot.mcp.registry.McpToolRegistry;

/** Contributes feature-owned argument bindings, schema patches, or presets to the MCP registry. */
public interface McpBindingProvider {
    /** The resolver returns the requested world service, or null when that service is unavailable. */
    McpToolRegistry.Bindings bindings(Function<Class<?>, Object> services);
}
