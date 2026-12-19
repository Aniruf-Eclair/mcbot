package mcbot.agent.runtime;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.ConversationWindow;
import mcbot.agent.context.TranscriptHistory;
import mcbot.agent.context.constant.ChatLimits;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.ToolCall;
import mcbot.agent.context.enums.PublicChatBinding;
import mcbot.agent.exception.AgentException;
import mcbot.agent.provider.ModelImages;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.agent.provider.domain.ModelTurn;
import mcbot.agent.runtime.domain.QueryLoopResult;
import mcbot.agent.runtime.domain.ToolImage;
import mcbot.agent.runtime.enums.PublicChatReplyType;
import mcbot.agent.runtime.enums.QueryTerminalReason;
import mcbot.agent.runtime.port.QueryToolExecutor;
import mcbot.agent.tool.ToolCatalog;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.mcp.catalog.domain.ToolCatalogSnapshot;
import mcbot.mcp.catalog.domain.ToolDefinition;
import org.slf4j.LoggerFactory;

/** Synchronous model → tools → results loop until end, abort, or max turns. */
public final class QueryLoop {

    private QueryLoop() {}

    public static QueryLoopResult run(QueryOptions options) throws IOException {
        validate(options);
        BooleanSupplier aborted = () -> Thread.currentThread().isInterrupted()
                || options.getAborted() != null && options.getAborted().getAsBoolean();
        if (aborted.getAsBoolean()) return aborted(0, null, options.getToolExecutor());

        boolean chatMode = options.isPublicChat() || options.getEnvironmentTrigger() != null;
        try (var chat = chatMode ? new PublicChatQuery(options, aborted) : null) {
            return run(options, aborted, chat);
        }
    }

