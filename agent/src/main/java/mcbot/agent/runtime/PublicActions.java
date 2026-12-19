package mcbot.agent.runtime;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import mcbot.agent.runtime.domain.PublicActionResult;
import mcbot.agent.runtime.domain.QueryLoopResult;
import mcbot.agent.runtime.domain.ToolExecutionResult;
import mcbot.agent.runtime.enums.PublicActionStatus;
import mcbot.agent.tool.ToolCatalog;
import mcbot.agent.tool.domain.MovementFacts;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.common.compat.DefaultJsonNameMatcher;
import mcbot.common.compat.NameMatchKind;
import mcbot.common.compat.ToolArgumentCorrection;
import mcbot.agent.tool.port.GameplayCapabilityPorts;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.mcp.wire.ModJson;

/** One public query. Only the detached outcome list may outlive it. */
@RequiredArgsConstructor
final class PublicActions {
    private static final String HEADER = "\naction_results";
    private static final List<String> MOVEMENT_ARGUMENTS =
            List.of("x", "y", "z", "explore", "direction", "radius", "reference_id", "angle", "distance");
    private final boolean observationOnly;
    private final String prefix = UUID.randomUUID().toString().substring(0, 8) + "-";
    private final List<PublicActionResult> results = new ArrayList<>();
    private final BitSet singleCalls = new BitSet();
    private final BitSet correctedObservations = new BitSet();
    private JsonObject rejectedObservation;
    private Set<String> advertised = Set.of();
    private Map<String, ToolCapability> capabilities = Map.of();
    private int batchStart;
    private final Map<Double, Double> walkRemainderByAngle = new HashMap<>();
    private final Map<String, Double> moveToRemainderByDirection = new HashMap<>();

    List<PublicActionResult> snapshot() {
        return List.copyOf(results);
    }

    int size() {
        return results.size();
    }

    boolean admit(String requested, String resolved) {
        return resolved != null && matchesMovementName(requested, resolved)
                && (!observationOnly || advertised.contains(resolved));
    }

    boolean matchesMovementName(String requested, String resolved) {
        String movement = ToolCatalog.movementSpelling(requested, capabilities);
        if (ToolCatalog.isLegacyMovement(movement) || ToolCatalog.isLegacyMovement(resolved)) return false;
        var requestedCapability = ToolCatalog.capability(movement, capabilities);
        var resolvedCapability = toolCapability(resolved);
        if (!ToolCatalog.isMovement(requestedCapability) && !ToolCatalog.isMovement(resolvedCapability)) return true;
        if (!ToolCatalog.isMovement(resolvedCapability) || !advertised.contains(resolved)) return false;
        String matched = DefaultJsonNameMatcher.INSTANCE.match(requested, advertised,
                Function.identity(), NameMatchKind.TOOL).unique();
        return resolved.equals(matched);
    }

    /** Cap walk distance so retries cannot restart from scratch after confirmed progress. */
    Map<String, Object> normalizeMovementArgs(String requested,
            Map<String, Object> arguments) {
        String resolved = ToolCatalog.movementSpelling(requested, capabilities);
        var target = movementTarget(arguments);
        var resolvedCapability = toolCapability(resolved);
        if (ToolCatalog.isMoveTo(resolvedCapability) && isDirectedMove(target)) {
            Object direction = target.get("direction");
            Object distance = target.get("distance");
            if (!(direction instanceof String directionKey) || !(distance instanceof Double distanceValue)) return arguments;
            Double remainder = moveToRemainderByDirection.get(directionKey);
            if (remainder == null || distanceValue <= remainder + 1e-9) return arguments;
            return replaceDistance(arguments, remainder);
        }
        if (!ToolCatalog.isWalk(resolvedCapability)) return arguments;
        Object angle = target.get("angle");
        Object distance = target.get("distance");
        if (!(angle instanceof Double angleValue) || !(distance instanceof Double distanceValue)) return arguments;
        Double remainder = walkRemainderByAngle.get(angleValue);
        if (remainder == null || distanceValue <= remainder + 1e-9) return arguments;
        return replaceDistance(arguments, remainder);
    }

    private static Map<String, Object> replaceDistance(
            Map<String, Object> arguments, double remainder) {
        if (arguments.size() == 1 && arguments.get("param") instanceof Map<?, ?> wrapped) {
            @SuppressWarnings("unchecked")
            var fields = new HashMap<>((Map<String, Object>) wrapped);
            fields.put("distance", remainder);
            return Map.of("param", fields);
        }
        var normalized = new HashMap<>(arguments);
        normalized.put("distance", remainder);
        return normalized;
    }

