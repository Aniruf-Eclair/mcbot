package mcbot.platform.api.world.environment.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/** At the observer cell. Weather is dimension-wide; precipitation is local. Temperature is the
 * biome's base value in game units. Nulls mean that the corresponding evidence is unavailable. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class ClimateResult extends AnirufResult {
    @InfoParam(ParamTag.STATUS)
    private final TerrainStatus status;
    @InfoParam(ParamTag.TYPE)
    private final String biome;
    @InfoParam(ParamTag.DETAIL)
    private final Float baseTemperature;
    @InfoParam(ParamTag.STATUS)
    private final Boolean skyExposed;
    @InfoParam(ParamTag.CURRENT)
    private final Integer effectiveLight;
    @InfoParam(ParamTag.STATUS)
    private final Boolean raining;
    @InfoParam(ParamTag.STATUS)
    private final Boolean thundering;
    @InfoParam(ParamTag.TYPE)
    private final String precipitation;
}
