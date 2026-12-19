package mcbot.agent.runtime;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import mcbot.agent.compat.AgentArgumentCompat;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.exception.AgentException;
import mcbot.agent.runtime.domain.ToolExecutionResult;
import mcbot.agent.context.domain.StructuredObservationPack;
import mcbot.agent.runtime.ObservationDeliveryRollback;
import mcbot.agent.runtime.port.QueryLocalTools;
import mcbot.agent.runtime.port.QueryToolExecutor;
import mcbot.common.result.append.ResultAppendScope;
import mcbot.agent.tool.MovementReceipts;
import mcbot.agent.tool.ToolCatalog;
import mcbot.agent.tool.domain.MovementReceipt;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.mcp.wire.ModJson;

/** One assistant batch. Budget checks and previews never invoke the executor. */
final class ToolCallRunner {
    private static final int MAX_MOVEMENT_APPEND_CHARS = 512;
    private static final String OVERSIZED = "{\"truncated\":true,\"error\":\"Reply exceeds budget. Return fewer fields\"}";
    private final ChatMessage assistant;
    private final QuerySkills skills;
    private final QueryLocalTools local;
    private final String playerText;
    private final List<ChatMessage> receipts = new ArrayList<>();
    // Keep each validated observation alongside its call independently of the model message content.
    private final MovementReceipt[] movementReceipts;
    private final String[] movementPreviews;
    private final Map<String, ToolCapability> capabilities;
    private final Map<String, ToolDefinition> toolsByName;
    private final int charLimit;
    private int spareTokens;
    private IntPredicate fitsWindow;
    private ObservationDeliveryRollback rollback = ObservationDeliveryRollback.NONE;

    ToolCallRunner(ChatMessage assistant, List<ToolDefinition> advertised, QuerySkills skills,
                   QueryLocalTools local, String playerText) {
        this.local = local;
        this.playerText = playerText;
        this.assistant = assistant;
        this.skills = skills;
        // Dispatch against this turn's catalog even when the next turn is answer-only.
        capabilities = ToolCatalog.capabilityIndex(advertised);
        toolsByName = advertised.stream().collect(Collectors.toUnmodifiableMap(ToolDefinition::getName, Function.identity(),
                (left, right) -> left));
        var calls = assistant.getToolCalls();
        if (calls.size() + 2 > QueryLimits.MAX_TOOL_BATCH_ENTRIES) {
            throw AgentException.invalidArgument("Tool batch exceeds the message budget");
        }
        movementReceipts = new MovementReceipt[calls.size()];
        movementPreviews = new String[calls.size()];
        charLimit = Math.min(QueryLimits.MAX_TOOL_RESULT_CHARS, QueryLimits.MAX_TOOL_BATCH_CHARS / calls.size());
        for (var call : calls) {
            var receipt = new ChatMessage();
            receipt.setRole("tool");
            receipt.setToolCallId(missingName(call) || call.getId() == null ? "" : call.getId());
            receipt.setRuntimeInvocationId(call.getRuntimeInvocationId());
            receipt.setName(missingName(call) ? "unknown" : call.getName());
            receipts.add(receipt);
        }
    }

    /** Public chat pins the last player envelope. Older history can give way to this complete batch. */
    void reserve(List<ChatMessage> window, String system, List<ToolDefinition> tools, int inputBudget,
            ObservationDeliveryRollback rollback) {
        this.rollback = rollback == null ? ObservationDeliveryRollback.NONE : rollback;
        var ids = new HashSet<String>();
        for (var call : assistant.getToolCalls()) {
            if (missingName(call) || call.getId() == null || call.getId().isBlank() || !ids.add(call.getId())) {
                throw AgentException.invalidArgument("Tool batch requires names and unique call IDs");
            }
        }
        var required = new ArrayList<ChatMessage>();
        required.add(window.stream().filter(message -> "user".equals(message.getRole())).reduce((a, b) -> b)
                .orElseThrow(() -> AgentException.invalidArgument("Missing current tool prompt")));
        required.add(assistant);
        // Validated movement evidence fits in full. Other receipts share the remaining preview budget.
        for (int i = 0; i < receipts.size(); i++) {
            var receipt = receipts.get(i);
            if (movementReceipts[i] != null) {
                receipt.setContent(MovementReceipts.project(movementReceipts[i]));
                continue;
            }
            if (local != null && local.handles(assistant.getToolCalls().get(i))) {
                receipt.setContent(OVERSIZED);
                continue;
            }
            var movement = ToolCatalog.movementSpelling(receipt.getName(), capabilities);
            var capability = ToolCatalog.capability(movement, capabilities);
            if (ToolCatalog.isPerception(capability) && this.rollback.perceptionReservePlaceholder()) {
                receipt.setContent(StructuredObservationPack.reservationPlaceholder());
            } else if (ToolCatalog.isPerception(capability)) {
                receipt.setContent("{\"truncated\":true,\"success\":false}");
            } else {
                receipt.setContent(ToolCatalog.isMovement(capability) ? MovementReceipts.reservation(capability)
                        : "{\"truncated\":true,\"success\":false}");
            }
        }
        required.addAll(receipts);
        if (!skills.empty()) skills.fit(ConversationWindow.measure(required, system, tools), inputBudget);
        String projected = skills.prompt(system);
        ConversationWindow.forQuery(required, projected, tools, inputBudget, skills.modelWindow());
        spareTokens = inputBudget - ConversationWindow.estimateTokens(required, projected, tools);
        fitsWindow = extra -> {
            // A token covers at most four characters. Only large windows can hit the separate character ceiling.
            if (inputBudget - spareTokens + extra <= QueryLimits.historyChars(skills.modelWindow()) / 4) return true;
            try {
                ConversationWindow.forQuery(required, projected, tools, inputBudget, skills.modelWindow());
                return true;
            } catch (AgentException tooLarge) {
                return false;
            }
        };
    }

