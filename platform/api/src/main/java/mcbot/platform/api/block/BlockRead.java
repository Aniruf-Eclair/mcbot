package mcbot.platform.api.block;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.domain.BlockSnapshot;

/** Server-thread queries. Neither operation requests a chunk load. Check the snapshot status first. */
@FunctionalInterface
public interface BlockRead {
    /** Lightweight identity and air check. */
    @InfoMethod({MethodTag.BLOCK, MethodTag.OBSERVATION})
    BlockSnapshot read(@InfoParam(ParamTag.REFERENCE) BlockRef ref);

    /**
     * Requests properties, tags, fluid, hardness and light. Forge includes them for every loaded
     * cell. Adapters that only implement read return the basic snapshot with null details.
     */
    @InfoMethod({MethodTag.BLOCK, MethodTag.OBSERVATION})
    default BlockSnapshot inspect(@InfoParam(ParamTag.REFERENCE) BlockRef ref) {
        return read(ref);
    }
}
