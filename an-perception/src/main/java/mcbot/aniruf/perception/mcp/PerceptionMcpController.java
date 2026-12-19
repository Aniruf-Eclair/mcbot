package mcbot.aniruf.perception.mcp;

import com.google.gson.JsonObject;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import lombok.RequiredArgsConstructor;
import mcbot.mcp.catalog.enums.ToolCapability;
import mcbot.aniruf.perception.common.PerceptionQueries;
import mcbot.aniruf.perception.exception.PerceptionException;
import mcbot.aniruf.perception.information.PerceptionRelations;
import mcbot.aniruf.perception.look.LookControl;
import mcbot.aniruf.perception.look.domain.LookAtParam;
import mcbot.aniruf.perception.look.domain.LookAtResult;
import mcbot.aniruf.perception.survey.PerceptionSurvey;
import mcbot.aniruf.perception.lua.PerceptionLuaController;
import mcbot.aniruf.perception.mcp.compat.PerceptionArgumentCompat;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.survey.constant.SurveyLimits;
import mcbot.aniruf.perception.survey.domain.PerceptionParam;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.aniruf.perception.survey.enums.SurveyDirection;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.mcp.annotation.McpTool;
import mcbot.mcp.annotation.Skill;
import mcbot.mcp.compat.McpArgumentRecovery;
import mcbot.mcp.exception.McpException;
import org.springframework.lang.Nullable;

@McpTool.Group
@RequiredArgsConstructor
public final class PerceptionMcpController implements McpArgumentRecovery, PerceptionLuaController {
    private final AnirufQueryQueue queue;
    private final PerceptionQueries queries;
    private final SceneReferenceResolver references;
    private final LookControl<PerceptionResult> look;

    public PerceptionMcpController(AnirufQueryQueue queue, PerceptionQueries queries, SceneReferenceResolver references) {
        this(queue, queries, references, null);
    }

    public PerceptionMcpController(AnirufQueryQueue queue, PerceptionQueries queries) {
        this(queue, queries, new SceneReferenceResolver());
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.ASSESSMENT})
    @Override
    public void recoverArguments(
            @InfoParam({ParamTag.CURRENT, ParamTag.CONSTRAINT}) JsonObject arguments, BiConsumer<String, String> report) {
        PerceptionArgumentCompat.recover(arguments, report);
    }

    @Override
    @InfoMethod(value = {MethodTag.ENVIRONMENT, MethodTag.SELF, MethodTag.VISION,
            MethodTag.ENTITY, MethodTag.BLOCK, MethodTag.CONTACT, MethodTag.WEATHER, MethodTag.TERRAIN,
            MethodTag.EVENT, MethodTag.VITAL, MethodTag.INVENTORY, MethodTag.EQUIPMENT,
            MethodTag.ITEM, MethodTag.ENTITY_GROUP, MethodTag.OBSERVATION, MethodTag.POSTURE},
            relations = {PerceptionRelations.class, PerceptionRelations.Look.class})
    @McpTool(agentCapability = ToolCapability.PERCEPTION, description = "按 sections 查看伙伴当前周围。"
            + "visible 返回前方视野和八方向抽样，默认不转头。获准后可指定 look_at 转头再观察。没采到不代表不存在。"
            + "nearby 是独立的精确范围查询。senses 中 peripheral 是余光，intuition 只是近身感觉，approaching 表示对方正靠近。"
            + "body 含姿态、运动、生命、饥饿、氧气、护甲和效果。inventory 查背包，equipment 查双手和穿戴。"
            + "drops 查范围内掉落物，groups 查多次采样的群组。threats 只列已见的敌意或锁定证据，block 可查方块详情和可见命中面。"
            + "climate 查本地气候，environment 含气候和最多16格的地形与结构抽样，开口不保证通行。"
            + "events 查近期听声、受伤、物品及方块变化，不能视为现状。"
            + "recent 返回过去 40 tick 内的目击和感觉，方位以采样时为准，不能用作当前目标。reference_id 供 move_to 使用。")
    @Skill
    public CompletableFuture<PerceptionResult> perception(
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
                    + "世界目标点 x、y、z；已有 reference_id。direction 仅筛选转后的视野。") LookAtParam lookAt) {
        var request = new PerceptionParam(sections == null ? null : List.copyOf(sections), radius, direction, x, y, z);
        if (lookAt == null) return submit(request, null);
        // Reject an invalid observation before taking a real action. Preserve corrections in the queued survey.
        try {
            PerceptionSurvey.validate(request);
        } catch (PerceptionException invalid) {
            return CompletableFuture.failedFuture(McpException.invalidArgument(invalid.getMessage(), invalid));
        }
        if (look == null) return CompletableFuture.failedFuture(McpException.invalidState("look_at unavailable"));
        return look.observe(lookAt, pose -> submit(request, pose));
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    private CompletableFuture<PerceptionResult> submit(@InfoParam(ParamTag.GOAL) PerceptionParam request,
            @InfoParam(ParamTag.EVIDENCE) LookAtResult pose) {
        var survey = queries.survey(references, pose);
        return queue.submit(param -> {
            try {
                return survey.prepare(param);
            } catch (PerceptionException invalid) {
                throw McpException.invalidArgument(invalid.getMessage(), invalid);
            }
        }, request);
    }
}
