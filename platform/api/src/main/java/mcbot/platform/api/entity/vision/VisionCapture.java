package mcbot.platform.api.entity.vision;

import java.util.concurrent.CompletableFuture;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.domain.VisionCaptureParam;
import mcbot.platform.api.entity.vision.domain.VisionCaptureResult;

/**
 * Request a first-person world frame, without a HUD. Safe to submit from any thread.
 * Never wait for this future on a game thread. A local renderer must track the observer
 * in the requested dimension. Unavailable, busy and invalid requests fail exceptionally.
 */
@FunctionalInterface
public interface VisionCapture {
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    CompletableFuture<VisionCaptureResult> capture(@InfoParam(ParamTag.GOAL) VisionCaptureParam param);
}
