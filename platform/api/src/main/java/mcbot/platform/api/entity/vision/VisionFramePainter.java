package mcbot.platform.api.entity.vision;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Map;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.domain.VisionCaptureMark;

/** Optional local overlay on the encoder worker, before PNG compression.
 * Only the RGB image may be edited. Ownership is top-left row-major mark number, zero for
 * unverified pixels. Return bounds of actually written labels, or null to use the default overlay. */
@FunctionalInterface
public interface VisionFramePainter {
    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    Map<Integer, Rectangle> paint(@InfoParam(ParamTag.EVIDENCE) BufferedImage image,
            @InfoParam(ParamTag.VISIBILITY) int[] owners,
            @InfoParam(ParamTag.COLLECTION) List<VisionCaptureMark> marks,
            @InfoParam(ParamTag.EYE) VecCoords eye, @InfoParam(ParamTag.METADATA) float[] worldToClip,
            @InfoParam(ParamTag.SAMPLE_TICK) long clientTick,
            @InfoParam({ParamTag.ORIENTATION, ParamTag.YAW}) float yaw,
            @InfoParam({ParamTag.ORIENTATION, ParamTag.PITCH}) float pitch,
            @InfoParam(ParamTag.STATUS) VisionDeliverLayout layout);
}
