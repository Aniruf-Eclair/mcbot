package mcbot.agent.runtime;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.context.SegmentSummaries;
import mcbot.agent.context.constant.ChatConfigKeys;
import mcbot.agent.context.constant.ChatLimits;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.PublicChatAction;
import mcbot.agent.context.domain.PublicChatInput;
import mcbot.agent.context.domain.PublicChatSummaryInput;
import mcbot.agent.context.domain.SegmentSummary;
import mcbot.agent.exception.AgentException;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.provider.port.QueryModelClient;
import mcbot.agent.runtime.domain.PublicActionResult;
import mcbot.agent.runtime.domain.PublicChatReply;
import mcbot.agent.runtime.domain.QueryLoopResult;
import mcbot.agent.runtime.enums.PublicActionStatus;
import mcbot.agent.runtime.enums.PublicChatControl;
import mcbot.agent.runtime.enums.PublicChatParseIssue;
import mcbot.agent.runtime.enums.PublicChatReplyFormat;
import mcbot.agent.runtime.enums.PublicChatReplyType;
import mcbot.agent.runtime.enums.QueryTerminalReason;
import mcbot.agent.runtime.port.QueryToolExecutor;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.protection.ContextBudgetGuard;
import mcbot.agent.protection.ContextProtection;
import mcbot.agent.protection.ContextWorkDependencies;
import mcbot.agent.protection.domain.ProtectionLease;
import mcbot.agent.context.ProtectionGroups;
import mcbot.agent.context.ProtectionInvocationKeys;
import mcbot.agent.protection.ProtectionSatisfaction;
import mcbot.agent.protection.domain.ToolRuntimeRef;
import mcbot.agent.session.PublicChatSession;
import mcbot.agent.session.domain.PublicChatFrame;
import mcbot.agent.tool.ToolCatalog;
import mcbot.agent.tool.domain.ToolPolicyParam;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.mcp.catalog.domain.ToolDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Owns one public exchange, including its optional continuation and single transcript pair. */
final class PublicChatQuery implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(PublicChatQuery.class);

    private final QueryOptions options;
    private final BooleanSupplier aborted;
    private final PublicChatSession session;
    private final boolean environment;
    private PublicChatFrame frame;
    private ChatMessage recalledPrompt;
    final ToolPolicyParam policy;
    final PublicActions activity;
    private List<String> progress = List.of();
    private int continuedAt = -1;
    private boolean ungroundedClaimContinuation;
    private boolean draftReplyContinuation;
    private PublicChatReplyFormat draftRewriteFormat;
    private PublicChatParseIssue draftRewriteParseIssue;
    private boolean draftRewriteRawStartsWithLt;
    private boolean draftRewriteHasInternalOutput;
    private List<ToolDefinition> roundTools = List.of();
    private String speech;
    private final ContextProtection protection;
    private final String queryId = UUID.randomUUID().toString();
    private ContextWorkDependencies work;
    private int toolInvocationSeq;
    private java.util.Set<String> invocationKeysSentToModel = java.util.Set.of();
    private boolean toolLeasesReleased;
    PublicChatQuery(QueryOptions options, BooleanSupplier aborted) {
        this.options = options;
        this.aborted = aborted;
        environment = options.getEnvironmentTrigger() != null;
        policy = environment ? ToolCatalog.PUBLIC_CHAT
                : options.getToolPolicy() != null ? options.getToolPolicy() : policy(options.getUserText());
        activity = new PublicActions(policy.isObservationOnly());
        session = options.getPublicSession() == null
                ? new PublicChatSession(options.getTranscript()) : options.getPublicSession();
        protection = environment ? new ContextProtection() : session.protection();
    }

    boolean environment() {
        return environment;
    }

    private boolean endedWork(ProtectionLease lease) {
        var delivery = options.getLuaDelivery();
        return delivery != null && delivery.endedWork(lease.getLeaseId());
    }

    List<ChatMessage> queryWindow(
            List<ChatMessage> conversation, String system, List<ToolDefinition> tools, int budget, int modelWindow) {
        // Resolve terminal receipts before reconstruction can reject an absent or oversized work event.
        protection.releaseEndedWork(this::endedWork);
        List<ChatMessage> merged = environment ? conversation
                : session.conversationSnapshotForProtection(conversation, frame);
        prepareQueryWindow(merged, system, tools, budget);
        var hint = ProtectionGroups.expand(protection.queryWindowProtection(), merged);
        var window = ConversationWindow.forQuery(merged, system, tools, budget, modelWindow, hint);
        invocationKeysSentToModel = invocationKeysPresentInWindow(window);
        return window;
    }

  void prepareQueryWindow(
      List<ChatMessage> conversation,
      String system,
      List<ToolDefinition> tools,
      int budget) {
        var invocations = protection.queryWindowProtection().getToolInvocationIds();
        if (conversation == null) return;
        int fixed = ConversationWindow.measure(List.of(), system, tools).estimatedCost();
        int room = Math.max(0, budget - fixed);
        for (ChatMessage message : conversation) {
            if (message == null || !"tool".equals(message.getRole())) continue;
            if (ProtectionInvocationKeys.messageMatches(message, invocations)) continue;
            String content = message.getContent();
            if (content == null) continue;
            int chars = Math.min(QueryLimits.MAX_TOOL_RESULT_CHARS, Math.max(128, room * 4));
            message.setContent(ToolReceiptPreview.plain(content, chars));
            room = Math.max(0, room - ConversationWindow.estimateTokens(message));
        }
    }

    void closeToolInvocations(List<ToolCall> calls) {
        if (calls == null || calls.isEmpty()) return;
        var ids = new java.util.HashSet<String>();
        for (ToolCall call : calls) {
            String key = ProtectionInvocationKeys.callKey(call);
            if (key != null) ids.add(key);
        }
        protection.closeToolInvocations(queryId, ids);
    }

    void guardModelRequest(
            List<ChatMessage> window,
            List<ChatMessage> conversation,
            String system,
            List<ToolDefinition> tools,
            int budget) {
        protection.releaseEndedWork(this::endedWork);
        List<ChatMessage> conversationSnapshot = environment ? conversation
                : session.conversationSnapshotForProtection(conversation, frame);
        ProtectionSatisfaction.requireSatisfied(window, protection, conversationSnapshot);
        ContextBudgetGuard.ensureProtectedWithinBudget(
                window,
                system,
                tools,
                budget,
                protection,
                conversationSnapshot,
                () -> {
                    if (recalledPrompt == null) return;
                    int pinned = conversationIndex(frame, window);
                    if (pinned >= 0) {
                        window.set(pinned, PublicChatProjection.current(
                                frame.getCurrent(), frame.getSummary(), null, options.getSelf()));
                    }
                },
                this::endedWork);
    }

    void stageObservations(QueryToolExecutor executor) {
        if (executor != null) session.stageObservations(frame, executor.observationCues());
    }

    void releaseQueryToolLeases() {
        if (toolLeasesReleased) return;
        toolLeasesReleased = true;
        protection.releaseToolQuery(queryId);
        if (!environment) session.clearActiveToolQuery(queryId);
        if (options.getToolExecutor() != null) options.getToolExecutor().clearObservationAssociation();
    }

    String queryId() {
        return queryId;
    }

    void bindRoundTools(List<ToolDefinition> tools) {
        roundTools = tools == null ? List.of() : tools;
    }

    /** Player-visible speech is sent immediately; finalize must not repeat staged lines. */
    void stageStepSpeech(ModelTurn turn) {
        if (turn == null || (!environment && frame == null)) return;
        String raw = turn.getText();
        if (raw == null || raw.isBlank() || PublicChatReplyParser.hasInternalOutput(raw)) return;
        var sender = frame == null ? null : frame.getCurrent().getSender();
        var parsed = PublicChatReplyParser.parse(raw, sender, activity);
        if (parsed.getType() == PublicChatReplyType.INVALID || parsed.getType() == PublicChatReplyType.SILENCE) return;
        boolean continuing = parsed.getControl() == PublicChatControl.CONTINUE;
        if (ungroundedClaimBlocks(parsed.getType(), continuing, hasTools(turn), parsed)) return;
        publishProgressLines(parsed.getMessages());
    }

    private void publishProgressLines(List<String> lines) {
        if (lines == null || lines.isEmpty()) return;
        var fresh = lines.stream().distinct().filter(line -> !progress.contains(line))
                .limit(QueryLimits.MAX_PUBLIC_MESSAGES - progress.size()).toList();
        if (fresh.isEmpty()) return;
        progress = new ArrayList<>(progress);
        progress.addAll(fresh);
        progress = List.copyOf(progress);
        if (options.getPublicProgress() != null) {
            options.getPublicProgress().accept(String.join("\n", fresh));
        }
    }

    boolean ungroundedClaimContinuationPending() {
        return ungroundedClaimContinuation;
    }

    boolean draftReplyContinuationPending() {
        return draftReplyContinuation;
    }

    String draftReplyReasonKey() {
        return MinecraftPrompts.publicChatRejectionReasonKey(draftRewriteFormat, draftRewriteParseIssue,
                draftRewriteRawStartsWithLt, draftRewriteHasInternalOutput);
    }

    private static int conversationIndex(PublicChatFrame frame, List<ChatMessage> window) {
        if (frame == null || frame.getCurrent() == null) return -1;
        String eventId = frame.getCurrent().getUuid();
        if (eventId == null || eventId.isBlank()) return -1;
        for (int i = window.size() - 1; i >= 0; i--) {
            ChatMessage row = window.get(i);
            if (row == null || !"user".equals(row.getRole())) continue;
            if (row.getWireEventIds() != null && row.getWireEventIds().contains(eventId)) return i;
            if (row.getContent() != null
                    && (row.getContent().contains(eventId) || row.getContent().contains("current_message"))) {
                return i;
            }
        }
        return -1;
    }

    private static java.util.Set<String> invocationKeysPresentInWindow(List<ChatMessage> window) {
        var keys = new java.util.HashSet<String>();
        if (window == null) return keys;
        for (ChatMessage message : window) {
            keys.addAll(ProtectionInvocationKeys.keysInMessage(message));
        }
        return Set.copyOf(keys);
    }

    void protectToolBatch(List<ToolCall> calls) {
        if (calls == null || calls.isEmpty()) return;
        if (!environment) session.bindToolQuery(queryId);
        var refs = new java.util.ArrayList<ToolRuntimeRef>();
        for (ToolCall call : calls) {
            if (call == null) continue;
            String key = queryId + ":" + (++toolInvocationSeq);
            call.setRuntimeInvocationId(key);
            refs.add(new ToolRuntimeRef(queryId, key));
        }
        var ids = new java.util.HashSet<String>();
        if (frame != null && frame.getCurrent() != null && frame.getCurrent().getUuid() != null) {
            ids.add(frame.getCurrent().getUuid());
        }
        protection.protectOpenToolChain(queryId, ids, refs);
    }

    List<ChatMessage> begin(String system, List<ToolDefinition> tools, QuerySkills skills) throws IOException {
        var client = options.getModelClient();
        int budget = client.inputBudget();
        int modelWindow = client.contextWindowTokens();
        if (environment) {
            var prompt = EnvironmentTriggerProjection.message(options.getEnvironmentTrigger(), options.getSelf());
            if (!skills.empty()) skills.fit(ConversationWindow.measure(List.of(prompt), system, tools), budget);
            ConversationWindow.preflight(prompt, skills.prompt(system), tools, budget, modelWindow);
            work = new ContextWorkDependencies(protection);
            return new ArrayList<>(List.of(prompt));
        }
        var prompt = PublicChatProjection.preview(options.getUserText(), "", options.getSelf());
        if (!skills.empty()) skills.fit(ConversationWindow.measure(List.of(prompt), system, tools), budget);
        var fixed = ConversationWindow.preflight(prompt, skills.prompt(system), tools, budget, modelWindow);
        var cancelled = aborted;
        var request = new PublicChatInput(options.getUserText(), budget - fixed.estimatedCost(),
                ConversationWindow::estimateTokens, input -> summarize(client, input, cancelled), cancelled);
        request.setPlayerUuid(options.getPlayerUuid());
        request.setPrewrittenUser(options.getPrewrittenUser());
        request.setSelf(options.getSelf());
        request.setHistoryChars(QueryLimits.historyChars(modelWindow) - fixed.estimatedChars());
        request.setHistoryEntries(QueryLimits.historyEntries(modelWindow));
        request.setCompactionTokens(modelWindow);
        request.setSummaryInputTokens(budget);
        request.setSummaryPromptTokens(ConversationWindow.estimateTokens(
                MinecraftPrompts.publicSummaryPrompt(options.getChatConfig().value(ChatConfigKeys.MAX_SUMMARY_TOKENS))));
        frame = session.begin(request, options.getChatConfig());
        work = new ContextWorkDependencies(protection);
        var messages = new ArrayList<ChatMessage>();
        for (int i = 0; i < frame.getTurns().size(); i++) {
            messages.addAll(PublicChatProjection.history(frame.getTurns().get(i), i < frame.getCompactedTurns()));
        }
        // Keep the summary in the pinned player envelope, never in a system message.
        var current = PublicChatProjection.current(frame.getCurrent(), frame.getSummary(),
                frame.getRecalledHistory(), options.getSelf());
        if (!frame.getRecalledHistory().isEmpty()) recalledPrompt = current;
        messages.add(current);
        return messages;
    }

    /** A tool batch takes priority over optional evidence, even after provider recalibration. */
    List<ChatMessage> reserveWindow(List<ChatMessage> window) {
        if (recalledPrompt == null) return window;
        var stripped = new ArrayList<>(window);
        stripRecall(stripped);
        return stripped;
    }

    void fitReceipts(
            List<ChatMessage> conversation, String system, List<ToolDefinition> tools,
            int budget) {
        if (recalledPrompt == null) return;
        var total = ConversationWindow.measure(conversation, system, tools);
        if (total.estimatedCost() > budget
                || total.estimatedChars() > QueryLimits.historyChars(options.getModelClient().contextWindowTokens())) {
            stripRecall(conversation);
        }
    }

    private void stripRecall(List<ChatMessage> conversation) {
        int pinned = conversation.indexOf(recalledPrompt);
        if (pinned >= 0) conversation.set(pinned,
                PublicChatProjection.current(frame.getCurrent(), frame.getSummary(), null, options.getSelf()));
    }

    List<PublicActionResult> actions() {
        return activity.snapshot();
    }

    /** Public chat always uses the full {@link ToolCatalog#PUBLIC_CHAT} tool policy. */
    static ToolPolicyParam policy(String message) {
        return ToolCatalog.PUBLIC_CHAT;
    }

    /** Finalize once on the serial query owner, even if the model failed after executing a tool. */
    @Override
    public void close() throws IOException {
        try {
            if (frame == null || aborted.getAsBoolean()) return;
            var outcomes = actions().stream().map(action -> new PublicChatAction(
                    action.getSequence(), action.getTool(), action.getStatus().name(),
                    action.getIssue() == null ? null : action.getIssue().name(), action.getMovement())).toList();
            if (speech != null) session.accept(frame, speech, outcomes);
            else if (!outcomes.isEmpty()) session.acceptActions(frame, outcomes);
        } finally {
            releaseQueryToolLeases();
        }
    }

    void stop(QueryLoopResult result,
            PublicToolIssue issue) {
        result.setPublicActions(actions());
        var failure = activity.issue();
        if (failure != null) issue = failure;
        else if (continuedAt == activity.size()) issue = incomplete();
        else if (issue == PublicToolIssue.INVALID_RECEIPT || issue == PublicToolIssue.NO_ANSWER) {
            result.setWalkRecoveryNotice(activity.recoveredMovement());
        }
        result.setPublicToolIssue(issue);
    }

    private PublicToolIssue incomplete() {
        return activity.size() == 0 ? PublicToolIssue.NOT_EXECUTED : PublicToolIssue.INCOMPLETE;
    }

    /** Null requests exactly one more model turn on the same frame. */
    QueryLoopResult reply(ModelTurn turn,
            List<ChatMessage> window, int modelTurns, boolean answerOnly) {
        PublicToolIssue issue = null;
        boolean calls = hasTools(turn);

        String raw = turn.getText() == null ? "" : turn.getText();
        var sender = frame == null ? null : frame.getCurrent().getSender();
        var parsed = PublicChatReplyParser.parse(raw, sender, activity);
        String stripped = raw.strip();
        var type = parsed.getType();
        boolean continuing = parsed.getControl() == PublicChatControl.CONTINUE;
        if (policy.isObservationOnly() && (calls || type == PublicChatReplyType.SCRIPT)) {
            type = PublicChatReplyType.INVALID;
            issue = PublicToolIssue.NOT_EXECUTED;
        }
        String currentText = frame == null || frame.getCurrent() == null ? "" : frame.getCurrent().getText();
        if (type == PublicChatReplyType.SCRIPT && (answerOnly || options.getLuaDelivery() == null
                || stripped.equals(currentText.strip()))) {
            type = PublicChatReplyType.INVALID;
        }
        if (type == PublicChatReplyType.SILENCE && !continuing && modelTurns > 1) {
            type = PublicChatReplyType.INVALID;
        }
        boolean echo = !environment && (type == PublicChatReplyType.INVALID
                ? repeatsInput(stripped, window) || session.echoesPlayer(stripped) : echoes(parsed, window));
        if (aborted.getAsBoolean()) return QueryLoop.aborted(modelTurns, this, options.getToolExecutor());
        var result = new QueryLoopResult();
        result.setPublicControl(parsed.getControl());
        if (issue == null && parsed.getFormat() == PublicChatReplyFormat.INVALID_RECEIPT) issue = PublicToolIssue.INVALID_RECEIPT;
        if (issue == null && ungroundedClaimBlocks(type, continuing, calls, parsed)) {
            if (ungroundedClaimContinuation) {
                issue = PublicToolIssue.NOT_EXECUTED;
                type = PublicChatReplyType.INVALID;
            } else if (!answerOnly && modelTurns < options.getMaxTurns()) {
                ungroundedClaimContinuation = true;
                continuedAt = activity.size();
                return null;
            } else {
                issue = PublicToolIssue.NOT_EXECUTED;
                type = PublicChatReplyType.INVALID;
            }
        }
        var movement = activity.latestMovement();
        if (calls || (issue != null || echo) && movement != null && movement.getStatus() == PublicActionStatus.SUCCESS) {
            type = PublicChatReplyType.INVALID;
        } else if (continuing && (answerOnly || continuedAt >= 0 || modelTurns >= options.getMaxTurns())) {
            issue = incomplete();
            type = PublicChatReplyType.INVALID;
        } else if (echo) {
            type = PublicChatReplyType.MESSAGE;
            String echoText = "我没听明白，能再说具体一点吗？";
            result.setAssistantText(echoText);
            publishProgressLines(List.of(echoText));
        } else if (type != PublicChatReplyType.INVALID && continuing) {
            continueOnce(parsed);
            return null;
        } else if (rejectFollowUpAfterContinueWithoutTools(parsed, type, continuing, raw)) {
            issue = incomplete();
            type = PublicChatReplyType.INVALID;
        } else if (type == PublicChatReplyType.MESSAGE) {
            ungroundedClaimContinuation = false;
            result.setAssistantText(answer(parsed));
            if (result.getAssistantText() == null) type = PublicChatReplyType.INVALID;
        } else if (type == PublicChatReplyType.SCRIPT) {
            List<String> sent = options.getPublicProgress() == null ? List.of() : progress;
            String eventId = frame == null || frame.getCurrent() == null ? null : frame.getCurrent().getUuid();
            String spoken = options.getLuaDelivery().deliver(parsed, modelTurns > 1, sent, activity,
                    work, eventId);
            if (aborted.getAsBoolean()) return QueryLoop.aborted(modelTurns, this, options.getToolExecutor());
            if (!spoken.isEmpty()) speech = spoken;
            result.setAssistantText(spoken);
        }
        long replay = window.stream().filter(row -> "user".equals(row.getRole())).count() - 1;
        result.setReason(QueryTerminalReason.COMPLETED);
        result.setModelTurns(modelTurns);
        result.setPublicReplyType(type);
        result.setPublicReplyFormat(parsed.getFormat());
        result.setPublicParseIssue(parsed.getParseIssue());
        result.setPublicActions(actions());
        if (needsDraftRewrite(calls, type, issue, parsed, raw, answerOnly, modelTurns)) {
            draftReplyContinuation = true;
            draftRewriteFormat = parsed.getFormat();
            draftRewriteParseIssue = parsed.getParseIssue();
            draftRewriteRawStartsWithLt = stripped.startsWith("<");
            draftRewriteHasInternalOutput = PublicChatReplyParser.hasInternalOutput(raw);
            return null;
        }
        if (type == PublicChatReplyType.INVALID || echo && modelTurns > 1) {
            if (formatNoticeInsteadOfToolIssue(type, issue, parsed)) result.setPublicToolIssue(null);
            else stop(result, issue);
        }
        LOG.info(diagnostic(turn.getRequestId(), replay, result, echo));
        return result;
    }

    /** One rewrite after tools, when the body is not player speech. Receipt mismatches stay put. */
    private boolean needsDraftRewrite(
            boolean calls, PublicChatReplyType type, PublicToolIssue issue, PublicChatReply parsed, String raw,
            boolean answerOnly, int modelTurns) {
        if (calls || draftReplyContinuation || answerOnly || modelTurns >= options.getMaxTurns()) return false;
        if (activity.size() == 0 || type != PublicChatReplyType.INVALID || issue != null) return false;
        if (parsed.getFormat() == PublicChatReplyFormat.INVALID_RECEIPT) return false;
        var format = parsed.getFormat();
        if (format != PublicChatReplyFormat.EMPTY && format != PublicChatReplyFormat.BLOCKED
                && format != PublicChatReplyFormat.MALFORMED) return false;
        if (PublicChatReplyParser.recoverableProtocolOutput(raw)) return false;
        return parsed.getParseIssue() != PublicChatParseIssue.UNKNOWN_TAG;
    }

    /** Walk failure can still use its notice. Other invalid bodies keep the first-turn format notice. */
    private boolean formatNoticeInsteadOfToolIssue(
            PublicChatReplyType type, PublicToolIssue issue, PublicChatReply parsed) {
        if (type != PublicChatReplyType.INVALID || issue != null) return false;
        if (parsed.getFormat() == PublicChatReplyFormat.INVALID_RECEIPT) return false;
        if (activity.issue() == PublicToolIssue.WALK_FAILED) return false;
        var format = parsed.getFormat();
        return format == PublicChatReplyFormat.EMPTY || format == PublicChatReplyFormat.BLOCKED
                || format == PublicChatReplyFormat.MALFORMED;
    }

    boolean mayCorrect(QueryLoopResult result, String raw) {
        return result.getPublicReplyType() == PublicChatReplyType.INVALID
                && PublicChatReplyParser.recoverableProtocolOutput(raw)
                && (continuedAt != activity.size() || progress.isEmpty())
                && (result.getPublicReplyFormat() == PublicChatReplyFormat.BLOCKED
                        || result.getPublicParseIssue() == PublicChatParseIssue.UNKNOWN_TAG);
    }

    private boolean echoes(PublicChatReply parsed,
            List<ChatMessage> window) {
        if (echoes(parsed.getMessages(), window) || parsed.getStampedLines().stream().anyMatch(session::echoesPlayer)) {
            return true;
        }
        for (var script : parsed.getScripts()) {
            for (var branch : script.getMessages().values()) if (echoes(branch, window)) return true;
        }
        return false;
    }

    private boolean roundToolsOffered() {
        if (PublicUngroundedClaimGate.toolsOffered(roundTools)) return true;
        if (options.getModelTools() != null && !options.getModelTools().isEmpty()) {
            return PublicUngroundedClaimGate.toolsOffered(options.getModelTools());
        }
        var snapshot = options.getToolCatalogSnapshot();
        if (snapshot == null || options.getToolExecutor() == null) return false;
        return PublicUngroundedClaimGate.toolsOffered(ToolCatalog.modelTools(snapshot, policy));
    }

    private boolean ungroundedClaimBlocks(
            PublicChatReplyType type, boolean continuing, boolean calls, PublicChatReply parsed) {
        if (activity.size() > 0) return false;
        if (type != PublicChatReplyType.MESSAGE && !(continuing && !parsed.getMessages().isEmpty())) return false;
        return PublicUngroundedClaimGate.blocksZeroToolTurn(calls, roundToolsOffered(), speechPreview(parsed));
    }

    private static String speechPreview(PublicChatReply parsed) {
        var lines = parsed.getMessages().stream().distinct().toList();
        if (lines.isEmpty()) return "";
        return String.join("\n", lines);
    }

    private boolean continuedWithoutTools() {
        return continuedAt >= 0 && continuedAt == activity.size();
    }

    private boolean rejectFollowUpAfterContinueWithoutTools(
            PublicChatReply parsed, PublicChatReplyType type, boolean continuing, String raw) {
        if (!continuedWithoutTools()) return false;
        boolean silent = type == PublicChatReplyType.SILENCE
                || raw != null && raw.strip().equalsIgnoreCase("<silence/>");
        if (continuing || silent) return true;
        if (type != PublicChatReplyType.MESSAGE) return false;
        if (PublicUngroundedClaimGate.isUngroundedActionClaim(speechPreview(parsed))) return true;
        if (progress.isEmpty()) return parsed.getFormat() == PublicChatReplyFormat.PLAIN;
        if (parsed.getFormat() == PublicChatReplyFormat.PLAIN) return true;
        if (parsed.getControl() == PublicChatControl.CONTINUE || parsed.getControl() == PublicChatControl.WAIT) {
            return true;
        }
        return parsed.getControl() == PublicChatControl.FINISH
                && raw != null
                && raw.toLowerCase(Locale.ROOT).contains("<finish");
    }

    private void continueOnce(PublicChatReply parsed) {
        continuedAt = activity.size();
        // Leave room for the final report, with a shared line and code point budget across both turns.
        var lines = parsed.getMessages().stream().distinct().limit(QueryLimits.MAX_PUBLIC_MESSAGES - 1).toList();
        if (lines.isEmpty()) return;
        String text = limit(lines, QueryLimits.MAX_PUBLIC_REPLY_CODE_POINTS / 2);
        publishProgressLines(text.lines().toList());
    }

    private String answer(PublicChatReply parsed) {
        var lines = parsed.getMessages().stream().distinct().filter(line -> !progress.contains(line))
                .limit(QueryLimits.MAX_PUBLIC_MESSAGES - progress.size()).toList();
        if (lines.isEmpty()) {
            if (parsed.getMessages().isEmpty()) return null;
            if (progress.isEmpty()) return null;
            speech = String.join("\n", progress);
            return parsed.getMessages().stream().distinct().reduce((first, last) -> last).orElse(null);
        }
        String prefix = progress.isEmpty() ? "" : String.join("\n", progress) + "\n";
        String answer = limit(lines, QueryLimits.MAX_PUBLIC_REPLY_CODE_POINTS - prefix.codePointCount(0, prefix.length()));
        if (options.getPublicProgress() != null) publishProgressLines(answer.lines().toList());
        else {
            var merged = new ArrayList<>(progress);
            merged.addAll(answer.lines().toList());
            progress = List.copyOf(merged);
        }
        speech = prefix + answer;
        return options.getPublicProgress() == null ? speech : answer;
    }

    static String diagnostic(
            String requestId, long replay,
            QueryLoopResult result, boolean echo) {
        return "public_chat request_id=" + PublicToolTrace.requestId(requestId) + " replay_turns=" + replay
                + " model_turns=" + result.getModelTurns() + " outcome=" + (echo ? "echo" : result.getPublicReplyType())
                + " format=" + result.getPublicReplyFormat()
                + (result.getPublicParseIssue() == null ? "" : " parse_issue=" + result.getPublicParseIssue())
                + (result.getPublicToolIssue() == null ? "" : " reason=" + result.getPublicToolIssue());
    }

    /** Each normalized block occupies one line. Reserve a separator and at least one code point per later block. */
    static String limit(List<String> messages,
            int budget) {
        var text = new StringBuilder();
        int remaining = budget - (messages.size() - 1);
        for (int i = 0; i < messages.size(); i++) {
            String part = messages.get(i);
            int max = remaining - (messages.size() - i - 1);
            int length = part.codePointCount(0, part.length());
            if (i > 0) text.append('\n');
            if (length > max) text.append(part, 0, part.offsetByCodePoints(0, max - 1)).append('…');
            else text.append(part);
            remaining -= Math.min(length, max);
        }
        return text.toString();
    }

    private boolean echoes(List<String> parts,
            List<ChatMessage> window) {
        for (String part : parts) {
            if (repeatsInput(part, window) || session.echoesPlayer(part)
                    || options.getLocalTools() != null && options.getLocalTools().containsPayload(part)) return true;
        }
        return false;
    }

    private static SegmentSummary summarize(QueryModelClient client, PublicChatSummaryInput input, BooleanSupplier aborted)
            throws IOException {
        var messages = List.of(PublicChatProjection.summaryMessage(input.getTurns()));
        String system = MinecraftPrompts.publicSummaryPrompt(input.getMaxTokens());
        int limit = Math.min(ChatLimits.MAX_SUMMARY_INPUT_TOKENS, client.inputBudget());
        if (ConversationWindow.estimateTokens(messages, system, List.of()) > limit || aborted.getAsBoolean()) {
            return null;
        }
        var turn = client.completeSummary(system, messages, input.getMaxTokens());
        String raw = turn.getText();
        if (hasTools(turn) || raw == null || raw.length() > ChatLimits.MAX_SUMMARY_CHARS
                || ConversationWindow.estimateTokens(raw) > input.getMaxTokens()) return null;
        return SegmentSummaries.parse(raw, input.getTurns());
    }

    /** Only a whole copy of an actual user envelope is an echo. Quotation and other JSON are valid. */
    private boolean repeatsInput(String text,
            List<ChatMessage> messages) {
        if (!text.startsWith("{") || !text.endsWith("}")) return false;
        try {
            var response = JsonParser.parseString(text);
            if (recalledPrompt != null && response.equals(JsonParser.parseString(recalledPrompt.getContent()))) return true;
            for (var message : messages) {
                if ("user".equals(message.getRole()) && response.equals(JsonParser.parseString(message.getContent()))) {
                    return true;
                }
            }
        } catch (JsonParseException malformed) {
            return false;
        }
        return false;
    }

    private static boolean hasTools(ModelTurn turn) {
        return turn.getToolCalls() != null && !turn.getToolCalls().isEmpty();
    }
}