    private static QueryLoopResult run(QueryOptions options, BooleanSupplier aborted, PublicChatQuery chat)
            throws IOException {
        boolean environment = options.getEnvironmentTrigger() != null;
        var authorized = resolveModelTools(options, chat);
        var skills = new QuerySkills(authorized, options);
        var local = chat == null || authorized.isEmpty() ? null : options.getLocalTools();
        var available = local == null ? authorized : Stream.concat(authorized.stream(), local.definitions().stream()).toList();
        var tools = skills.advertise(available);
        var model = options.getModelClient();
        var executor = options.getToolExecutor();
        var sender = chat == null || environment ? null : options.getPlayerUuid();
        if (chat != null && !environment && executor != null) executor = executor.withPublicPlayer(sender);
        boolean images = executor != null && model.supportsImageInput();
        boolean imageChannel = chat != null && !environment && images && executor.offersImageEvidence() && MinecraftPrompts.hasObservation(tools)
                && (options.getSelf() == null || options.getSelf().getStatus() == PublicChatBinding.BOUND);
        int inputBudget = model.inputBudget();
        int modelWindow = model.contextWindowTokens();
        String baseSystem;
        List<ChatMessage> conversation;
        if (chat != null) {
            boolean luaEnabled = !chat.policy.isObservationOnly() && options.getLuaDelivery() != null;
            baseSystem = environment ? MinecraftPrompts.environmentPrompt(tools, luaEnabled, imageChannel)
                    : MinecraftPrompts.publicChatPrompt(tools, luaEnabled, imageChannel);
            conversation = chat.begin(baseSystem, tools, skills);
        } else {
            baseSystem = MinecraftPrompts.minecraftSystemPrompt(options.getCatalog(), options.getRolePromptOverride());
            conversation = new ArrayList<>(TranscriptHistory.loadConversationMessages(options.getTranscript(), inputBudget, modelWindow));
            var player = userMessage(options.getUserText());
            if (!skills.empty()) skills.fit(ConversationWindow.measure(List.of(player), baseSystem, tools), inputBudget);
            conversation.add(player);
        }

        String system = skills.prompt(baseSystem);
        QueryLoopResult result = new QueryLoopResult();
        result.setReason(QueryTerminalReason.MAX_TURNS);
        int modelTurns = 0;
        ToolCallRunner previous = null;
        images = images && (chat == null || imageChannel);
        if (images) executor = executor.withImageInput();
        ChatMessage pending = null;
        boolean answerOnly = false;
        boolean readUsed = false;
        boolean privateTrace = false;
        int programs = 0;

        for (int turn = 0; turn < options.getMaxTurns(); turn++) {
            if (aborted.getAsBoolean()) return aborted(modelTurns, chat, executor);
            if (chat != null) {
                inputBudget = model.inputBudget();
                if (previous != null) {
                    previous.refit(chat.reserveWindow(conversation), system, tools, inputBudget);
                }
            }
            List<ChatMessage> window = chat != null
                    ? chat.queryWindow(conversation, system, tools, inputBudget, modelWindow)
                    : ConversationWindow.forQuery(conversation, system, tools, inputBudget, modelWindow);
            if (chat != null) chat.guardModelRequest(window, conversation, system, tools, inputBudget);
            if (turn == 0 && chat == null) {
                TranscriptHistory.append(options.getTranscript(), conversation.get(conversation.size() - 1));
            }
            if (aborted.getAsBoolean()) return aborted(modelTurns, chat, executor);
            ObservationDeliveryRollback rollback = executor == null
                    ? ObservationDeliveryRollback.NONE : executor.observationDeliveryRollback();
            boolean structuredWire = rollback.structuredWireEnabled();
            boolean attachImages = rollback.observationImagesEnabled();
            if (turn == 0 && structuredWire && executor != null) {
                executor.prepareAuthorizedPassiveObservation(environment ? null
                        : sender == null ? options.getPlayerUuid() : sender);
            }
            if (structuredWire && executor != null) executor.applyLateServerIntentBeforeSend();
            boolean structuredFirst = structuredWire && structuredFirstReady(executor, window);
            if (structuredFirst) StructuredObservationDelivery.requireMustKeepFits(window, system, tools, inputBudget);
            // Windowing may have removed or shortened the paired tool result. A continuation never
            // resends an image from a prior request, even when the visible text is unchanged.
            ToolImage visual = null;
            if (attachImages && pending != null && !window.isEmpty() && window.get(window.size() - 1) == pending
                    && !pending.isToolError() && model.supportsImageInput() && !structuredFirst) {
                visual = executor.takeImage(pending.getContent());
            }
            pending = null;
            if (aborted.getAsBoolean()) return aborted(modelTurns, chat, executor);
            var request = visual == null ? window : presentation(window, visual.getCompactReceipt());
            boolean initialImage = attachImages && turn == 0 && imageChannel && !structuredFirst;
            int budget = visual == null && !initialImage ? 0 : Math.min(inputBudget, model.inputBudget())
                    - ConversationWindow.estimateTokens(request, system, tools);
            ModelImage image = null;
            if (structuredFirst && executor != null) {
                budget = Math.min(inputBudget, model.inputBudget())
                        - ConversationWindow.estimateTokens(request, system, tools);
                image = executor.readyReferenceImage(budget);
            } else if (initialImage && budget >= ModelImages.minimumTokens()) {
                image = executor.initialImage(options.getPlayerUuid());
                if (executor != null && executor.structuredFirstDelivery()) {
                    structuredFirst = true;
                    initialImage = false;
                    image = executor.readyReferenceImage(budget);
                }
            } else if (visual != null) {
                image = visual.getImage();
            }
            boolean sendImage = image != null && ModelImages.estimateTokens(image) <= budget;
            if (aborted.getAsBoolean()) {
                if (initialImage) executor.finishInitialImage(false);
                return aborted(modelTurns, chat, executor);
            }
            if (visual != null) {
                int last = window.size() - 1;
                LoggerFactory.getLogger(QueryLoop.class).info("attention_image send={} receipt_chars={}->{}",
                        sendImage, window.get(last).getContent().length(),
                        (sendImage ? request : window).get(last).getContent().length());
            }
            if (initialImage && image != null)
                LoggerFactory.getLogger(QueryLoop.class).info("attention_image passive_send={}", sendImage);
            ModelTurn modelTurn;
            boolean delivered = false;
            List<ChatMessage> wireMessages = sendImage ? request : window;
            if (turn == 0 && structuredWire && executor != null) {
                var turnZeroPack = executor.structuredObservationPack();
                if (turnZeroPack != null && !turnZeroPack.isEmpty()) {
                    wireMessages = StructuredObservationDelivery.withTurnZeroFacts(wireMessages, turnZeroPack,
                            rollback);
                    if (structuredFirst) {
                        StructuredObservationDelivery.requireMustKeepFits(wireMessages, system, tools, inputBudget);
                    }
                }
            }
            var wire = StructuredObservationDelivery.wireCopy(wireMessages, rollback);
            logObservationDelivery(turn, rollback, structuredFirst, sendImage, wire);
            try {
                modelTurn = sendImage
                        ? model.complete(system, wire, tools, image)
                        : model.complete(imageChannel ? MinecraftPrompts.withoutImage(system) : system, wire, tools);
                delivered = sendImage;
            } finally {
                if (initialImage) executor.finishInitialImage(delivered);
            }
            modelTurns++;
            if (aborted.getAsBoolean()) return aborted(modelTurns, chat, executor);

            // Only primary public completions count, including a turn carrying a vision result.
            if (chat != null && options.getPublicUsage() != null) options.getPublicUsage().accept(modelTurn.getUsage());
            skills.delivered();
            List<ToolCall> toolCalls = modelTurn.getToolCalls() == null ? List.of() : modelTurn.getToolCalls();
            if (local != null && toolCalls.stream().anyMatch(local::handles)) privateTrace = true;
            var trace = chat == null ? null : new PublicToolTrace(modelTurn, modelTurns, tools, privateTrace);
            int reads = (int) toolCalls.stream().filter(QuerySkills::reader).count();
            int actions = toolCalls.size() - reads;
            if (reads > 0 && readUsed && actions == 0) {
                if (trace != null) trace.stop("SKILL_ROUND_LIMIT");
                break;
            }
            if (chat != null) {
                if (answerOnly && !toolCalls.isEmpty()) {
                    trace.stop("ANSWER_ONLY_REJECTED");
                    break;
                }
                chat.bindRoundTools(tools);
                boolean toolStep = !toolCalls.isEmpty() && !tools.isEmpty();
                if (toolStep) {
                    chat.stageStepSpeech(modelTurn);
                } else if (toolCalls.isEmpty() || tools.isEmpty()) {
                    var reply = chat.reply(modelTurn, window, modelTurns, answerOnly);
                    if (reply != null) {
                        return toolCalls.isEmpty() && modelTurns < options.getMaxTurns()
                                && chat.mayCorrect(reply, modelTurn.getText())
                                ? correctPublicReply(options, chat, conversation, window, reply,
                                        modelTurn.getText(), imageChannel, aborted)
                                : reply;
                    }
                    trace.stop("CONTINUE");
                    // No invented player turn. Reuse the exact current envelope, self and bound tools.
                    String continuation = MinecraftPrompts.publicChatContinuation(baseSystem);
                    if (chat.draftReplyContinuationPending()) {
                        continuation = MinecraftPrompts.publicChatDraftReplyContinuation(
                                baseSystem, chat.draftReplyReasonKey());
                    } else if (chat.ungroundedClaimContinuationPending()) {
                        continuation = MinecraftPrompts.publicChatUngroundedClaimContinuation(baseSystem);
                    }
                    inputBudget = options.getModelClient().inputBudget();
                    conversation = new ArrayList<>(window);
                    if (previous != null) {
                        previous.refit(chat.reserveWindow(window), chat.activity.prompt(continuation), tools, inputBudget);
                    } else if (!skills.empty()) {
                        var pinned = chat.reserveWindow(window).get(window.size() - 1);
                        skills.fit(ConversationWindow.measure(List.of(pinned), continuation, tools), inputBudget);
                    }
                    system = chat.activity.prompt(skills.prompt(continuation));
                    chat.fitReceipts(conversation, system, tools, inputBudget);
                    continue;
                }
                if (local != null) {
                    for (var call : toolCalls) {
                        if (!local.handles(call)) continue;
                        int maximum = local.maxActions(call.getName());
                        if (maximum > 0) programs++;
                        actions += maximum - 1;
                    }
                }
                if (modelTurns == options.getMaxTurns() || programs > QueryLimits.MAX_PUBLIC_SCRIPTS
                        || actions > ChatLimits.MAX_ACTIONS - QueryLimits.MAX_PUBLIC_SCRIPTS - chat.activity.size()) {
                    trace.stop("TURN_LIMIT");
                    break;
                }
                // Reserve the next request against the same instructions and tools that will go on the wire.
                if (modelTurns + 1 == options.getMaxTurns()) {
                    trace.stop("LAST_TOOL_BATCH");
                    answerOnly = true;
                    baseSystem = environment ? MinecraftPrompts.environmentAnswerPrompt(imageChannel)
                            : MinecraftPrompts.publicChatAnswerPrompt(imageChannel);
                    tools = List.of();
                }
                inputBudget = options.getModelClient().inputBudget();
            }
            String text = modelTurn.getText() == null ? "" : modelTurn.getText();
            if (toolCalls.isEmpty()) {
                if (!text.isBlank()) TranscriptHistory.append(options.getTranscript(), assistantMessage(text, List.of()));
                result.setReason(QueryTerminalReason.COMPLETED);
                result.setAssistantText(text);
                result.setModelTurns(modelTurns);
                return result;
            }

            conversation = new ArrayList<>(window);
            ChatMessage assistant = assistantMessage(text, toolCalls);
            assistant.setReasoningContent(modelTurn.getReasoningContent());
            conversation.add(assistant);
            if (chat == null) TranscriptHistory.append(options.getTranscript(), assistant);
            if (chat != null) chat.protectToolBatch(toolCalls);

            if (aborted.getAsBoolean()) return aborted(modelTurns, chat, executor);

            // The local reader can consume one round of the existing budget. It is never an MCP action.
            boolean readerAvailable = !readUsed && !skills.empty();
            if (reads > 0) {
                readUsed = true;
                if (!answerOnly) tools = available;
            }
            skills.request(toolCalls, authorized, readerAvailable, local);
            var batch = new ToolCallRunner(assistant, chat == null ? List.of() : authorized, skills, local,
                    options.getUserText());
            if (chat != null) {
                String reserved = chat.activity.reserve(baseSystem, authorized, actions);
                batch.reserve(chat.reserveWindow(window), reserved, tools, inputBudget, rollback);
                previous = batch;
            } else {
                inputBudget = model.inputBudget();
                if (!skills.empty()) batch.reserve(window, baseSystem, tools, inputBudget, rollback);
            }
            var receipts = batch.run(executor, aborted, trace, chat == null ? null : chat.activity);
            if (receipts.isEmpty() || aborted.getAsBoolean()) return aborted(modelTurns, chat, executor);
            if (chat != null) chat.stageObservations(executor);
            var lastReceipt = receipts.get(receipts.size() - 1);
            if (images) pending = lastReceipt;
            for (ChatMessage toolMessage : receipts) {
                conversation.add(toolMessage);
                if (chat == null) TranscriptHistory.append(options.getTranscript(), toolMessage);
            }
            if (chat != null) {
                if (local != null && toolCalls.stream().anyMatch(local::handles) && !skills.empty()) {
                    // Nested calls are known only now. Fit their documents around the real paired replies.
                    var required = new ArrayList<ChatMessage>();
                    required.add(chat.reserveWindow(window).stream().filter(row -> "user".equals(row.getRole()))
                            .reduce((first, last) -> last).orElseThrow());
                    required.add(assistant);
                    required.addAll(receipts);
                    skills.fit(ConversationWindow.measure(required, chat.activity.prompt(baseSystem), tools), inputBudget);
                }
                if (actions > 0 && trace.isAllUnavailable() && !answerOnly) {
                    trace.stop("ALL_UNAVAILABLE");
                    answerOnly = true;
                    baseSystem = environment ? MinecraftPrompts.environmentAnswerPrompt(imageChannel)
                            : MinecraftPrompts.publicChatAnswerPrompt(imageChannel);
                    tools = List.of();
                }
                system = chat.activity.prompt(skills.prompt(baseSystem));
                chat.fitReceipts(conversation, system, tools, inputBudget);
            } else {
                system = skills.prompt(baseSystem);
            }
        }

        if (chat != null) result.setPublicActions(chat.actions());
        if (options.isEmitMaxTurnReply()) {
            if (chat == null) {
                TranscriptHistory.append(options.getTranscript(),
                        assistantMessage(QueryLimits.TOOL_ROUND_LIMIT_REPLY, List.of()));
            } else {
                chat.stop(result, PublicToolIssue.LIMIT);
            }
            result.setAssistantText(QueryLimits.TOOL_ROUND_LIMIT_REPLY);
        }
        result.setModelTurns(modelTurns);
        return result;
    }