    private static boolean isDirectedMove(Map<String, ?> target) {
        return target.get("direction") != null && target.get("distance") != null
                && !"true".equals(String.valueOf(target.get("explore"))) && target.get("reference_id") == null
                && !target.containsKey("x");
    }

    // The MCP binder accepts numeric strings and case variants. Keep only a query-local comparison key.
    private static Map<String, ?> movementTarget(Map<String, Object> arguments) {
        var target = new HashMap<String, Object>();
        for (var field : arguments.entrySet()) {
            Object value = field.getValue();
            String name = field.getKey();
            if (arguments.size() == 1 && "param".equalsIgnoreCase(name) && value instanceof Map<?, ?> wrapped) {
                @SuppressWarnings("unchecked")
                var fields = (Map<String, Object>) wrapped;
                return movementTarget(fields);
            }
            String key = DefaultJsonNameMatcher.INSTANCE.match(name, MOVEMENT_ARGUMENTS,
                    Function.identity(), NameMatchKind.FIELD).unique();
            if (key == null || target.containsKey(key)) return arguments;
            if ("reference_id".equals(key)) {
                target.put(key, value);
                continue;
            }
            if ("direction".equals(key) || "explore".equals(key)) {
                target.put(key, value == null ? null : value.toString().strip().toLowerCase(Locale.ROOT));
                continue;
            }
            if (!(value instanceof Number || value instanceof String)) return arguments;
            try {
                double coordinate = Double.parseDouble(value.toString());
                if ("angle".equals(key)) coordinate = Math.IEEEremainder(coordinate, 360);
                if ("angle".equals(key) && coordinate == -180) coordinate = 180;
                target.put(key, coordinate == 0 ? 0d : coordinate);
            } catch (NumberFormatException invalid) {
                return arguments;
            }
        }
        return target;
    }

    private void trackWalkRemainder(Map<String, ?> target,
            MovementFacts movement) {
        Object angle = target.get("angle");
        if (!(angle instanceof Double angleValue)) return;
        Double requested = target.get("distance") instanceof Double distanceValue ? distanceValue
                : movement.getRequestedDistance();
        Double remaining = GameplayCapabilityPorts.moveRetryCap().walkRemainder(requested, movement.getForwardProgress(),
                movement.getActualDisplacement());
        if (remaining == null) return;
        walkRemainderByAngle.put(angleValue, remaining);
    }

    private void trackDirectedRemainder(Map<String, ?> target,
            MovementFacts movement) {
        Object direction = target.get("direction");
        if (!(direction instanceof String directionKey)) return;
        Double requested = target.get("distance") instanceof Double distanceValue ? distanceValue
                : movement.getRequestedDistance();
        Double remaining = GameplayCapabilityPorts.moveRetryCap().directedRemainder(requested,
                movement.getRemainingDistance(), movement.getForwardProgress(), movement.getActualDisplacement());
        if (remaining == null) return;
        moveToRemainderByDirection.put(directionKey, remaining);
    }

    void record(String resolved, PublicToolIssue issue) {
        record(new ToolExecutionResult(resolved, null, issue), Map.of());
    }

    void record(ToolExecutionResult result,
            Map<String, Object> arguments) {
        record(result, arguments, null);
    }

    void record(ToolExecutionResult result,
            Map<String, Object> arguments, ToolDefinition directTool) {
        String resolved = result.getResolvedName();
        var issue = result.getIssue();
        var movement = result.getMovement() == null ? null : result.getMovement().getFacts();
        var resolvedCapability = toolCapability(resolved);
        if (movement != null && ToolCatalog.isMovement(resolvedCapability)) {
            var target = movementTarget(arguments);
            boolean direct = ToolCatalog.isWalk(resolvedCapability);
            if ("PARTIAL".equals(movement.getOutcome())) {
                if (direct) trackWalkRemainder(target, movement);
                else if (isDirectedMove(target)) trackDirectedRemainder(target, movement);
            } else if (issue == null) {
                if (direct && target.get("angle") instanceof Double angle) walkRemainderByAngle.remove(angle);
                else if (isDirectedMove(target) && target.get("direction") instanceof String direction) {
                    moveToRemainderByDirection.remove(direction);
                }
            }
        }
        String safe = resolved != null && (advertised.contains(resolved) || "lua".equals(resolved))
                ? PublicToolTrace.name(resolved) : "unknown";
        var status = issue == null ? PublicActionStatus.SUCCESS : switch (issue) {
            case TIMEOUT -> PublicActionStatus.TIMEOUT;
            case INTERRUPTED -> PublicActionStatus.INTERRUPTED;
            case UNKNOWN -> PublicActionStatus.UNKNOWN;
            default -> PublicActionStatus.FAILED;
        };
        if (safe.equals("-") || safe.equals("redacted")) safe = "unknown";
        trackCorrection(directTool, safe, result, arguments);
        results.add(new PublicActionResult(results.size() + 1, safe, status, issue, movement));
    }

