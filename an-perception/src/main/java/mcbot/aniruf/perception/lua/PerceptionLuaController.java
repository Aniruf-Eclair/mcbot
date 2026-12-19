package mcbot.aniruf.perception.lua;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import mcbot.aniruf.perception.information.PerceptionRelations;
import mcbot.aniruf.perception.look.domain.LookAtParam;
import mcbot.aniruf.perception.survey.constant.SurveyLimits;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.aniruf.perception.survey.enums.SurveyDirection;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.lua.api.annotation.LuaTool;
import mcbot.mcp.annotation.Skill;
import org.springframework.lang.Nullable;

@LuaTool.Group
public interface PerceptionLuaController {
    @InfoMethod(value = {MethodTag.ENVIRONMENT, MethodTag.SELF, MethodTag.VISION,
            MethodTag.ENTITY, MethodTag.BLOCK, MethodTag.CONTACT, MethodTag.WEATHER, MethodTag.TERRAIN,
            MethodTag.EVENT, MethodTag.VITAL, MethodTag.INVENTORY, MethodTag.EQUIPMENT,
            MethodTag.ITEM, MethodTag.ENTITY_GROUP, MethodTag.OBSERVATION, MethodTag.POSTURE},
            relations = {PerceptionRelations.class, PerceptionRelations.Look.class})
    @LuaTool
    @Skill
    CompletableFuture<PerceptionResult> perception(
            @InfoParam(ParamTag.CATEGORY) @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                    description = "请从 body、nearby、visible、block、recent、climate、environment、events、inventory、equipment、drops、groups、threats 中选择至少一项") List<PerceptionSection> sections,
            @InfoParam(ParamTag.RANGE) @Nullable @Schema(description = "观察半径，默认 " + SurveyLimits.DEFAULT_RADIUS
                    + " 格", minimum = "0", exclusiveMinimum = true,
                    maximum = "" + SurveyLimits.MAX_RADIUS) Double radius,
            @InfoParam(ParamTag.DIRECTION)
            @Nullable @Schema(description = "仅收窄 visible 的相对方向") SurveyDirection direction,
            @InfoParam(ParamTag.POSITION) @Nullable @Schema(description = "block 段的方块 X") Double x,
            @InfoParam(ParamTag.POSITION) @Nullable @Schema(description = "block 段的方块 Y") Double y,
            @InfoParam(ParamTag.POSITION) @Nullable @Schema(description = "block 段的方块 Z") Double z,
            @InfoParam({ParamTag.TARGET, ParamTag.ORIENTATION})
            @Nullable @Schema(description = "仅在获准转头时指定，实际对齐后再观察。三选一：相对角 yaw 或 pitch（度，正值向右或向下）；"
                    + "世界目标点 x、y、z；已有 reference_id。direction 仅筛选转后的视野。") LookAtParam lookAt);

    @InfoMethod(value = {MethodTag.ENVIRONMENT, MethodTag.SELF, MethodTag.VISION,
            MethodTag.ENTITY, MethodTag.BLOCK, MethodTag.CONTACT, MethodTag.WEATHER, MethodTag.TERRAIN,
            MethodTag.EVENT, MethodTag.VITAL, MethodTag.INVENTORY, MethodTag.EQUIPMENT,
            MethodTag.ITEM, MethodTag.ENTITY_GROUP, MethodTag.OBSERVATION}, relations = PerceptionRelations.class)
    default CompletableFuture<PerceptionResult> perception(
            @InfoParam(ParamTag.CATEGORY) List<PerceptionSection> sections,
            @InfoParam(ParamTag.RANGE) Double radius, @InfoParam(ParamTag.DIRECTION) SurveyDirection direction,
            @InfoParam(ParamTag.POSITION) Double x, @InfoParam(ParamTag.POSITION) Double y,
            @InfoParam(ParamTag.POSITION) Double z) {
        return perception(sections, radius, direction, x, y, z, null);
    }
}
