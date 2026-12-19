package mcbot.aniruf.chunk;

import java.util.List;
import java.util.function.Function;
import mcbot.aniruf.chunk.domain.ChunkView;
import mcbot.aniruf.chunk.enums.ChunkNeed;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.world.chunk.domain.ChunkRef;

@FunctionalInterface
public interface ChunkDemand {
    /**
     * Return visible chunks in priority order, including the still-needed portion of an earlier path.
     * Test candidates before expensive visibility checks to skip resident and shared terrain.
     */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    List<ChunkRef> sample(@InfoParam(ParamTag.EVIDENCE) ChunkView view, Function<ChunkRef, ChunkNeed> need);
}