    /** Only a direct, checked observation in the next single-call batch can settle one rejection. */
    private void trackCorrection(ToolDefinition direct, String safe, ToolExecutionResult result,
            Map<String, Object> arguments) {
        var previous = rejectedObservation;
        rejectedObservation = null;
        if (!singleCalls.get(results.size() + 1) || !ToolCatalog.isReadOnlyObservation(direct, arguments.keySet())
                || !safe.equals(direct.getName()) || "unknown".equals(safe)) return;
        if (result.getIssue() == PublicToolIssue.INVALID_ARGUMENTS && result.isMcpArgumentRejected()) {
            rejectedObservation = ModJson.toTree(arguments).getAsJsonObject();
        } else if (previous != null && result.getIssue() == null && safe.equals(results.get(results.size() - 1).getTool())
                && corrected(direct, previous, ModJson.toTree(arguments).getAsJsonObject())) {
            correctedObservations.set(results.size());
        }
    }

    /** Keep a concrete required selector. Only one other field may change from invalid to valid. */
    private static boolean corrected(ToolDefinition tool, JsonObject previous,
            JsonObject current) {
        if (tool.getInputSchema() == null || !current.keySet().containsAll(previous.keySet())) return false;
        var schema = ModJson.toTree(tool.getInputSchema()).getAsJsonObject();
        if (!schema.has("required") || !schema.get("required").isJsonArray()
                || !ToolArgumentCorrection.accepts(schema, current) || ToolArgumentCorrection.accepts(schema, previous))
            return false;
        boolean anchored = false;
        for (var key : schema.getAsJsonArray("required")) {
            var selector = current.get(key.getAsString());
            if (!selector.isJsonArray()) continue;
            if (!selector.equals(previous.get(key.getAsString()))) return false;
            anchored |= !selector.getAsJsonArray().isEmpty();
        }
        return anchored && current.entrySet().stream()
                .filter(field -> !field.getValue().equals(previous.get(field.getKey()))).count() == 1;
    }

    /** A recovered action must use the same tool in a separate turn. */
    boolean recoveredMovement() {
        PublicActionResult last = null;
        String missed = null;
        for (var action : results) {
            if (!ToolCatalog.isMovement(toolCapability(action.getTool()))) continue;
            last = action;
            if (action.getIssue() == PublicToolIssue.WALK_FAILED) {
                if (!singleCalls.get(action.getSequence()) || missed != null && !missed.equals(action.getTool())) return false;
                missed = action.getTool();
            }
        }
        return last != null && last.getTool().equals(missed) && last.getStatus() == PublicActionStatus.SUCCESS
                && singleCalls.get(last.getSequence());
    }

    PublicActionResult latestMovement() {
        for (int i = results.size() - 1; i >= 0; i--) {
            var action = results.get(i);
            if (ToolCatalog.isMovement(toolCapability(action.getTool()))) return action;
        }
        return null;
    }

    PublicToolIssue issue() {
        boolean failedWalk = false;
        PublicToolIssue first = null;
        for (var action : results) {
            if (action.getIssue() == null || correctedObservations.get(action.getSequence())) continue;
            if (ToolCatalog.isCommand(toolCapability(action.getTool()))) return action.getIssue();
            if (ToolCatalog.isMovement(toolCapability(action.getTool())) && action.getIssue() == PublicToolIssue.WALK_FAILED) {
                failedWalk = true;
            } else if (first == null || first == PublicToolIssue.UNAVAILABLE) {
                first = action.getIssue();
            }
        }
        if (first == null && failedWalk && !recoveredMovement()) return PublicToolIssue.WALK_FAILED;
        return first;
    }

