package mcbot.platform.api.entity.simulate.exception;

import mcbot.platform.api.entity.simulate.EntitySimulation;

/** Thrown when {@link EntitySimulation#forward} is invoked while the global switch is off. */
public final class EntitySimulationDisabledException extends EntitySimulationException {
    public static final String CODE = "platform.entity_simulation.disabled";

    public EntitySimulationDisabledException() {
        super(CODE, "Entity forward simulation is disabled; call setEnabled(true) or set "
                + "entitySimulationEnabled in serverconfig/mcbot-server.toml");
    }
}