package mcbot.agent.provider;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.List;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.exception.AgentException;
import mcbot.agent.provider.domain.CompletionResult;
import mcbot.agent.context.domain.ToolCall;
import org.junit.Test;

public class OpenAiCompletionParserTest extends AgentTest {

    @Test
    public void parses_text_and_tool_calls() {
        String json =
                """
                {"choices":[{"message":{"content":"","tool_calls":[{"id":"c1","type":"function",\
                "function":{"name":"ping","arguments":"{\\"x\\":1}"}}]}}]}\
                """;
        CompletionResult result =
                OpenAiCompletionParser.parseChatCompletion(JsonParser.parseString(json).getAsJsonObject(), "ds");
        assertEquals("", result.getText());
        assertEquals(1, result.getToolCalls().size());
        assertEquals("ping", result.getToolCalls().get(0).getName());
        assertEquals("1", result.getToolCalls().get(0).getArguments().get("x").toString());
    }

    @Test
    public void onlyTheArgumentsEnvelopeIsRepaired() {
        String text = "  quote \" and slash \\ ,} ,] ```json\n{},\n```  ";
        String json = "{\"text\":" + new JsonPrimitive(text) + ",\"ids\":[9007199254740993, ],}";
        var response = new JsonObject();
        response.add("choices", JsonParser.parseString("""
                [{"message":{"content":"```json\\n{bad}\\n```","tool_calls":[{"id":"c2","function":{"name":"echo"}}]}}]
                """));
        var function = response.getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message")
                .getAsJsonArray("tool_calls").get(0).getAsJsonObject().getAsJsonObject("function");
        for (var input : List.of(json, new JsonPrimitive(json).toString(), "  ```json\n" + json + "\n``` ")) {
            function.addProperty("arguments", input);
            var result = OpenAiCompletionParser.parseChatCompletion(response, "ds");
            assertEquals("```json\n{bad}\n```", result.getText());
            assertEquals(1, result.getToolCalls().size());
            var call = result.getToolCalls().get(0);
            assertEquals("c2", call.getId());
            assertEquals(text, call.getArguments().get("text"));
            assertEquals("9007199254740993", ((List<?>) call.getArguments().get("ids")).get(0).toString());
        }
    }

    @Test
    public void malformedArgumentsAreNotExecutedAsEmptyCalls() {
        var response = JsonParser.parseString("""
                {"choices":[{"message":{"tool_calls":[{"id":"c1","function":{"name":"echo"}}]}}]}
                """).getAsJsonObject();
        var function = response.getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message")
                .getAsJsonArray("tool_calls").get(0).getAsJsonObject().getAsJsonObject("function");
        assertThrows(AgentException.class, () -> OpenAiCompletionParser.parseChatCompletion(response, "ds"));
        function.add("arguments", null);
        assertThrows(AgentException.class, () -> OpenAiCompletionParser.parseChatCompletion(response, "ds"));
        for (String arguments : new String[]{"", "{", "{bad:1}", "[]", "null", "{} {}", "{,}", "{\"a\":[,]}",
                "{\"a\":1,,}", "{\"a\":[1,,2]}", "{\"a\":1,\"a\":2}", "{\"a\":[{\"b\":1,\"\\u0062\":2}]}",
                "{\"a\":" + "[".repeat(65) + "]".repeat(65) + "}", new JsonPrimitive(new JsonPrimitive("{}").toString()).toString(),
                "```json\n{}", "```json\n{}\n```\n```json\n{}\n```", "before ```json\n{}\n```", "```json\n{}\n``` after"}) {
            function.addProperty("arguments", arguments);
            assertThrows(AgentException.class, () -> OpenAiCompletionParser.parseChatCompletion(response, "ds"));
        }
    }

    private static final String SUFFIX_TOOL_REQUEST =
            "{\"kind\":\"tool_request\",\"time\":\"2026-12-17T02:08:35.935946Z\","
                    + "\"name\":\"move_to\",\"arguments\":{\"reference_id\":\"sender\"}}";

    private static void assertPromotedMoveTo(CompletionResult result, String expectedText) {
        assertEquals(expectedText, result.getText());
        assertEquals(1, result.getToolCalls().size());
        ToolCall call = result.getToolCalls().get(0);
        assertEquals("move_to", call.getName());
        assertEquals("sender", call.getArguments().get("reference_id"));
        var wire = ProviderHttpSupport.chatMessagesJson(
                List.of(assistantFrom(result)), false);
        String serialized = wire.toString();
        assertEquals(-1, serialized.indexOf("tool_request"));
        assertTrue(serialized.contains("tool_calls"));
        assertTrue(serialized.contains("move_to"));
    }

    private static ChatMessage assistantFrom(CompletionResult result) {
        ChatMessage message = new ChatMessage();
        message.setRole("assistant");
        message.setContent(result.getText());
        message.setToolCalls(result.getToolCalls());
        return message;
    }

