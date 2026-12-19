package mcbot.platform.api.world.chunk;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.world.chunk.domain.ChunkRef;

/** Server-thread, nonblocking observation requests scoped to a single owner. */
public interface WorldChunkAccess {
    /** True if full terrain is already available, regardless of who loaded it. Never loads terrain. */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    boolean isLoaded(@InfoParam({ParamTag.AREA, ParamTag.REFERENCE}) ChunkRef chunk);

    /**
     * Retain a single full chunk without adding simulation or waiting for generation.
     * Return true only if this owner acquired the request. Reject invalid or out-of-border chunks.
     */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.INTENTION})
    boolean request(@InfoParam({ParamTag.AREA, ParamTag.REFERENCE}) ChunkRef chunk);

    /** Remove only this owner's request. Safe after dimension removal or an earlier release. */
    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    void release(@InfoParam({ParamTag.AREA, ParamTag.REFERENCE}) ChunkRef chunk);
}