    /** A rejected reply gets one answer-only request. The rejected text and reasoning are never supplied. */
    private static QueryLoopResult correctPublicReply(QueryOptions options, PublicChatQuery chat,
            List<ChatMessage> conversation,
            List<ChatMessage> window,
            QueryLoopResult rejected, String rejectedRaw, boolean imageChannel, BooleanSupplier aborted)
            throws IOException {
        var model = options.getModelClient();
        String raw = rejectedRaw == null ? "" : rejectedRaw;
        String reasonKey = MinecraftPrompts.publicChatRejectionReasonKey(rejected.getPublicReplyFormat(),
                rejected.getPublicParseIssue(), raw.strip().startsWith("<"),
                PublicChatReplyParser.hasInternalOutput(raw));
        String correctionPrompt = chat.environment()
                ? MinecraftPrompts.environmentCorrection(imageChannel, reasonKey)
                : MinecraftPrompts.publicChatCorrection(imageChannel, reasonKey);
        String prompt = chat.activity.prompt(correctionPrompt);
        int budget = model.inputBudget();
        List<ChatMessage> correction;
        try {
            // Keep the current player and latest paired receipts. Drop optional recall first.
            correction = chat.queryWindow(chat.reserveWindow(window), prompt, List.of(), budget,
                    model.contextWindowTokens());
        } catch (AgentException noRoom) {
            return rejected;
        }
        int turns = rejected.getModelTurns();
        var executor = options.getToolExecutor();
        if (aborted.getAsBoolean()) return aborted(turns, chat, executor);
        chat.guardModelRequest(correction, conversation, prompt, List.of(), budget);
        if (aborted.getAsBoolean()) return aborted(turns, chat, executor);
        var rollback = options.getToolExecutor() == null ? ObservationDeliveryRollback.NONE
                : options.getToolExecutor().observationDeliveryRollback();
        var retry = model.complete(prompt, StructuredObservationDelivery.wireCopy(correction, rollback), List.of());
        if (aborted.getAsBoolean()) return aborted(turns + 1, chat, executor);
        rejected.setModelTurns(turns + 1);
        if (options.getPublicUsage() != null) options.getPublicUsage().accept(retry.getUsage());
        if (retry.getToolCalls() != null && !retry.getToolCalls().isEmpty()) return rejected;
        var result = chat.reply(retry, correction, turns + 1, true);
        return result.getPublicReplyType() == PublicChatReplyType.MESSAGE ? result : rejected;
    }

