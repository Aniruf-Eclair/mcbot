package mcbot.platform.api.world.terrain;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;

/**
 * Server-thread validity of a watched block column and its one-block horizontal halo.
 * Invalidated on edits, chunk transitions or tracking eviction. Never valid again once false.
 * Does not cover the world border, entities, block entities or context-dependent geometry.
 */
@FunctionalInterface
public interface TerrainRevision {
    @InfoMethod({MethodTag.TERRAIN, MethodTag.STATE})
    boolean current();
}