    @Test
    public void addCallFromEnvelope() {
        CompletionResult result = new CompletionResult();
        JsonObject envelope = JsonParser.parseString(SUFFIX_TOOL_REQUEST).getAsJsonObject();
        ProviderHttpSupport.addCall(result, null, envelope.get("name"), envelope.get("arguments"));
        assertEquals(1, result.getToolCalls().size());
    }

    @Test
    public void tryPromoteDirectly() {
        CompletionResult result = new CompletionResult();
        result.setText(SUFFIX_TOOL_REQUEST);
        ContentSuffixToolRequest.tryPromote(result);
        assertPromotedMoveTo(result, "");
    }

    @Test
    public void promotesTrailingToolRequestJson() {
        String json = "{\"choices\":[{\"message\":{\"content\":" + new JsonPrimitive(SUFFIX_TOOL_REQUEST) + "}}]}";
        CompletionResult result =
                OpenAiCompletionParser.parseChatCompletion(JsonParser.parseString(json).getAsJsonObject(), "bl");
        assertPromotedMoveTo(result, "");
    }

    @Test
    public void promotesToolRequestAfterAssistantPrefix() {
        String content = "<message>我过来。</message>\n" + SUFFIX_TOOL_REQUEST;
        String json = "{\"choices\":[{\"message\":{\"content\":" + new JsonPrimitive(content) + "}}]}";
        CompletionResult result =
                OpenAiCompletionParser.parseChatCompletion(JsonParser.parseString(json).getAsJsonObject(), "bl");
        assertPromotedMoveTo(result, "<message>我过来。</message>");
        var row = ProviderHttpSupport.chatMessagesJson(List.of(assistantFrom(result)), false)
                .get(0).getAsJsonObject();
        assertEquals("<message>我过来。</message>", row.get("content").getAsString());
    }

    @Test
    public void promotesFencedTrailingToolRequest() {
        String content = "```json\n" + SUFFIX_TOOL_REQUEST + "\n```";
        String json = "{\"choices\":[{\"message\":{\"content\":" + new JsonPrimitive(content) + "}}]}";
        CompletionResult result =
                OpenAiCompletionParser.parseChatCompletion(JsonParser.parseString(json).getAsJsonObject(), "bl");
        assertPromotedMoveTo(result, "");
    }

    @Test
    public void nativeToolCallsIgnoreTrailingToolRequest() {
        String content = SUFFIX_TOOL_REQUEST;
        String json = "{\"choices\":[{\"message\":{\"content\":" + new JsonPrimitive(content) + ",\"tool_calls\":["
                + "{\"id\":\"c1\",\"function\":{\"name\":\"ping\",\"arguments\":\"{}\"}}]}}]}";
        CompletionResult result =
                OpenAiCompletionParser.parseChatCompletion(JsonParser.parseString(json).getAsJsonObject(), "bl");
        assertEquals(content, result.getText());
        assertEquals(1, result.getToolCalls().size());
        assertEquals("ping", result.getToolCalls().get(0).getName());
    }

    @Test
    public void doesNotPromoteEmbeddedOrInvalidToolRequest() {
        String embedded = "前缀 " + SUFFIX_TOOL_REQUEST + " 后缀";
        String extraField = SUFFIX_TOOL_REQUEST.replace(
                "\"name\":\"move_to\"", "\"name\":\"move_to\",\"extra\":1");
        String wrongKind = SUFFIX_TOOL_REQUEST.replace("\"kind\":\"tool_request\"", "\"kind\":\"other\"");
        String arrayArgs = SUFFIX_TOOL_REQUEST.replace(
                "\"arguments\":{\"reference_id\":\"sender\"}", "\"arguments\":[]");
        for (String content : List.of(embedded, extraField, wrongKind, arrayArgs)) {
            String json = "{\"choices\":[{\"message\":{\"content\":" + new JsonPrimitive(content) + "}}]}";
            CompletionResult result =
                    OpenAiCompletionParser.parseChatCompletion(JsonParser.parseString(json).getAsJsonObject(), "bl");
            assertEquals(content, result.getText());
            assertEquals(0, result.getToolCalls().size());
        }
    }

    @Test
    public void promotesToolRequestWithMissingArguments() {
        String content = "{\"kind\":\"tool_request\",\"name\":\"move_to\",\"time\":\"t\"}";
        String json = "{\"choices\":[{\"message\":{\"content\":" + new JsonPrimitive(content) + "}}]}";
        CompletionResult result =
                OpenAiCompletionParser.parseChatCompletion(JsonParser.parseString(json).getAsJsonObject(), "bl");
        assertEquals("", result.getText());
        assertEquals(1, result.getToolCalls().size());
        assertEquals("move_to", result.getToolCalls().get(0).getName());
        assertTrue(result.getToolCalls().get(0).getArguments().isEmpty());
    }
}
