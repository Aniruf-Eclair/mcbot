package mcbot.agent.provider;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.Getter;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.exception.AgentException;
import mcbot.agent.provider.domain.CompletionResult;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.common.compat.StructuredArguments;
import mcbot.common.compat.ToolJson;
import mcbot.common.http.JsonArgumentValues;
import mcbot.mcp.catalog.domain.ToolDefinition;

final class ProviderHttpSupport {

    static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(300);
    static final Duration SUMMARY_TIMEOUT = Duration.ofSeconds(25);

    private static final Gson GSON = new GsonBuilder().serializeNulls().create();

    private final HttpClient httpClient;
    private final Duration timeout;
    @Getter private final Integer summaryTokens;
    @Getter private Integer status;
    @Getter private final ModelImage image;

    ProviderHttpSupport(HttpClient httpClient, Integer summaryTokens) {
        this(httpClient, summaryTokens, null);
    }

    ProviderHttpSupport(HttpClient httpClient, Integer summaryTokens, ModelImage image) {
        this.image = image;
        this.httpClient = httpClient;
        this.summaryTokens = summaryTokens;
        timeout = summaryTokens != null ? SUMMARY_TIMEOUT : REQUEST_TIMEOUT;
    }

    /** Truncated model text must never displace a complete summary. Some compatible APIs omit this field. */
    void checkSummaryStop(JsonElement reason) {
        if (summaryTokens == null || reason == null || reason.isJsonNull()) return;
        String value = reason.getAsString();
        if (!"stop".equalsIgnoreCase(value) && !"end_turn".equals(value) && !"stop_sequence".equals(value)) {
            throw AgentException.invalidArgument("Incomplete model summary");
        }
    }

    static JsonArray openAiToolsJson(List<ToolDefinition> tools) {
        JsonArray array = new JsonArray();
        for (JsonElement definition : definitions(tools, "parameters")) {
            JsonObject row = new JsonObject();
            row.addProperty("type", "function");
            row.add("function", definition);
            array.add(row);
        }
        return array.isEmpty() ? null : array;
    }

    static JsonArray definitions(List<ToolDefinition> tools, String schemaField) {
        JsonArray array = new JsonArray();
        if (tools == null || tools.isEmpty()) {
            return array;
        }
        for (ToolDefinition tool : tools) {
            if (tool == null || tool.getName() == null || tool.getName().isBlank()) {
                continue;
            }
            JsonObject function = new JsonObject();
            function.addProperty("name", tool.getName());
            if (tool.getDescription() != null && !tool.getDescription().isBlank()) {
                function.addProperty("description", tool.getDescription());
            }
            function.add(schemaField, inputSchemaJson(tool.getInputSchema()));
            array.add(function);
        }
        return array;
    }

    private static JsonElement inputSchemaJson(Map<String, Object> inputSchema) {
        if (inputSchema == null || inputSchema.isEmpty()) {
            JsonObject empty = new JsonObject();
            empty.addProperty("type", "object");
            empty.add("properties", new JsonObject());
            return empty;
        }
        return GSON.toJsonTree(inputSchema);
    }

    static JsonArray chatMessagesJson(List<ChatMessage> messages, boolean includeReasoning) {
        JsonArray array = new JsonArray();
        if (messages == null) {
            return array;
        }
        for (ChatMessage message : messages) {
            if (message == null) {
                continue;
            }
            String role = message.getRole() == null ? "user" : message.getRole().trim();
            if (role.isEmpty()) {
                role = "user";
            }
            JsonObject row = new JsonObject();
            row.addProperty("role", role);
            if (includeReasoning && "assistant".equals(role) && message.getReasoningContent() != null) {
                row.addProperty("reasoning_content", message.getReasoningContent());
            }
            if ("tool".equals(role)) {
                if (message.getToolCallId() != null) {
                    row.addProperty("tool_call_id", message.getToolCallId());
                }
                if (message.getName() != null) {
                    row.addProperty("name", message.getName());
                }
                String text = message.getContent() == null ? "" : message.getContent();
                row.addProperty("content", message.isToolError() ? "[tool_error] " + text : text);
            } else if (message.getToolCalls() != null && !message.getToolCalls().isEmpty()) {
                String content = message.getContent();
                if (content == null || content.isBlank()) {
                    row.add("content", JsonNull.INSTANCE);
                } else {
                    row.addProperty("content", content);
                }
                row.add("tool_calls", toolCallsJson(message.getToolCalls()));
            } else {
                row.addProperty("content", message.getContent() == null ? "" : message.getContent());
            }
            array.add(row);
        }
        return array;
    }

