package mcbot.aniruf.perception.nearby.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntitySnapshot;

@Data
public final class NearbyEntityView {
    @InfoParam(ParamTag.POSITION)
    private final EntityLocation location;
    @InfoParam(ParamTag.EVIDENCE)
    private final EntitySnapshot snapshot;
}