    static QueryLoopResult aborted(int modelTurns, PublicChatQuery chat, QueryToolExecutor executor) {
        var result = new QueryLoopResult();
        result.setReason(QueryTerminalReason.ABORTED);
        if (chat != null) {
            result.setPublicActions(chat.actions());
            chat.releaseQueryToolLeases();
        } else if (executor != null) {
            executor.clearObservationAssociation();
        }
        result.setModelTurns(modelTurns);
        return result;
    }

    private static List<ToolDefinition> resolveModelTools(QueryOptions options, PublicChatQuery chat) {
        ToolCatalogSnapshot snapshot = options.getToolCatalogSnapshot();
        if (chat != null) {
            if (options.getToolExecutor() == null) return List.of();
            if (snapshot != null) return ToolCatalog.modelTools(snapshot, chat.policy);
            if (options.getModelTools() == null) return List.of();
            return options.getModelTools().stream()
                    .filter(tool -> ToolCatalog.visible(tool, chat.policy)).toList();
        }
        if (options.getModelTools() != null && !options.getModelTools().isEmpty()) {
            return options.getModelTools();
        }
        if (snapshot == null || snapshot.getTools() == null || snapshot.getTools().isEmpty()) {
            return null;
        }
        return new ArrayList<>(snapshot.getTools().values());
    }

