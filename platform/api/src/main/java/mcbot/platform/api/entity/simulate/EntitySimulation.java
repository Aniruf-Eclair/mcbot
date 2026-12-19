package mcbot.platform.api.entity.simulate;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.simulate.constant.EntitySimulationLimits;
import mcbot.platform.api.entity.simulate.domain.EntitySimulationParam;
import mcbot.platform.api.entity.simulate.domain.EntitySimulationResult;
import mcbot.platform.api.entity.simulate.exception.EntitySimulationDisabledException;

/**
 * Forward-operates a single NPC mob on the server thread without leaving the live world changed after the call.
 *
 * <p>Default {@link #enabled()} is {@code false}. When disabled, {@link #forward} fails fast with
 * {@link EntitySimulationDisabledException}.
 *
 * <p>Rollback restores captured entity NBT and entity {@code RandomSource} state only; level RNG, block ticks,
 * other entities, and any packets emitted during forward ticks are not rewound. Callers must hold the server thread
 * and keep {@link EntitySimulationParam#getTickCount()} within {@link EntitySimulationLimits#MAX_TICKS}.
 */
public interface EntitySimulation {
    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    boolean enabled();

    /** Runtime toggle; must be invoked on the server thread. */
    @InfoMethod({MethodTag.CAPABILITY, MethodTag.STATE})
    void setEnabled(@InfoParam(ParamTag.CONSTRAINT) boolean enabled);

    @InfoMethod({MethodTag.ENTITY, MethodTag.MOVEMENT, MethodTag.PREDICTION})
    EntitySimulationResult forward(@InfoParam(ParamTag.GOAL) EntitySimulationParam param);
}