    /** Unresolved tool outcomes need a verified receipt block before role speech may publish. */
    boolean speechRequiresToolReceipt() {
        return issue() != null;
    }

    static String notice(QueryLoopResult result) {
        var actions = result.getPublicActions();
        var movements = actions.stream().filter(action -> action.getMovement() != null).toList();
        if (!movements.isEmpty()) {
            var details = movements.stream().filter(action -> action.getIssue() != null)
                    .map(PublicActions::movementNotice).distinct().limit(2).collect(Collectors.joining());
            var last = movements.get(movements.size() - 1);
            if (last.getStatus() == PublicActionStatus.SUCCESS) {
                // A later timeout can have no movement facts, so identify the verified action explicitly.
                details += "第 " + last.getSequence() + " 项行动中，伙伴" + movementNotice(last);
            }
            if (result.isWalkRecoveryNotice() || result.getPublicToolIssue() == PublicToolIssue.WALK_FAILED) return details;
            if (!details.isEmpty()) return result.getPublicToolIssue().getNotice() + details;
        }
        String detail = result.getPublicToolIssue().getNotice();
        String succeeded = actionLabels(actions, true);
        String failed = actionLabels(actions, false);
        if (failed.isEmpty() || succeeded.isEmpty()) return detail;
        return "部分调用成功（" + succeeded + "），" + failed + "未全部完成。" + detail;
    }

    private static String movementNotice(PublicActionResult action) {
        var facts = action.getMovement();
        if (facts.isSuccess()) {
            if (ToolCatalog.isWalk(storedToolCapability(action.getTool()))) return "已走完指定距离。";
            if ("APPROACHED".equals(facts.getOutcome())) return "已接近目标。";
            return "已到达目标。";
        }
        String reason = facts.getStopReason() == null ? facts.getOutcome() : facts.getStopReason();
        var semantics = GameplayCapabilityPorts.actionReceiptSemantics();
        String detail = semantics.goalLandingClearanceFailure(facts) ? "目标未通过落脚检查。"
                : switch (reason) {
            case "OUT_OF_RANGE" -> "目标超出本次寻路范围。";
            case "UNSUPPORTED" -> "GOAL".equals(facts.getStage()) ? "目标位置缺少支撑。" : "缺少安全支撑。";
            case "TOO_HIGH" -> "前方高差过大。";
            case "TOO_FAR_DOWN" -> "前方落差过大。";
            case "HEADROOM" -> "上方空间不足。";
            case "BLOCK_CLEARANCE", "ENTITY_CLEARANCE" -> "前方空间不足。";
            case "NO_SUPPORT" -> "前方缺少安全落脚点。";
            case "HAZARD" -> "检测到危险地形。";
            case "UNKNOWN", "UNKNOWN_TERRAIN", "INSUFFICIENT_DATA" -> "现场信息不足。";
            case "NO_PROGRESS" -> facts.isStarted() ? "未能继续前进。" : "未能向目标前进。";
            case "STUCK" -> "未观察到继续前进。";
            case "LEFT_LINE", "OFF_ROUTE" -> "偏离了行进路线。";
            case "INTERRUPTED", "CANCELLED", "CLOSED" -> "移动被中断。";
            case "UNBOUND" -> "当前没有绑定伙伴。";
            case "BINDING_CHANGED", "STALE_BINDING" -> "伙伴绑定发生变化。";
            case "REFERENCE_INVALID", "UNKNOWN_REFERENCE", "UNKNOWN_DIMENSION", "WRONG_DIMENSION",
                    "EXPIRED", "REFERENCE_CHANGED", "REFERENCE_OUT_OF_RANGE" -> "观察引用已无法用于这次移动。";
            case "BUDGET_EXHAUSTED", "TIMEOUT" -> "本次移动用完了处理预算。";
            default -> switch (facts.getStage()) {
                case "START" -> "起点未通过通行检查。";
                case "GOAL" -> "无法确认目标落点。";
                case "SAMPLING" -> "地形采样未完成。";
                case "SEARCH" -> "在当前约束内未找到可走路线。";
                default -> "未完成请求的移动。";
            };
        };
        if (!facts.isStarted()) return detail + "本次未起步。";
        var displacement = facts.getActualDisplacement();
        if (displacement != null) detail += "实际位移约 " + displacement + " 格。";
        else if (facts.getForwardProgress() != null && facts.getForwardProgress() > 0) {
            detail += "沿请求方向前进约 " + facts.getForwardProgress() + " 格。";
        }
        var remaining = facts.getRemainingDistance();
        if (remaining != null) {
            String distance = remaining < 0.001 ? "不足 0.001" : "约 " + Math.round(remaining * 1000) / 1000.0;
            detail += "已停下，距原目标的直线距离" + distance + " 格。";
        }
        return detail;
    }

