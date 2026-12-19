package mcbot.aniruf.behavior.move.lua;

import static mcbot.aniruf.behavior.move.constant.MoveLimits.*;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.concurrent.CompletableFuture;
import mcbot.aniruf.behavior.information.MoveToRelations;
import mcbot.aniruf.behavior.move.domain.WalkResult;
import mcbot.aniruf.behavior.move.enums.WalkDirection;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.lua.api.annotation.LuaTool;
import mcbot.mcp.annotation.Skill;
import org.springframework.lang.Nullable;

/** Lua discovery view of the same asynchronous movement operations used by MCP. */
@LuaTool.Group
public interface MoveLuaController {
    @InfoMethod(value = {MethodTag.MOVEMENT, MethodTag.TASK, MethodTag.INTENTION}, relations = MoveToRelations.class)
    @LuaTool
    @Skill
    CompletableFuture<WalkResult> moveTo(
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
            @Nullable @Schema(description = REFERENCE_DESCRIPTION) String referenceId);

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.TASK, MethodTag.INTENTION})
    @LuaTool
    @Skill
    CompletableFuture<WalkResult> walk(
            @InfoParam(ParamTag.ORIENTATION) @Schema(description = "相对收到请求时伙伴视角的角度，允许小数，正值向右") double angle,
            @InfoParam(ParamTag.DISTANCE)
            @Schema(description = "直行距离，" + MIN_WALK_DISTANCE + " 到 " + MAX_WALK_DISTANCE + " 格",
                    minimum = "" + MIN_WALK_DISTANCE, maximum = "" + MAX_WALK_DISTANCE) double distance);
}
