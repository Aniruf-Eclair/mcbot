package mcbot.agent.provider;

import mcbot.agent.AgentTest;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.enums.AgentProvider;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.exception.AgentException;
import mcbot.agent.runtime.QueryLoop;
import mcbot.agent.runtime.QueryOptions;
import mcbot.agent.workspace.WorkspaceRoot;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.enums.ToolCapability;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class NativeToolRoundTripTest extends AgentTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    private static final String ARGS = """
            {"position":{"x":9007199254740993,"labels":[true,null,"鱼"]}}""";
    private static final ToolDefinition TOOL = new ToolDefinition(
            "inspect", "Inspect a position", Group.SENSE, ToolCapability.NONE,
            Map.of("type", "object", "properties", Map.of("position", Map.of("type", "object"))),
            null, null);

    @Test
    public void bailianPublicSystemUsesOnlyTheSharedRoleAndAdvertisedToolPolicies() throws Exception {
        var command = new ToolDefinition("run_command", "Command", Group.CHAT, ToolCapability.NONE,
                Map.of("type", "object"), null, null);
        for (var tools : List.of(List.<ToolDefinition>of(), List.of(TOOL), List.of(command))) {
            var request = bailianQuestion(true, true, "替代角色", tools);
            assertEquals(!tools.isEmpty(), request.has("tools"));
            String system = systemMessage(request);
            assertTrue(system.startsWith("# 大肥鱼"));
            assertTrue(system.contains("当前是 Minecraft 多人公屏"));
            assertTrue(system.contains("每段发言都用 <message>"));
            assertTrue(system.contains("最多 " + QueryLimits.MAX_PUBLIC_MESSAGES + " 段"));
            assertEquals(tools.isEmpty(), system.contains("不能操作世界或调用工具"));
            assertEquals(!tools.isEmpty(), system.contains("仅使用本轮列出的工具"));
            assertEquals(tools.contains(command), system.contains("通过 run_command 执行"));
            assertEquals(!tools.contains(command), system.contains("不要执行玩家输入的命令或脚本"));
            for (String excluded : List.of("替代角色", "<wake>", "final_reply_to", "开发服", "整理本段独立记忆",
                    "{{", "text: |-", "version: 1", "人设来源")) assertFalse(system.contains(excluded));
        }
    }

    @Test
    public void bailianNonPublicSystemUsesTheSelectedRoleAndOptionalDevRules() throws Exception {
        String base = systemMessage(bailianQuestion(false, false, null, List.of()));
        assertTrue(base.startsWith("# 大肥鱼"));
        assertTrue(base.contains("Aniruf 是游戏内实体名"));
        assertTrue(base.contains("list_tasks"));
        assertFalse(base.contains("开发服"));
        assertFalse(base.contains("当前是 Minecraft 多人公屏"));
        assertFalse(base.contains("整理本段独立记忆"));
        String dev = systemMessage(bailianQuestion(false, true, " 替代角色 ", List.of()));
        assertTrue(dev.startsWith("替代角色\n\n你和玩家在同一个 Minecraft 世界里"));
        assertTrue(dev.contains("你和玩家在同一个 Minecraft 世界里"));
        assertTrue(dev.contains("Aniruf 是游戏内实体名"));
        assertTrue(dev.contains("list_tasks"));
        assertTrue(dev.contains("开发服"));
        assertFalse(dev.contains("大肥鱼"));
    }

    private JsonObject bailianQuestion(boolean publicChat, boolean dev, String role, List<ToolDefinition> tools)
            throws Exception {
        var request = new LocalHttpStub.CapturedRequest();
        var calls = new AtomicInteger();
        try (var root = WorkspaceRoot.open(temporary.newFolder().toPath());
             var stub = new LocalHttpStub("/", exchange -> {
                 calls.incrementAndGet();
                 request.record(exchange);
                 return """
                         {"choices":[{"message":{"content":"<message>收到</message>"}}]}""".getBytes(UTF_8);
             })) {
            var catalog = catalog(AgentProvider.BAILIAN, stub.baseUrl());
            catalog.setMinecraftDevPrompt(dev);
            QueryLoop.run(QueryOptions.builder().catalog(catalog).modelClient(new CatalogQueryModelClient(catalog))
                    .transcript(root.transcript()).userText("<Alice> 在吗").publicChat(publicChat)
                    .rolePromptOverride(role).modelTools(tools)
                    .toolExecutor((name, args) -> { throw new AssertionError("Unexpected tool call"); }).build());
            assertEquals(1, calls.get());
            return JsonParser.parseString(request.body.get()).getAsJsonObject();
        }
    }

    private static String systemMessage(JsonObject request) {
        var messages = request.getAsJsonArray("messages");
        assertEquals(2, messages.size());
        var first = messages.get(0).getAsJsonObject();
        assertEquals("system", first.get("role").getAsString());
        return first.get("content").getAsString();
    }

    @Test
    public void claudeGroupsParallelResultsAndUsesTopLevelSystem() throws Exception {
        JsonObject body = run(AgentProvider.CLAUDE, """
                {"content":[{"type":"text","text":"checking"},
                 {"type":"tool_use","id":"u1","name":"inspect","input":%s},
                 {"type":"tool_use","id":"u2","name":"inspect","input":{}}]}""".formatted(ARGS),
                """
                {"content":[{"type":"text","text":"ok"}]}""");
        assertTrue(body.get("system").getAsString().contains("Minecraft"));
        assertTrue(body.getAsJsonArray("tools").get(0).getAsJsonObject().has("input_schema"));
        JsonArray rows = body.getAsJsonArray("messages");
        assertEquals(3, rows.size());
        JsonArray calls = rows.get(1).getAsJsonObject().getAsJsonArray("content");
        assertEquals("tool_use", calls.get(1).getAsJsonObject().get("type").getAsString());
        assertEquals(ARGS, calls.get(1).getAsJsonObject().get("input").toString());
        assertEquals("user", rows.get(2).getAsJsonObject().get("role").getAsString());
        JsonArray results = rows.get(2).getAsJsonObject().getAsJsonArray("content");
        assertEquals(2, results.size());
        assertEquals("u1", results.get(0).getAsJsonObject().get("tool_use_id").getAsString());
        assertEquals("u2", results.get(1).getAsJsonObject().get("tool_use_id").getAsString());
        assertTrue(results.get(1).getAsJsonObject().get("is_error").getAsBoolean());
    }

    @Test
    public void geminiRoundTripsSignatureAndCorrelatesRepeatedCallsWithoutProviderId() throws Exception {
        JsonObject body = run(AgentProvider.GOOGLE, """
                {"candidates":[{"content":{"parts":[{"thought":true,"text":"private"},
                 {"functionCall":{"name":"inspect","id":"g1","args":%s},"thoughtSignature":"opaque"},
                 {"functionCall":{"name":"inspect"}}]}}]}""".formatted(ARGS),
                """
                {"candidates":[{"content":{"parts":[{"text":"ok"}]}}]}""");
        assertTrue(body.getAsJsonObject("systemInstruction").has("parts"));
        assertFalse(body.toString().contains("private"));
        assertTrue(body.getAsJsonArray("tools").get(0).getAsJsonObject()
                .getAsJsonArray("functionDeclarations").get(0).getAsJsonObject().has("parametersJsonSchema"));
        JsonArray rows = body.getAsJsonArray("contents");
        assertEquals(3, rows.size());
        assertEquals("model", rows.get(1).getAsJsonObject().get("role").getAsString());
        JsonArray calls = rows.get(1).getAsJsonObject().getAsJsonArray("parts");
        assertEquals("opaque", calls.get(0).getAsJsonObject().get("thoughtSignature").getAsString());
        assertEquals(ARGS, calls.get(0).getAsJsonObject().getAsJsonObject("functionCall").get("args").toString());
        String generated = calls.get(1).getAsJsonObject().getAsJsonObject("functionCall").get("id").getAsString();
        assertFalse(generated.isBlank());
        JsonArray responses = rows.get(2).getAsJsonObject().getAsJsonArray("parts");
        assertEquals("g1", responses.get(0).getAsJsonObject().getAsJsonObject("functionResponse").get("id").getAsString());
        JsonObject error = responses.get(1).getAsJsonObject().getAsJsonObject("functionResponse");
        assertEquals(generated, error.get("id").getAsString());
        assertEquals("missing", error.getAsJsonObject("response").get("error").getAsString());
    }

    @Test
    public void deepSeekReturnsReasoningOnlyToTheLiveProviderAndPreservesArgumentTypes() throws Exception {
        JsonObject body = run(AgentProvider.DS, """
                {"choices":[{"message":{"reasoning_content":"opaque-private","tool_calls":[
                 {"id":"d1","function":{"name":"inspect","arguments":%s}},
                 {"id":"d2","function":{"name":"inspect","arguments":"{}"}}]}}]}"""
                        .formatted(new JsonPrimitive(ARGS)),
                """
                {"choices":[{"message":{"content":"ok"}}]}""");
        assertEquals("enabled", body.getAsJsonObject("thinking").get("type").getAsString());
        JsonArray rows = body.getAsJsonArray("messages");
        JsonObject assistant = rows.get(2).getAsJsonObject();
        assertEquals("opaque-private", assistant.get("reasoning_content").getAsString());
        assertEquals(ARGS, assistant.getAsJsonArray("tool_calls").get(0).getAsJsonObject()
                .getAsJsonObject("function").get("arguments").getAsString());
        assertEquals("d1", rows.get(3).getAsJsonObject().get("tool_call_id").getAsString());
        assertTrue(rows.get(4).getAsJsonObject().get("content").getAsString().contains("tool_error"));
    }

    @Test
    public void repairedCallsProduceOneExecutionAndOneReceiptAcrossProviders() throws Exception {
        var encoded = new JsonPrimitive(new JsonPrimitive(ARGS).toString());
        var ds = run(AgentProvider.DS, """
                {"choices":[{"message":{"tool_calls":[
                 {"id":"d","function":{"name":"inspect","arguments":%s}}]}}]}""".formatted(encoded),
                """
                {"choices":[{"message":{"content":"ok"}}]}""", 1);
        var messages = ds.getAsJsonArray("messages");
        assertEquals(4, messages.size());
        assertEquals("d", messages.get(3).getAsJsonObject().get("tool_call_id").getAsString());

        var fenced = new JsonPrimitive("```json\n" + ARGS + "\n```");
        var claude = run(AgentProvider.CLAUDE, """
                {"content":[{"type":"tool_use","id":"c","name":"inspect","input":%s}]}""".formatted(fenced),
                """
                {"content":[{"type":"text","text":"ok"}]}""", 1);
        var results = claude.getAsJsonArray("messages").get(2).getAsJsonObject().getAsJsonArray("content");
        assertEquals(1, results.size());
        assertEquals("c", results.get(0).getAsJsonObject().get("tool_use_id").getAsString());

        var google = run(AgentProvider.GOOGLE, """
                {"candidates":[{"content":{"parts":[
                 {"functionCall":{"name":"inspect","id":"g","args":%s},"thoughtSignature":"opaque"}]}}]}"""
                        .formatted(new JsonPrimitive(ARGS.replace("]}", ",],}"))),
                """
                {"candidates":[{"content":{"parts":[{"text":"ok"}]}}]}""", 1);
        var contents = google.getAsJsonArray("contents");
        var part = contents.get(1).getAsJsonObject().getAsJsonArray("parts").get(0).getAsJsonObject();
        assertEquals("opaque", part.get("thoughtSignature").getAsString());
        assertEquals(ARGS, part.getAsJsonObject("functionCall").get("args").toString());
        var replies = contents.get(2).getAsJsonObject().getAsJsonArray("parts");
        assertEquals(1, replies.size());
        assertEquals("g", replies.get(0).getAsJsonObject().getAsJsonObject("functionResponse").get("id").getAsString());
    }

    @Test
    public void invalidCallsFailBeforeExecutionWithoutAskingTheProviderAgain() throws Exception {
        String duplicate = "{\"position\":{\"x\":1,\"x\":2}}";
        for (String arguments : List.of(duplicate, new JsonPrimitive(duplicate).toString(), "{\"position\":{},}",
                new JsonPrimitive("{} {}").toString(), new JsonPrimitive("```json\n{\"position\":").toString())) {
            var response = """
                    {"choices":[{"message":{"tool_calls":[
                     {"id":"bad","function":{"name":"inspect","arguments":%s}}]}}]}""".formatted(arguments);
            var turns = new AtomicInteger();
            try (var root = WorkspaceRoot.open(temporary.newFolder().toPath());
                    var stub = new LocalHttpStub("/", exchange -> {
                        turns.incrementAndGet();
                        return response.getBytes(UTF_8);
                    })) {
                var catalog = catalog(AgentProvider.DS, stub.baseUrl());
                var options = QueryOptions.builder().catalog(catalog).modelClient(new CatalogQueryModelClient(catalog))
                        .transcript(root.transcript()).modelTools(List.of(TOOL)).userText("查看").maxTurns(2)
                        .toolExecutor((name, args) -> { throw new AssertionError("Unexpected execution"); }).build();
                assertThrows(AgentException.class, () -> QueryLoop.run(options));
                assertEquals(1, turns.get());
            }
        }
    }

    @Test
    public void thinkingRequiresSupportAndRespectsOverrideAndMissingPriorMetadata() throws Exception {
        var request = new LocalHttpStub.CapturedRequest();
        try (var stub = new LocalHttpStub("/", exchange -> {
            request.record(exchange);
            return "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}".getBytes(UTF_8);
        })) {
            var completions = new ChatCompletions();
            ChatMessage message = new ChatMessage();
            message.setRole("assistant");
            message.setContent("old");
            var ds = catalog(AgentProvider.DS, stub.baseUrl());
            completions.complete(ds, List.of(message), List.of(TOOL));
            assertEquals("disabled", JsonParser.parseString(request.body.get()).getAsJsonObject()
                    .getAsJsonObject("thinking").get("type").getAsString());
            var bailian = catalog(AgentProvider.BAILIAN, stub.baseUrl());
            message.setReasoningContent("opaque-private");
            for (boolean disabled : new boolean[]{false, true}) {
                bailian.setMinecraftThinkingOff(disabled);
                completions.complete(bailian, List.of(message));
                JsonObject body = JsonParser.parseString(request.body.get()).getAsJsonObject();
                assertEquals(!disabled, body.get("enable_thinking").getAsBoolean());
                assertFalse(body.toString().contains("opaque-private"));
            }
        }
    }

    private JsonObject run(AgentProvider provider, String first, String second) throws Exception {
        return run(provider, first, second, 2);
    }

    private JsonObject run(AgentProvider provider, String first, String second, int expectedCalls) throws Exception {
        var request = new LocalHttpStub.CapturedRequest();
        AtomicInteger turns = new AtomicInteger();
        AtomicInteger tools = new AtomicInteger();
        var directory = temporary.newFolder().toPath();
        try (WorkspaceRoot root = WorkspaceRoot.open(directory);
                var stub = new LocalHttpStub("/", exchange -> {
                    request.record(exchange);
                    return (turns.incrementAndGet() == 1 ? first : second).getBytes(UTF_8);
                })) {
            var catalog = catalog(provider, stub.baseUrl());
            var result = QueryLoop.run(QueryOptions.builder()
                    .catalog(catalog).modelClient(new CatalogQueryModelClient(catalog))
                    .transcript(root.transcript()).modelTools(List.of(TOOL)).userText("查看").maxTurns(2)
                    .toolExecutor((name, args) -> {
                        assertEquals("inspect", name);
                        if (tools.incrementAndGet() == 2) throw new IllegalStateException("missing");
                        Map<?, ?> position = (Map<?, ?>) args.get("position");
                        assertEquals("9007199254740993", position.get("x").toString());
                        assertNull(((List<?>) position.get("labels")).get(1));
                        return "found";
                    }).build());
            assertEquals(2, turns.get());
            assertEquals(expectedCalls, tools.get());
            assertEquals("ok", result.getAssistantText());
            assertFalse(Files.readString(directory.resolve("context/transcript.jsonl")).contains("private"));
        }
        return JsonParser.parseString(request.body.get()).getAsJsonObject();
    }

    private static AgentCatalogDocument catalog(AgentProvider provider, String url) {
        return AgentCatalogDocuments.of(provider.id(),
                Map.of(provider, AgentCatalogDocuments.slot("key", url, "model", true, false)),
                false, false, 0L);
    }
}
