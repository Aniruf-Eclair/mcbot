package mcbot.aniruf.navigation.explore.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.aniruf.navigation.terrain.domain.NavigationBounds;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
@EqualsAndHashCode(callSuper = true)
public final class ExploreParam extends AnirufParam {
    @InfoParam(ParamTag.AREA)
    private final NavigationBounds bounds;
}
