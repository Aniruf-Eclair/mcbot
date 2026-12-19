package mcbot.platform.api.entity.vision.domain;

import java.util.Optional;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;

/** Center-ray pick when {@link VisionQueryParam#isPickRay()} is true. */
@Value
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class VisionPick {
    @InfoParam(ParamTag.TYPE)
    @NonNull VisionPickKind kind;
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    @NonNull Optional<BlockRef> block;
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    @NonNull Optional<EntityRef> entity;
    @InfoParam(ParamTag.POSITION)
    @NonNull Optional<VecCoords> hitPos;

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    public static VisionPick miss() {
        return new VisionPick(VisionPickKind.MISS, Optional.empty(), Optional.empty(), Optional.empty());
    }
}