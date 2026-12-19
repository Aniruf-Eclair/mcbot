package mcbot.platform.api.entity.vision;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;

/**
 * Read-only observation on the server thread. Distances are measured from the resolved eye.
 * Entity and block hits have independent limits and are returned nearest sample first.
 *
 * <p>At most 1,024 pickable candidates in loader order are tested in the range cube, so crowded
 * areas can be truncated before filtering or sorting. Entity visibility tests the nearest point
 * of the bounding box, then its centre and eight inset corners if necessary. With line-of-sight
 * enabled an outline blocking a sample rejects that sample. When supplied, consume the caller's
 * entity ray budget immediately before each such cast. A denied ray ends only the entity scan.
 * Already observed hits, block scans and the crosshair pick are retained.
 *
 * <p>Block scans always use the first block outline on each ray, ignoring entities and
 * fluids. A field scan uses at most 49 by 25 angular samples plus the centre ray. A targeted
 * scan probes a 3 by 3 grid just inside each cell face. Results describe observed faces only:
 * small shapes, narrow openings and distant blocks may fall between samples. Unknown terrain
 * stops a ray and never counts as a clear line of sight.
 */
public interface VisionRead {
    /**
     * Opt in before passing a BlockRaySlice. Each call returns only its own hits and applies
     * maxBlockHits to that slice. To retain all faces, keep the ray count within that limit,
     * merge by block and face using the nearest hit, then apply the final distance ordering.
     */
    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    default boolean supportsBlockRaySlices() { return false; }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    VisionQueryResult query(@InfoParam(ParamTag.GOAL) VisionQueryParam param);
}