    /** Provider calibration can shrink the final window even when there is no new work to execute. */
    void refit(List<ChatMessage> window, String system, List<ToolDefinition> tools, int inputBudget) {
        var saved = receipts.stream().map(ChatMessage::getContent).toList();
        reserve(window, system, tools, inputBudget, rollback);
        for (int i = 0; i < receipts.size(); i++) {
            if (movementReceipts[i] == null) preview(i, saved.get(i), ConversationWindow.estimateTokens(receipts.get(i)));
        }
        fitMovementAppends();
    }

    List<ChatMessage> run(QueryToolExecutor executor, BooleanSupplier aborted, PublicToolTrace trace, PublicActions actions) {
        for (int i = 0; i < receipts.size(); i++) {
            if (aborted.getAsBoolean()) return List.of();
            var call = assistant.getToolCalls().get(i);
            var receipt = receipts.get(i);
            int reserved = fitsWindow == null ? 0 : ConversationWindow.estimateTokens(receipt);
            String text = execute(i, call, receipt, executor, trace, actions, aborted);
            if (aborted.getAsBoolean()) return List.of();
            if (fitsWindow == null) {
                receipt.setContent(ToolReceiptPreview.plain(text, charLimit));
            } else if (movementReceipts[i] != null) {
                receipt.setContent(MovementReceipts.project(movementReceipts[i]));
                spareTokens += reserved - ConversationWindow.estimateTokens(receipt);
            } else {
                preview(i, text, reserved);
            }
            if (local != null && local.handles(call) && local.maxActions(call.getName()) == 0
                    && !receipt.isToolError() && text.equals(receipt.getContent())) {
                skills.supplied(call);
            }
            if (executor != null) {
                StructuredObservationDelivery.pin(receipt, executor.structuredObservationPack(), rollback);
            }
        }
        fitMovementAppends();
        return receipts;
    }

    /** Spend only what remains after all movement facts and other previews have been fitted. */
    private void fitMovementAppends() {
        for (int i = 0; i < receipts.size(); i++) {
            var candidate = movementPreviews[i];
            if (candidate == null) continue;
            var receipt = receipts.get(i);
            var base = receipt.getContent();
            int before = ConversationWindow.estimateTokens(receipt);
            receipt.setContent(candidate);
            if (fitsWindow == null) continue;
            int extra = ConversationWindow.estimateTokens(receipt) - before;
            if (extra <= spareTokens && fitsWindow.test(extra)) spareTokens -= extra;
            else receipt.setContent(base);
        }
    }

    /** Snapshot the trusted note once. The checked text contains only the movement projection. */
    private String movementPreview(ToolExecutionResult checked) {
        var relation = checked.getModelAppend();
        if (relation == null || checked.getIssue() != null || checked.getMovement() == null) return null;
        try {
            // A snapshot enables the wire writer's object-cycle guard even for an independent note.
            var note = ModJson.toTree(relation.getResult(), new ResultAppendScope().freeze());
            if (!note.isJsonObject() || note.getAsJsonObject().size() == 0
                    || note.toString().length() > MAX_MOVEMENT_APPEND_CHARS) return null;
            var display = ModJson.parseObject(checked.getText());
            display.add("append", ModJson.attachmentTree(note));
            var candidate = display.toString();
            return candidate.length() <= charLimit ? candidate : null;
        } catch (RuntimeException invalidNote) {
            return null;
        }
    }

    private void preview(int i, String text, int reserved) {
        var receipt = receipts.get(i);
        int share = spareTokens / (receipts.size() - i);
        String preview = ToolReceiptPreview.fit(text, charLimit, candidate -> {
            receipt.setContent(candidate);
            int extra = ConversationWindow.estimateTokens(receipt) - reserved;
            return extra <= share && fitsWindow.test(extra);
        });
        if (local != null && local.handles(assistant.getToolCalls().get(i)) && !preview.equals(text)) {
            // A truncated skill or computed value must never look like an intact result.
            receipt.setToolError(true);
            preview = OVERSIZED;
        }
        receipt.setContent(preview);
        spareTokens += reserved - ConversationWindow.estimateTokens(receipt);
    }

    private static Map<String, Object> arguments(ToolCall call) {
        return call.getArguments() == null ? Map.of() : call.getArguments();
    }

