package mcbot.attention.visual.encoding.domain;
import lombok.Data;import lombok.EqualsAndHashCode;import mcbot.common.aniruf.AnirufResult;import mcbot.common.domain.VecCoords;import mcbot.common.information.annotation.InfoParam;import mcbot.common.information.enums.ParamTag;
@Data @EqualsAndHashCode(callSuper = true)
public final class VisionSceneGroup extends AnirufResult {
@InfoParam(ParamTag.POSITION) private final VecCoords centerWorld;
@InfoParam(ParamTag.QUANTITY) private final int visibleCount;
}