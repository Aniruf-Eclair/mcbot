package mcbot.aniruf.behavior.move.mcp;

import static mcbot.aniruf.behavior.move.constant.MoveLimits.*;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import mcbot.aniruf.query.constant.QueryLimits;
import mcbot.aniruf.behavior.information.MoveToRelations;
import mcbot.aniruf.behavior.move.MoveFacts;
import mcbot.aniruf.behavior.move.domain.MoveTicket;
import mcbot.aniruf.behavior.move.domain.MoveToParam;
import mcbot.aniruf.behavior.move.domain.WalkParam;
import mcbot.aniruf.behavior.move.domain.WalkResult;
import mcbot.aniruf.behavior.move.enums.WalkDirection;
import mcbot.aniruf.behavior.move.lua.MoveLuaController;
import mcbot.aniruf.behavior.move.MoveBehavior;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.mcp.annotation.McpTool;
import mcbot.mcp.annotation.Skill;
import mcbot.mcp.registry.McpToolRegistry;
import org.springframework.lang.Nullable;

@McpTool.Group
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class MoveMcpController implements MoveLuaController, McpToolRegistry.PlayerScoped {
    private final @Nullable MoveBehavior moves;
    private final Executor serverThread;
    @InfoParam({ParamTag.SOURCE, ParamTag.IDENTITY})
    private final transient UUID player;

    public MoveMcpController(@Nullable MoveBehavior moves, Executor serverThread) {
        this(moves, serverThread, null);
    }

    @InfoMethod({MethodTag.COMMUNICATION, MethodTag.PLAYER})
    @Override public MoveMcpController forPlayer(@InfoParam({ParamTag.SOURCE, ParamTag.IDENTITY}) UUID player) {
        return new MoveMcpController(moves, serverThread, player);
    }

    @Override
    @InfoMethod(value = {MethodTag.MOVEMENT, MethodTag.TASK, MethodTag.INTENTION}, relations = MoveToRelations.class)
    @McpTool(agentCapability = ToolCapability.MOVE_TO, description = "沿安全地面路径分段移动。四种组合互斥：完整 x、y、z 脚底坐标；"
            + "direction 与 distance（大于 " + MIN_DIRECTION_MOVE_DISTANCE + " 格）沿请求时朝向寻路；"
            + "reference_id 可为观察引用（可附 radius），或公屏直接调用时单独用 " + SENDER_REFERENCE + " 接近发言者一次；"
            + "explore=true 朝方向选落脚点，可附 radius（最多 " + MAX_EXPLORE_RADIUS + " 格）与 direction。"
            + "接近发言者用 APPROACHED，精确到达或探索落点用 ARRIVED，仅向原目标靠近用 PARTIAL。")
    @Skill
    public CompletableFuture<WalkResult> moveTo(
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION})
            @Nullable @Schema(description = "精确脚底 X，向东为正") Double x,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION})
            @Nullable @Schema(description = "精确脚底 Y，向上为正") Double y,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION})
            @Nullable @Schema(description = "精确脚底 Z，向南为正") Double z,
            @InfoParam(ParamTag.EXPLORATION) @Nullable @Schema(description = "设为 true，探索可落脚地点") Boolean explore,
            @InfoParam(ParamTag.RANGE)
            @Nullable @Schema(description = "探索或引用半径，探索默认 " + DEFAULT_EXPLORE_RADIUS + "、引用默认 "
                    + DEFAULT_REFERENCE_RADIUS + "，上限 " + MAX_EXPLORE_RADIUS + " 格", minimum = "" + MIN_SELECTION_RADIUS,
                    maximum = "" + MAX_EXPLORE_RADIUS) Double radius,
            @InfoParam(ParamTag.DIRECTION) @Nullable @Schema(description = "相对请求时视角的方向") WalkDirection direction,
            @InfoParam(ParamTag.DISTANCE)
            @Nullable @Schema(description = "沿 direction 的寻路距离，大于 " + MIN_DIRECTION_MOVE_DISTANCE,
                    minimum = "" + MIN_DIRECTION_MOVE_DISTANCE) Double distance,
            @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE})
            @Nullable @Schema(description = REFERENCE_DESCRIPTION) String referenceId) {
        var ticket = moves.moveTo(new MoveToParam(x, y, z, explore, radius, direction, distance, referenceId), player);
        return replyFor(ticket, ticket.getProgress());
    }

    @Override
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.TASK, MethodTag.INTENTION})
    @McpTool(agentCapability = ToolCapability.WALK, description = "保持视角，沿指定方向直走一小段，遇险停车。0 朝前，+90 向右，-90 向左，180 向后。"
            + "仅 success 为 true 且 outcome 为 COMPLETED 时走完请求距离。")
    @Skill
    public CompletableFuture<WalkResult> walk(
            @InfoParam(ParamTag.ORIENTATION) @Schema(description = "相对收到请求时伙伴视角的角度，允许小数，正值向右") double angle,
            @InfoParam(ParamTag.DISTANCE)
            @Schema(description = "直行距离，" + MIN_WALK_DISTANCE + " 到 " + MAX_WALK_DISTANCE + " 格",
                    minimum = "" + MIN_WALK_DISTANCE, maximum = "" + MAX_WALK_DISTANCE) double distance) {
        return replyFor(moves.walk(new WalkParam(angle, distance)), null);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OUTCOME})
    private CompletableFuture<WalkResult> replyFor(@InfoParam(ParamTag.RESULT) MoveTicket ticket,
            @InfoParam(ParamTag.PROGRESS) @Nullable LongSupplier progress) {
        var reply = new McpTool.ResultFuture<WalkResult>(
                QueryLimits.TIMEOUT.toMillis() + MOVE_TIMEOUT_TICKS * 50L, progress);
        reply.whenComplete((ignored, failure) -> {
            if (reply.isCancelled() && ticket.getId() != null) serverThread.execute(() -> moves.cancel(ticket.getId()));
        });
        ticket.getCompletion().whenComplete((result, failure) -> {
            if (failure != null) reply.completeExceptionally(failure);
            else {
                var outcome = result.getOutcome();
                reply.complete(new WalkResult(MoveFacts.succeeded(outcome),
                        outcome, result.getStage(), result.isStarted(), result.getOrigin(), result.getFinalFeet(),
                        result.getActualDisplacement(),
                        result.getRequestedDistance(), result.getForwardProgress(), result.getStopReason(),
                        result.getSelectedTarget(), result.getPreviousTarget(), result.getHorizontalContact(),
                        result.getBinding(), result.getSampleTick(), result.getOriginalTarget(), result.getRemainingDistance()));
            }
        });
        return reply;
    }
}
