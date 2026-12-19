package mcbot.agent.integration.mcp;

import java.util.Map;
import java.util.UUID;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import mcbot.agent.integration.mcp.domain.PassiveImage;
import mcbot.agent.integration.memory.ObservationCues;
import mcbot.agent.memory.constant.ImpressionLimits;
import mcbot.agent.memory.domain.ObservationSource;
import mcbot.agent.memory.domain.ObservationSourceKeys;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.agent.runtime.PublicToolReceipts;
import mcbot.agent.runtime.domain.QueryTools;
import mcbot.agent.context.domain.StructuredObservationPack;
import mcbot.agent.runtime.domain.ToolExecutionResult;
import mcbot.agent.runtime.domain.ToolImage;
import mcbot.agent.runtime.ObservationDeliveryRollback;
import mcbot.agent.runtime.port.QueryToolExecutor;
import mcbot.agent.tool.ToolCatalog;
import mcbot.agent.tool.domain.ToolPolicyParam;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.attention.append.domain.AttentionResult;
import mcbot.attention.focus.AttentionFocus;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.attention.information.domain.VisualSample;
import mcbot.attention.visual.VisualCoverage;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.result.append.domain.ResultAppend;
import mcbot.mcp.catalog.ToolSelection;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.mcp.dispatch.McpToolDispatcher;
import mcbot.mcp.dispatch.port.ModelResultView;
import mcbot.mcp.exception.McpException;
import mcbot.mcp.rpc.McpRpcHandler.ToolReply;
import mcbot.mcp.wire.ModJson;