    private static String actionLabels(List<PublicActionResult> actions,
            boolean success) {
        return actions.stream().filter(action -> (action.getIssue() == null) == success)
                .map(PublicActions::actionLabel).distinct().collect(Collectors.joining("、"));
    }

    private static String actionLabel(PublicActionResult action) {
        if ("lua".equals(action.getTool())) return "脚本";
        return switch (storedToolCapability(action.getTool())) {
            case COMMAND -> "命令";
            case MOVE_TO -> "步行寻路";
            case WALK -> "直行";
            case PERCEPTION -> "环境观察";
            default -> "其他工具";
        };
    }

    public static ToolCapability storedToolCapability(String tool) {
        if (tool == null) return ToolCapability.NONE;
        return switch (tool) {
            case "move_to" -> ToolCapability.MOVE_TO;
            case "walk" -> ToolCapability.WALK;
            case "run_command" -> ToolCapability.COMMAND;
            case "perception" -> ToolCapability.PERCEPTION;
            default -> ToolCapability.NONE;
        };
    }

    ToolCapability toolCapability(String tool) {
        var live = ToolCatalog.capability(tool, capabilities);
        return live != ToolCapability.NONE ? live : storedToolCapability(tool);
    }

    /** Budget the largest possible manifest before dispatch; provider tool messages stay byte-for-byte paired. */
    String reserve(String system, List<ToolDefinition> tools, int count) {
        // A reader or local script can consume a turn without recording an action.
        if (count != 1 || batchStart == results.size()) rejectedObservation = null;
        if (count == 0) return prompt(system);
        batchStart = results.size();
        singleCalls.set(batchStart + 1, count == 1);
        advertised = tools.stream().map(ToolDefinition::getName).collect(Collectors.toSet());
        capabilities = ToolCatalog.capabilityIndex(tools);
        int width = advertised.stream().mapToInt(String::length).max().orElse(0);
        String row = "\n" + prefix + (batchStart + count) + " " + "x".repeat(Math.max(width, 7)) + " interrupted";
        return priorMovement(system + HEADER) + row.repeat(count);
    }

    String prompt(String system) {
        if (results.isEmpty()) return system;
        var prompt = new StringBuilder(priorMovement(system + HEADER));
        for (var action : results.subList(batchStart, results.size())) {
            prompt.append(row(action));
        }
        return prompt.toString();
    }

    private String priorMovement(String system) {
        // Keep the latest movement visible even if the next batch only observes.
        for (int i = batchStart - 1; i >= 0; i--) {
            var action = results.get(i);
            if (ToolCatalog.isMovement(toolCapability(action.getTool()))) return system + row(action);
        }
        return system;
    }

    private String row(PublicActionResult action) {
        return "\n" + prefix + action.getSequence() + " " + action.getTool()
                + " " + action.getStatus().name().toLowerCase(Locale.ROOT);
    }

    /** Only successful observations may accompany a movement reported without an explicit reference. */
    PublicActionResult resolveImplicitMovement() {
        PublicActionResult movement = null;
        for (var action : results) {
            if (action.getStatus() != PublicActionStatus.SUCCESS || action.getIssue() != null) return null;
            var capability = toolCapability(action.getTool());
            if (ToolCatalog.isPerception(capability)) continue;
            if (movement != null || !ToolCatalog.isMovement(capability)
                    || action.getMovement() == null || !action.getMovement().isSuccess()) return null;
            movement = action;
        }
        return movement == null ? null : resolve(movement.getSequence().toString(), movement.getTool(), "success");
    }

    /** Sequence numbers are assigned once per query. A supplied prefix must match in full. */
    PublicActionResult resolve(String ref, String tool,
            String status) {
        for (var action : results) {
            String number = action.getSequence().toString();
            if (!number.equals(ref) && !(prefix + number).equals(ref)) continue;
            String actual = action.getTool();
            if ("unknown".equals(actual) || "lua".equals(actual) || tool != null && !actual.equals(tool)) return null;
            return action.getStatus().name().toLowerCase(Locale.ROOT).equals(status) ? action : null;
        }
        return null;
    }
}