    private Map<String, Object> dispatchArguments(ToolCall call) {
        Map<String, Object> args = arguments(call);
        var tool = toolsByName.get(call.getName());
        if (tool == null) {
            return args;
        }
        return AgentArgumentCompat.normalize(args, tool.getInputSchema());
    }

    private String execute(int index, ToolCall call, ChatMessage receipt, QueryToolExecutor executor,
                           PublicToolTrace trace, PublicActions actions, BooleanSupplier aborted) {
        if (missingName(call)) {
            receipt.setToolError(true);
            return "Missing tool name";
        }
        if (QuerySkills.reader(call)) {
            boolean attached = skills.attached(call);
            receipt.setToolError(!attached);
            if (trace != null) trace.readSkill(attached);
            return attached ? "{\"skill\":\"attached\"}" : "{\"skill\":\"unavailable\"}";
        }
        if (trace != null) {
            boolean nested = local != null && local.handles(call);
            int limit = nested ? local.maxActions(call.getName()) : 1;
            var dispatch = new PublicDispatch(executor, actions, aborted, nested, limit);
            ToolExecutionResult outcome;
            try {
                outcome = nested ? local.execute(call, playerText, dispatch::invoke) : dispatch.invoke(call);
            } finally {
                dispatch.finish();
            }
            trace.record(call.getName(), outcome);
            movementReceipts[index] = outcome.getMovement();
            if (!nested) movementPreviews[index] = movementPreview(outcome);
            receipt.setToolError(outcome.getIssue() != null);
            return outcome.getText();
        }
        try {
            String text = executor.execute(call.getName(), dispatchArguments(call));
            return text == null ? "" : text;
        } catch (RuntimeException error) {
            receipt.setToolError(true);
            return error.getMessage() == null ? String.valueOf(error) : error.getMessage();
        }
    }

    /** The Lua worker may unwind after its waiting query timed out. Never mutate the frame after finish. */
    @RequiredArgsConstructor
    private final class PublicDispatch {
        private final QueryToolExecutor executor;
        private final PublicActions actions;
        private final BooleanSupplier aborted;
        private final boolean nested;
        private final int limit;
        private int calls;
        private boolean closed;
        private String pending;

        ToolExecutionResult invoke(ToolCall call) {
            String requested = call.getName();
            String movement = ToolCatalog.movementSpelling(requested, capabilities);
            var movementCapability = ToolCatalog.capability(movement, capabilities);
            Map<String, Object> args;
            synchronized (this) {
                if (closed || aborted.getAsBoolean() || ++calls > limit
                        || nested && !toolsByName.containsKey(requested)) return unavailable();
                args = dispatchArguments(call);
                if (ToolCatalog.isMovement(movementCapability)) args = actions.normalizeMovementArgs(requested, args);
            }
            ToolExecutionResult outcome;
            try {
                if (ToolCatalog.isLegacyMovement(movement)) {
                    outcome = unavailable();
                } else {
                    Predicate<String> admission = resolved -> admit(requested, resolved);
                    var receipt = nested ? executor.executeNested(requested, args, admission)
                            : executor.executePublic(requested, args, admission);
                    outcome = PublicToolReceipts.checked(receipt, capabilities);
                }
            } catch (RuntimeException failure) {
                var issue = Thread.currentThread().isInterrupted() ? PublicToolIssue.INTERRUPTED : PublicToolIssue.FAILED;
                outcome = new ToolExecutionResult(null, issue.getNotice(), issue);
            }
            synchronized (this) {
                if (closed) return unavailable();
                pending = null;
                var resolved = outcome.getResolvedName();
                if (resolved != null && !actions.matchesMovementName(requested, resolved)) outcome = unavailable();
                // Keep the requested safe movement tool on transport failure without a resolved name.
                if (outcome.getResolvedName() == null && ToolCatalog.isMovement(movementCapability)
                        && actions.matchesMovementName(requested, movement)) {
                    outcome.setResolvedName(movement);
                }
                if (nested) {
                    if (outcome.getResolvedName() == null && outcome.getIssue() != null) outcome.setResolvedName(requested);
                    skills.nested(requested);
                }
                var direct = !nested && assistant.getToolCalls().size() == 1 && resolved != null
                        ? toolsByName.get(resolved) : null;
                actions.record(outcome, args, direct);
                return outcome;
            }
        }

        private synchronized boolean admit(String requested, String resolved) {
            if (closed || aborted.getAsBoolean() || nested && !requested.equals(resolved)
                    || !actions.admit(requested, resolved)) return false;
            pending = resolved;
            return true;
        }

        synchronized void finish() {
            closed = true;
            if (pending != null) actions.record(pending,
                    aborted.getAsBoolean() ? PublicToolIssue.INTERRUPTED : PublicToolIssue.TIMEOUT);
        }
    }

    private static ToolExecutionResult unavailable() {
        var issue = PublicToolIssue.UNAVAILABLE;
        return new ToolExecutionResult(null, issue.getNotice(), issue);
    }

    private static boolean missingName(ToolCall call) {
        return call == null || call.getName() == null || call.getName().isBlank();
    }
}
