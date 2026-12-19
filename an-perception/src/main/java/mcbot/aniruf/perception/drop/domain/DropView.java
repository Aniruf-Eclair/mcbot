package mcbot.aniruf.perception.drop.domain;

import lombok.Data;
import mcbot.aniruf.perception.nearby.domain.EntityLocation;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
public final class DropView {
    @InfoParam(ParamTag.POSITION)
    private final EntityLocation location;
    @InfoParam(ParamTag.TYPE)
    private final String itemId;
    @InfoParam(ParamTag.QUANTITY)
    private final Integer count;
}
