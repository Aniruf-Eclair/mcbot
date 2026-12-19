package mcbot.agent.runtime;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.util.HashSet;
import java.util.Map;
import mcbot.agent.runtime.domain.ToolExecutionResult;
import mcbot.agent.tool.MovementReceipts;
import mcbot.agent.tool.ToolCatalog;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.agent.tool.port.GameplayCapabilityPorts;
import mcbot.mcp.catalog.enums.ToolCapability;

/** Check the original receipt before preview/truncation, including executors used without MCP. */
public final class PublicToolReceipts {
    private PublicToolReceipts() {}

    public static ToolExecutionResult checked(ToolExecutionResult result) {
        return checked(result, Map.of());
    }

    public static ToolExecutionResult checked(
            ToolExecutionResult result, Map<String, ToolCapability> capabilities) {
        if (result == null) result = new ToolExecutionResult();
        var issue = result.getIssue();
        var capability = ToolCatalog.capability(result.getResolvedName(), capabilities);
        if (capability == ToolCapability.NONE && result.getResolvedName() != null) {
            capability = PublicActions.storedToolCapability(result.getResolvedName());
        }
        if (ToolCatalog.isMovement(capability)) {
            var prior = result.getMovement();
            if (issue == null || prior != null && issue == MovementReceipts.issue(prior.getFacts())) {
                var receipt = MovementReceipts.read(capability, result.getText());
                if (receipt != null) {
                    var failure = MovementReceipts.issue(receipt.getFacts());
                    if (issue == null || issue == failure) {
                        return new ToolExecutionResult(result.getResolvedName(), MovementReceipts.project(receipt),
                                failure, receipt, failure == null ? result.getModelAppend() : null);
                    }
                }
                issue = PublicToolIssue.UNKNOWN;
            }
            return new ToolExecutionResult(result.getResolvedName(), issue.getNotice(), issue);
        }
        if (ToolCatalog.isLegacyMovement(result.getResolvedName())) issue = PublicToolIssue.UNAVAILABLE;
        if (issue == null) issue = check(capability, result.getText());
        // Non-movement views have already been rendered by the executor.
        if (issue == null) return result.getModelAppend() == null ? result
                : new ToolExecutionResult(result.getResolvedName(), result.getText(), null);
        // Structured non-console errors still carry bounded data such as coordinates and status.
        if (result.getIssue() == null && issue == PublicToolIssue.FAILED) {
            return new ToolExecutionResult(result.getResolvedName(), result.getText(), issue);
        }
        // In particular, failed multiline commands can contain output from successful lines.
        var failure = new ToolExecutionResult(result.getResolvedName(), issue.getNotice(), issue);
        failure.setMcpArgumentRejected(issue == PublicToolIssue.INVALID_ARGUMENTS && result.isMcpArgumentRejected());
        return failure;
    }

    private static PublicToolIssue check(ToolCapability capability, String text) {
        if (text == null || text.isBlank() || "null".equals(text.strip())) {
            return PublicToolIssue.UNKNOWN;
        }
        boolean command = ToolCatalog.isCommand(capability);
        boolean observe = ToolCatalog.isPerception(capability);
        if (!command && !observe && !text.stripLeading().startsWith("{")) return null;
        // Require unambiguous receipts. Never coerce "true", numbers or duplicate keys.
        try (var input = new JsonReader(new StringReader(text))) {
            input.beginObject();
            var keys = new HashSet<String>();
            Boolean success = null;
            boolean perceptionShape = false;
            while (input.hasNext()) {
                String key = input.nextName();
                if (!keys.add(key)) return PublicToolIssue.UNKNOWN;
                if ("success".equals(key)) {
                    if (input.peek() != JsonToken.BOOLEAN) return PublicToolIssue.UNKNOWN;
                    success = input.nextBoolean();
                    continue;
                }
                if (observe) {
                    var field = readPerceptionField(key, input);
                    if (field == PerceptionField.INVALID) return PublicToolIssue.UNKNOWN;
                    if (field == PerceptionField.RECOGNIZED) perceptionShape = true;
                    continue;
                }
                if (command && "output".equals(key) && input.peek() != JsonToken.STRING) return PublicToolIssue.UNKNOWN;
                input.skipValue();
            }
            input.endObject();
            if (input.peek() != JsonToken.END_DOCUMENT || keys.isEmpty()) return PublicToolIssue.UNKNOWN;
            if (Boolean.FALSE.equals(success)) return command ? PublicToolIssue.COMMAND_FAILED : PublicToolIssue.FAILED;
            if (command && success == null) return PublicToolIssue.UNKNOWN;
            if (observe && !perceptionShape) return PublicToolIssue.UNKNOWN;
            return null;
        } catch (IOException | IllegalStateException malformed) {
            return PublicToolIssue.UNKNOWN;
        }
    }

    private enum PerceptionField {
        UNRELATED,
        RECOGNIZED,
        INVALID
    }

    private static PerceptionField readPerceptionField(String key, JsonReader input) throws IOException {
        var shape = GameplayCapabilityPorts.perceptionReceipt();
        return switch (key) {
            case "truncated" -> {
                if (input.peek() != JsonToken.BOOLEAN) yield PerceptionField.INVALID;
                input.nextBoolean();
                yield PerceptionField.RECOGNIZED;
            }
            default -> {
                if (!shape.isRecognizedEvidenceField(key)) {
                    input.skipValue();
                    yield PerceptionField.UNRELATED;
                }
                if ("truncated".equals(key)) {
                    if (input.peek() != JsonToken.BOOLEAN) yield PerceptionField.INVALID;
                    input.nextBoolean();
                    yield PerceptionField.RECOGNIZED;
                }
                if (shape.isArrayEvidenceField(key)) {
                    if (input.peek() != JsonToken.BEGIN_ARRAY) yield PerceptionField.INVALID;
                    input.skipValue();
                    yield PerceptionField.RECOGNIZED;
                }
                if (shape.isObjectEvidenceField(key)) {
                    var peek = input.peek();
                    if (peek != JsonToken.BEGIN_OBJECT && peek != JsonToken.NULL) yield PerceptionField.INVALID;
                    input.skipValue();
                    yield PerceptionField.RECOGNIZED;
                }
                yield PerceptionField.INVALID;
            }
        };
    }
}