    private static JsonArray toolCallsJson(List<ToolCall> toolCalls) {
        JsonArray array = new JsonArray();
        for (ToolCall call : toolCalls) {
            if (call == null) {
                continue;
            }
            JsonObject row = new JsonObject();
            row.addProperty("id", call.getId() == null ? "" : call.getId());
            row.addProperty("type", "function");
            JsonObject function = new JsonObject();
            function.addProperty("name", call.getName() == null ? "" : call.getName());
            function.addProperty("arguments", arguments(call).toString());
            row.add("function", function);
            array.add(row);
        }
        return array;
    }

    static JsonElement arguments(ToolCall call) {
        return call.getArguments() == null ? new JsonObject() : GSON.toJsonTree(call.getArguments());
    }

    String encodedImage() {
        return Base64.getEncoder().encodeToString(image.getPng());
    }

    /** Keep grouped tool replies contiguous and before the image, without mutating conversation history. */
    static JsonArray userBlocks(JsonArray rows, String field) {
        if (!rows.isEmpty()) {
            var last = rows.get(rows.size() - 1).getAsJsonObject();
            if ("user".equals(last.get("role").getAsString())) return last.getAsJsonArray(field);
        }
        return appendBlocks(rows, "user", field);
    }

    static JsonObject textBlock(String text) {
        var block = new JsonObject();
        block.addProperty("type", "text");
        block.addProperty("text", text);
        return block;
    }

    static JsonArray appendBlocks(JsonArray messages, String role, String field) {
        JsonObject message = new JsonObject();
        message.addProperty("role", role);
        JsonArray blocks = new JsonArray();
        message.add(field, blocks);
        messages.add(message);
        return blocks;
    }

    static ToolCall addCall(CompletionResult result, JsonElement id, JsonElement name, JsonElement arguments) {
        if (name == null || !name.isJsonPrimitive() || !name.getAsJsonPrimitive().isString()
                || name.getAsString().isBlank()) {
            throw AgentException.invalidArgument("Tool call requires a name and object arguments");
        }
        String key = id == null ? "call_" + UUID.randomUUID().toString().replace("-", "") : id.getAsString();
        if (key.isBlank() || result.getToolCalls().stream().anyMatch(call -> key.equals(call.getId()))) {
            throw AgentException.invalidArgument("Missing or duplicate tool call id");
        }
        ToolCall call = new ToolCall();
        call.setId(key);
        call.setName(name.getAsString());
        var object = StructuredArguments.decodeObject(arguments, AgentException::invalidArgument);
        call.setArguments(JsonArgumentValues.toMap(object));
        result.getToolCalls().add(call);
        return call;
    }

    static JsonObject parseJsonObject(String body) {
        return ToolJson.readObject(body, AgentException::invalidArgument);
    }

    String postJson(
            URI uri,
            JsonObject body,
            String... headers)
            throws IOException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()));
        for (int i = 0; i + 1 < headers.length; i += 2) {
            builder.header(headers[i], headers[i + 1]);
        }
        HttpResponse<String> response;
        try {
            response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("HTTP request interrupted", ex);
        } catch (IOException ex) {
            // Distinguish transport failures from transcript I/O in the same query.
            throw AgentException.providerNetwork(ex);
        }
        status = response.statusCode();
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            // A proxy can echo authorization headers or private context in its response body.
            throw AgentException.providerHttp(response.statusCode());
        }
        return response.body() == null ? "" : response.body();
    }
}