    /** Only the current provider request sees this copy. The original tool batch stays intact for refit and replay. */
    private static List<ChatMessage> presentation(List<ChatMessage> window,
            String text) {
        var source = window.get(window.size() - 1);
        if (text == null || text.isBlank() || text.length() >= source.getContent().length()) return window;
        var replacement = new ChatMessage();
        replacement.setRole(source.getRole());
        replacement.setToolCallId(source.getToolCallId());
        replacement.setName(source.getName());
        replacement.setContent(text);
        replacement.setStructuredObservation(source.getStructuredObservation());
        var copy = new ArrayList<>(window);
        copy.set(copy.size() - 1, replacement);
        return List.copyOf(copy);
    }

    private static void validate(QueryOptions options) {
        if (options == null || options.getCatalog() == null) {
            throw AgentException.invalidArgument("Missing query catalog");
        }
        if (options.getModelClient() == null) {
            throw AgentException.invalidArgument("Missing query model client");
        }
        boolean chatMode = options.isPublicChat() || options.getEnvironmentTrigger() != null;
        if (!chatMode && options.getToolExecutor() == null) {
            throw AgentException.invalidArgument("Missing query tool executor");
        }
        if (options.getTranscript() == null) {
            throw AgentException.invalidArgument("Missing transcript store");
        }
        if ((options.getUserText() == null || options.getUserText().isBlank())
                && options.getEnvironmentTrigger() == null) {
            throw AgentException.invalidArgument("Missing user text");
        }
    }

