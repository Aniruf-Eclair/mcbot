package mcbot.platform.api.world.environment;

import java.util.Optional;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.world.environment.domain.ClimateResult;

/** Server thread, loaded chunks only. No search for nearby structures or their hidden extents. */
@FunctionalInterface
public interface WorldEnvironmentRead {
    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.WEATHER, MethodTag.OBSERVATION})
    ClimateResult climate(@InfoParam(ParamTag.POSITION) BlockRef at);

    /** Positive evidence of piece bounds at a supplied cell. This does not prove who placed the block. */
    @InfoMethod({MethodTag.STRUCTURE, MethodTag.OBSERVATION})
    default Optional<String> coveringPiece(@InfoParam(ParamTag.POSITION) BlockRef at) {
        return Optional.empty();
    }
}
