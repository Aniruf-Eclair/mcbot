package mcbot.platform.api.entity.vision.domain;

import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import lombok.experimental.Accessors;
import lombok.experimental.NonFinal;
import mcbot.common.basic.BasicResult;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Resolved observer frame plus optional pick, entity hits and sampled blocks. */
@Value
@RequiredArgsConstructor
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class VisionQueryResult implements BasicResult {
    @InfoParam(ParamTag.POSITION)
    @NonNull VecCoords eye;
    @InfoParam(ParamTag.ORIENTATION)
    float yaw;
    @InfoParam(ParamTag.ORIENTATION)
    float pitch;
    @InfoParam({ParamTag.TARGET, ParamTag.EVIDENCE})
    @NonNull Optional<VisionPick> pick;
    @InfoParam(ParamTag.EVIDENCE)
    @NonNull List<VisionEntityHit> entityHits;
    // Keep the original constructor for existing consumers.
    @InfoParam(ParamTag.EVIDENCE)
    @NonFinal List<VisionBlockHit> blockHits = List.of();
    @InfoParam(ParamTag.EVIDENCE)
    final transient VisionSupplement supplement = new VisionSupplement();
}