    private static ChatMessage userMessage(String text) {
        ChatMessage message = new ChatMessage();
        message.setRole("user");
        message.setContent(text);
        return message;
    }

    private static ChatMessage assistantMessage(String text, List<ToolCall> toolCalls) {
        ChatMessage message = new ChatMessage();
        message.setRole("assistant");
        message.setContent(text);
        message.setToolCalls(toolCalls);
        return message;
    }

    /** Structured-first wins for any pack still on the outgoing request, then the current executor flag. */
    private static boolean structuredFirstReady(QueryToolExecutor executor, List<ChatMessage> outgoing) {
        if (outgoing != null) {
            for (var row : outgoing) {
                if (row == null) continue;
                var pack = row.getStructuredObservation();
                if (pack != null && pack.structuredFirst()) return true;
            }
        }
        return executor != null && executor.structuredFirstDelivery();
    }

    private static void logObservationDelivery(int turn, ObservationDeliveryRollback rollback, boolean structuredFirst,
            boolean imageAttached, List<ChatMessage> wire) {
        if (rollback == ObservationDeliveryRollback.NONE && !structuredFirst && !imageAttached) return;
        int factCount = 0;
        for (ChatMessage row : wire) {
            if (row == null) continue;
            var pack = row.getStructuredObservation();
            if (pack == null) pack = StructuredObservationDelivery.parseFromWireContent(row.getContent());
            if (pack != null && pack.getThreats() != null) factCount += pack.getThreats().size();
        }
        LoggerFactory.getLogger(QueryLoop.class).info(
                "observation_delivery turn={} rollback={} structured_first={} image_attached={} structured_fact_rows={}",
                turn, rollback, structuredFirst, imageAttached, factCount);
    }
}
