package mcbot.aniruf.vision;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import mcbot.aniruf.exception.AnirufException;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.VisionCapture;
import mcbot.platform.api.entity.vision.VisionRead;
import mcbot.platform.api.entity.vision.domain.VisionCaptureParam;
import mcbot.platform.api.entity.vision.domain.VisionCaptureResult;
import mcbot.platform.api.entity.vision.domain.VisionPick;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;

/** Thin gameplay delegates over {@link VisionRead} (platform port stays in {@code platform/api}). */
public final class AnirufVisionQueries {

    private AnirufVisionQueries() {}

    /** Pass the bound body's entity() or another observer. No look action or tick-thread wait. */
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public static CompletableFuture<VisionCaptureResult> screenshot(VisionCapture capture,
            @InfoParam(ParamTag.GOAL) VisionCaptureParam param) {
        return AnirufException.required(capture, "capture").capture(param);
    }

    /** Observer center-ray pick with LOS out to {@code maxRange}. */
    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    public static Optional<VisionPick> pickObserverRay(VisionRead vision,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef observer,
            @InfoParam(ParamTag.CONSTRAINT) double maxRange) {
        AnirufException.required(vision, "vision");
        AnirufException.required(observer, "observer");
        if (maxRange <= 0d) {
            throw AnirufException.invalidArgument("maxRange must be positive");
        }
        VisionQueryParam param = new VisionQueryParam(observer);
        param.setMaxRange(maxRange);
        param.setCheckLineOfSight(true);
        param.setMaxHits(0);
        param.setPickRay(true);
        return vision.query(param).pick();
    }
}