/** Binds discovery and execution to the same world revision for one player question. */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class AgentToolExecutor implements QueryToolExecutor {
    private final McpToolDispatcher dispatcher;
    private final ToolSelection selection;
    private final AttentionFocus focus = new AttentionFocus();
    private final AgentVision vision;
    private final VisualCoverage coverage;
    private final ObservationCues observations;
    private final Map<String, ObservationSource> cues = new LinkedHashMap<>();
    @InfoParam({ParamTag.SOURCE, ParamTag.IDENTITY})
    private final transient UUID player;
    @InfoParam(ParamTag.EVIDENCE)
    private VisualSample sample;
    @InfoParam(ParamTag.RESULT)
    private String pairedText;
    @InfoParam(ParamTag.EVIDENCE)
    private PassiveImage initial;
    @InfoParam(ParamTag.EVIDENCE)
    private ObservationFactProjection.Snapshot structuredFacts;
    private PerceptionResult lastPerception;
    private ObservationLoadoutProjection.Snapshot authorizedLoadout;
    private StructuredObservationPack observationPack;
    private boolean structuredFirstDelivery;
    private final ObservationDeliveryRollback deliveryRollback;
    private final ObservationRequestVision requestVision = new ObservationRequestVision();
    private final IdleVision passiveSight;
    /** World tick this request is judged against. Never the timestamp of the last stored frame. */
    private Long requestWorldTick;

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    @Override public void prepareAuthorizedPassiveObservation(
            @InfoParam({ParamTag.PARTICIPANT, ParamTag.IDENTITY}) UUID speaker) {
        if (!deliveryRollback.structuredWireEnabled()) return;
        var idle = resolveIdle();
        structuredFacts = ObservationFactProjection.fromPassive(idle, currentBinding(idle), requestClock(idle));
        refreshStructuredPack();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    @Override public void applyLateServerIntentBeforeSend() {
        if (!deliveryRollback.structuredWireEnabled()) return;
        var late = requestVision.consumeLateServerIntentRows();
        if (late.isEmpty()) return;
        if (structuredFacts == null || structuredFacts.isEmpty()) {
            structuredFacts = ObservationFactProjection.withLateRows(
                    new ObservationFactProjection.Snapshot(null, List.of()), late);
        } else {
            structuredFacts = ObservationFactProjection.withLateRows(structuredFacts, late);
        }
        refreshStructuredPack();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    @Override public ModelImage initialImage(@InfoParam({ParamTag.PARTICIPANT, ParamTag.IDENTITY}) UUID speaker) {
        if (structuredFacts == null && deliveryRollback.structuredWireEnabled()) {
            prepareAuthorizedPassiveObservation(speaker);
        }
        if (structuredFirstDelivery) return null;
        if (!deliveryRollback.observationImagesEnabled() || vision == null) return null;
        initial = coverage == null ? null : vision.passiveImage(speaker, requestVision);
        return initial == null ? null : initial.getImage();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    @Override public void finishInitialImage(@InfoParam(ParamTag.STATUS) boolean sent) {
        if (sent && initial != null) vision.presented(initial.getFocuses());
        initial = null;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    @Override public boolean offersImageEvidence() { return vision != null; }

    @Override public QueryToolExecutor withImageInput() {
        return vision == null ? this
                : new AgentToolExecutor(dispatcher, selection, vision, new VisualCoverage(), observations, player,
                        deliveryRollback, passiveSight);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.PLAYER})
    @Override public QueryToolExecutor withPublicPlayer(@InfoParam({ParamTag.SOURCE, ParamTag.IDENTITY}) UUID player) {
        return new AgentToolExecutor(dispatcher, selection, vision, coverage, observations, player, deliveryRollback,
                passiveSight);
    }

    @Override public ObservationDeliveryRollback observationDeliveryRollback() { return deliveryRollback; }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public ObservationFactProjection.Snapshot structuredFacts() { return structuredFacts; }

    @Override public StructuredObservationPack structuredObservationPack() { return observationPack; }

    @Override public boolean structuredFirstDelivery() { return structuredFirstDelivery; }

    @Override public ModelImage readyReferenceImage(int remainingTokenBudget) {
        if (!deliveryRollback.observationImagesEnabled() || structuredFacts == null) return null;
        var image = requestVision.pollReference(structuredFacts.getObservationTick(), remainingTokenBudget);
        if (image != null) {
            observationPack = StructuredObservationPackBridge.fromSnapshot(structuredFacts, sample,
                    structuredFirstDelivery, StructuredObservationPackBridge.attachedReference(requestVision.observationKey()),
                    currentLoadout(), currentPrediction());
        }
        return image;
    }

    @Override public void clearObservationAssociation() {
        requestVision.clear();
        observationPack = null;
        structuredFirstDelivery = false;
        structuredFacts = null;
        lastPerception = null;
        authorizedLoadout = null;
        sample = null;
        pairedText = null;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    @Override public ToolImage takeImage(@InfoParam(ParamTag.RESULT) String receipt) {
        refreshStructuredPack();
        if (!deliveryRollback.observationImagesEnabled()) {
            if (structuredFirstDelivery) requestVision.onStructuredFirstUpgrade();
            sample = null;
            pairedText = null;
            return null;
        }
        if (structuredFirstDelivery) {
            requestVision.onStructuredFirstUpgrade();
            sample = null;
            pairedText = null;
            return null;
        }
        var current = sample;
        sample = null;
        // Identity is intentional. Equal strings from a preview, Lua, replay or another call cannot claim the image.
        if (current == null || pairedText != receipt) return null;
        pairedText = null;
        if (vision == null) return null;
        return vision.render(current, receipt, coverage, requestVision, structuredFirstDelivery, structuredFacts,
                currentLoadout());
    }

    ObservationRequestVision requestVision() { return requestVision; }

    /** Structured observation tests without MCP or a renderer. */
    public static AgentToolExecutor withoutVision() {
        return forVisionTests(null, ObservationDeliveryRollback.NONE, new IdleVision());
    }

    public static AgentToolExecutor withoutVision(IdleVision passiveSight) {
        return forVisionTests(null, ObservationDeliveryRollback.NONE, passiveSight);
    }

    public void applyStructuredObservation(ObservationFactProjection.Snapshot snapshot) {
        upgradeStructuredFacts(snapshot);
    }

    /** Test seam: vision and rollback without MCP wiring. */
    static AgentToolExecutor forVisionTests(AgentVision vision, ObservationDeliveryRollback deliveryRollback) {
        return forVisionTests(vision, deliveryRollback, new IdleVision());
    }

    static AgentToolExecutor forVisionTests(AgentVision vision, ObservationDeliveryRollback deliveryRollback,
            IdleVision passiveSight) {
        var rollback = deliveryRollback == null ? ObservationDeliveryRollback.NONE : deliveryRollback;
        return new AgentToolExecutor(null, null, vision, null, new ObservationCues(), null, rollback, passiveSight);
    }

    public static QueryTools bind(McpToolDispatcher dispatcher, ToolPolicyParam policy) {
        return bind(dispatcher, policy, null);
    }

    public static QueryTools bind(McpToolDispatcher dispatcher, ToolPolicyParam policy, AgentVision vision) {
        return bind(dispatcher, policy, vision, new ObservationCues());
    }

    public static QueryTools bind(McpToolDispatcher dispatcher, ToolPolicyParam policy, AgentVision vision,
                                  ObservationCues observations) {
        return bind(dispatcher, policy, vision, observations, new IdleVision());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public static QueryTools bind(McpToolDispatcher dispatcher, ToolPolicyParam policy, AgentVision vision,
                                  ObservationCues observations, @InfoParam(ParamTag.EVIDENCE) IdleVision passiveSight) {
        if (dispatcher == null) return new QueryTools(null, null);
        var selection = ToolCatalog.select(dispatcher.snapshot(), policy);
        var rollback = policy == null || policy.getObservationDeliveryRollback() == null
                ? ObservationDeliveryRollback.NONE : policy.getObservationDeliveryRollback();
        return new QueryTools(selection,
                new AgentToolExecutor(dispatcher, selection, vision, null, observations, null, rollback, passiveSight));
    }

    @InfoMethod({MethodTag.CAPABILITY, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public String execute(@InfoParam(ParamTag.NAME) String name,
            @InfoParam(ParamTag.GOAL) Map<String, Object> arguments) {
        sample = null;
        structuredFacts = null;
        lastPerception = null;
        authorizedLoadout = null;
        observationPack = null;
        structuredFirstDelivery = false;
        var receipt = text(dispatcher.callTrustedModelView(selection, name, arguments, ignored -> {}, publicView(null)));
        if (sample != null) pairedText = receipt;
        return receipt;
    }

    @InfoMethod({MethodTag.CAPABILITY, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public ToolExecutionResult executePublic(@InfoParam(ParamTag.NAME) String name,
            @InfoParam(ParamTag.GOAL) Map<String, Object> arguments) {
        return PublicToolReceipts.checked(executePublic(name, arguments, ignored -> true), capabilities());
    }

    @InfoMethod({MethodTag.CAPABILITY, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public ToolExecutionResult executePublic(
            @InfoParam(ParamTag.NAME) String name,
            @InfoParam(ParamTag.GOAL) Map<String, Object> arguments, Predicate<String> admit) {
        return dispatch(name, arguments, admit, true);
    }

    @InfoMethod({MethodTag.CAPABILITY, MethodTag.INTENTION, MethodTag.OUTCOME})
    @Override
    public ToolExecutionResult executeNested(
            @InfoParam(ParamTag.NAME) String name,
            @InfoParam(ParamTag.GOAL) Map<String, Object> arguments, Predicate<String> admit) {
        // A script may rely on row indices. Its internal calls also carry no model selection signal.
        return dispatch(name, arguments, admit, false);
    }

    @InfoMethod({MethodTag.CAPABILITY, MethodTag.INTENTION, MethodTag.OUTCOME})
    private ToolExecutionResult dispatch(@InfoParam(ParamTag.NAME) String name,
            @InfoParam(ParamTag.GOAL) Map<String, Object> arguments, Predicate<String> admit, boolean modelView) {
        if (modelView) {
            sample = null;
            structuredFacts = null;
            lastPerception = null;
            authorizedLoadout = null;
            observationPack = null;
            structuredFirstDelivery = false;
        }
        var result = new ToolExecutionResult();
        try {
            Consumer<String> resolvedName = resolved -> {
                result.setResolvedName(resolved);
                if (!admit.test(resolved)) throw McpException.toolUnavailable();
            };
            var reply = modelView
                    ? dispatcher.callTrustedModelView(selection, name, arguments, resolvedName, publicView(result), player)
                    : dispatcher.callModel(selection, name, arguments, resolvedName);
            result.setText(text(reply));
            if (modelView && sample != null) {
                if (player != null && result.getIssue() == null && cues.size() < ImpressionLimits.MAX_SOURCES) {
                    for (var source : observations.from(sample)) {
                        if (cues.size() >= ImpressionLimits.MAX_SOURCES) break;
                        String scope = ObservationSourceKeys.canonicalScope(source);
                        if (scope != null) cues.putIfAbsent(scope, source);
                    }
                }
                if (coverage != null) pairedText = result.getText();
                else sample = null;
            }
            if (result.getModelAppend() != null && !rendered(result.getText(), result.getModelAppend()))
                result.setModelAppend(null);
        } catch (McpException failure) {
            result.setModelAppend(null);
            PublicToolIssue issue = classify(failure);
            result.setIssue(issue);
            result.setMcpArgumentRejected(modelView && McpException.INVALID_ARGUMENT.equals(failure.getCode()));
            result.setText(issue.getNotice());
        }
        return result;
    }

    @InfoMethod(MethodTag.MEMORY)
    @Override public List<ObservationSource> observationCues() { return List.copyOf(cues.values()); }

    /** Keep the host's own historical note for receipts rebuilt after public validation. */
    @InfoMethod(MethodTag.ASSESSMENT)
    private ModelResultView publicView(@InfoParam(ParamTag.RESULT) ToolExecutionResult result) {
        return (method, explicit, value, append) -> {
            if (value instanceof PerceptionResult perception) {
                lastPerception = perception;
                structuredFacts = ObservationFactProjection.fromActive(perception);
                authorizedLoadout = null;
                refreshStructuredPack();
            }
            return focus.project(method, explicit, value, relation -> {
                append.accept(relation);
                if (result != null && relation.getResult() instanceof AttentionResult note
                        && note.getPreviousObservation() != null) {
                    result.setModelAppend(relation);
                }
            }, coverage == null && (result == null || player == null) ? null : evidence -> {
                sample = evidence;
                if (coverage != null) coverage.observed(evidence);
            });
        };
    }

    /** The dispatcher can fall back to the business receipt. Its JSON can veto a note, never supply one. */
    @InfoMethod(MethodTag.ASSESSMENT)
    private static boolean rendered(@InfoParam(ParamTag.DETAIL) String text, @InfoParam(ParamTag.SUMMARY) ResultAppend note) {
        try {
            var expected = ModJson.attachmentTree(note.getResult());
            return ModJson.parseObject(text).entrySet().stream().anyMatch(entry -> expected.equals(entry.getValue())
                    && (entry.getKey().equals("append") || entry.getKey().matches("append_[0-9]+")));
        } catch (RuntimeException invalidView) {
            return false;
        }
    }

    private Map<String, ToolCapability> capabilities() {
        return ToolCatalog.capabilityIndex(selection.getSnapshot().getTools().values());
    }

    @InfoMethod({MethodTag.CAPABILITY, MethodTag.OUTCOME})
    private static PublicToolIssue classify(@InfoParam(ParamTag.FAILURE) McpException failure) {
        return switch (failure.getCode()) {
            case McpException.TOOL_UNAVAILABLE -> PublicToolIssue.UNAVAILABLE;
            case McpException.INVALID_ARGUMENT, "aniruf.invalid_argument" -> PublicToolIssue.INVALID_ARGUMENTS;
            case "mcp.server_tick_timeout", "mcp.capture_timeout" -> PublicToolIssue.TIMEOUT;
            case "mcp.interrupted" -> PublicToolIssue.INTERRUPTED;
            case "aniruf.invalid_state" -> switch (failure.getMessage()) {
                case "No bound companion" -> PublicToolIssue.UNBOUND;
                case "Stale companion query" -> PublicToolIssue.BINDING_CHANGED;
                default -> PublicToolIssue.FAILED;
            };
            case McpException.INVALID_STATE -> switch (failure.getMessage()) {
                case "Stale tool catalog", "Tool catalog unavailable" -> PublicToolIssue.CATALOG_CHANGED;
                default -> PublicToolIssue.FAILED;
            };
            default -> PublicToolIssue.FAILED;
        };
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    void refreshStructuredPack() {
        if (!deliveryRollback.structuredWireEnabled()) {
            observationPack = null;
            structuredFirstDelivery = false;
            return;
        }
        boolean next = ObservationDeliveryDecisions.structuredFirst(structuredFacts);
        if (next && !structuredFirstDelivery) requestVision.onStructuredFirstUpgrade();
        structuredFirstDelivery = next;
        var image = StructuredObservationPackBridge.notAttached(requestVision.observationKey());
        observationPack = StructuredObservationPackBridge.fromSnapshot(structuredFacts, sample, structuredFirstDelivery,
                image, currentLoadout(), currentPrediction());
    }

    /** Tests and session code pass the world tick the request is judged against. */
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    void judgeAt(@InfoParam(ParamTag.SAMPLE_TICK) long worldTick) {
        requestWorldTick = worldTick;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.PREDICTION})
    private ObservationPredictionProjection.Snapshot currentPrediction() {
        var idle = resolveIdle();
        return ObservationPredictionProjection.fromSightHistory(idle, currentBinding(idle), requestClock(idle),
                structuredFacts);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private Object currentBinding(IdleVision idle) {
        if (vision != null && vision.sessionPresent()) return vision.sightBinding();
        if (idle == null) return null;
        var frames = idle.history.snapshot();
        return frames.isEmpty() ? null : frames.get(frames.size() - 1).getBinding();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private Long requestClock(IdleVision idle) {
        if (requestWorldTick != null) return requestWorldTick;
        return vision == null ? null : vision.requestWorldTick(idle);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private IdleVision resolveIdle() {
        return vision == null ? passiveSight : vision.idleVision();
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.OBSERVATION})
    private ObservationLoadoutProjection.Snapshot currentLoadout() {
        if (lastPerception == null) {
            return authorizedLoadout == null ? ObservationLoadoutProjection.Snapshot.gap("not_sampled", null)
                    : authorizedLoadout;
        }
        Long tick = structuredFacts == null ? null : structuredFacts.getObservationTick();
        authorizedLoadout = ObservationLoadoutProjection.fromPerception(lastPerception, tick);
        return authorizedLoadout;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    void bindReferenceImage(@InfoParam(ParamTag.EVIDENCE) VisualSample sampleRef,
            @InfoParam(ParamTag.RESULT) ModelImage image) {
        requestVision.bindReference(sampleRef, image);
        refreshStructuredPack();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    void upgradeStructuredFacts(@InfoParam(ParamTag.EVIDENCE) ObservationFactProjection.Snapshot upgraded) {
        structuredFacts = upgraded;
        refreshStructuredPack();
    }

    private static String text(@InfoParam(ParamTag.RESULT) ToolReply reply) {
        var result = reply.result();
        var item = result.getAsJsonArray("content").get(0).getAsJsonObject();
        if (!item.has("text")) throw McpException.invalidState("This model tool requires a text result");
        var text = item.get("text").getAsString();
        if (result.has("isError") && result.get("isError").getAsBoolean()) {
            var fault = result.getAsJsonObject("_meta").getAsJsonObject("mcbot/error");
            throw McpException.toolError(fault.get("code").getAsString(), text);
        }
        return text;
    }
}
