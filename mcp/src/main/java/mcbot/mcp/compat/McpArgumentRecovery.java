package mcbot.mcp.compat;

import com.google.gson.JsonObject;
import java.util.function.BiConsumer;

/**
 * An opt-in correction step for a controller's JSON tools, after common spelling and type
 * normalization and before strict schema validation. Report only canonical field names and
 * fixed reason codes. The dispatcher attaches them to the successful result's issues array.
 */
@FunctionalInterface
public interface McpArgumentRecovery {
    void recoverArguments(JsonObject arguments, BiConsumer<String, String> report);
}
