package mcbot.aniruf.perception.scene;

import static mcbot.aniruf.perception.scene.enums.SceneReferenceLiveStatus.*;
import static mcbot.aniruf.perception.scene.enums.SceneReferenceStatus.RESOLVED;
import static mcbot.platform.api.world.terrain.enums.TerrainStatus.LOADED;

import lombok.RequiredArgsConstructor;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.aniruf.perception.scene.domain.SceneObservationFrame;
import mcbot.aniruf.perception.scene.domain.SceneReferenceLiveResult;
import mcbot.aniruf.perception.scene.domain.SceneReferenceParam;
import mcbot.aniruf.perception.scene.domain.SceneReferenceResult;
import mcbot.aniruf.perception.scene.enums.SceneReferenceLiveStatus;
import mcbot.aniruf.perception.scene.enums.SceneReferenceStatus;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRead;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.EntitySnapshot;

/** Stored reference resolution plus entity or block evidence on the live scene. */
@RequiredArgsConstructor
public final class SceneReferenceLiveCheck {
    @InfoParam(ParamTag.REFERENCE)
    private final SceneReferenceResolver references;
    @InfoParam(ParamTag.SUBJECT)
    private final EntityRead entities;
    @InfoParam(ParamTag.REFERENCE)
    private final BlockRead blocks;

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public SceneReferenceLiveResult check(@InfoParam(ParamTag.GOAL) SceneReferenceParam param) {
        var observed = references.resolve(param);
        if (observed.getStatus() != RESOLVED) return failure(map(observed.getStatus()), observed);
        var binding = param.getBinding();
        if (binding == null || observed.getFrame() == null) return failure(STALE_BINDING, observed);
        if (!binding.dimensionKey().equals(observed.getDimensionKey())) return failure(WRONG_DIMENSION, observed);

        if (observed.getEntity() != null) {
            return checkEntity(observed, binding);
        }
        return checkBlock(observed, binding);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private SceneReferenceLiveResult checkEntity(@InfoParam(ParamTag.EVIDENCE) SceneReferenceResult observed,
            @InfoParam(ParamTag.REFERENCE) AnirufRef binding) {
        var ref = observed.getEntity();
        if (ref == null || ref.equals(binding.entity()) || !binding.dimensionKey().equals(ref.dimensionKey())) {
            return failure(REFERENCE_CHANGED, observed);
        }
        EntitySnapshot entity;
        try {
            entity = entities.read(ref);
        } catch (RuntimeException unavailable) {
            return failure(REFERENCE_CHANGED, observed);
        }
        if (entity == null || !entity.alive() || !ref.equals(entity.ref())
                || !ref.uuid().equals(entity.identity().uuid())) {
            return failure(REFERENCE_CHANGED, observed);
        }
        var position = entity.placement().position();
        if (!finite(position)) return failure(UNKNOWN_TERRAIN, observed);
        return success(observed, position, null, null, ref);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private SceneReferenceLiveResult checkBlock(@InfoParam(ParamTag.EVIDENCE) SceneReferenceResult observed,
            @InfoParam(ParamTag.REFERENCE) AnirufRef binding) {
        var ref = observed.getBlock();
        var position = observed.getWorldPoint();
        if (ref == null || position == null || !binding.dimensionKey().equals(ref.dimensionKey())) {
            return failure(REFERENCE_CHANGED, observed);
        }
        BlockSnapshot block;
        try {
            block = blocks.read(ref);
        } catch (RuntimeException unavailable) {
            return failure(UNKNOWN_TERRAIN, observed);
        }
        if (block == null || block.status() != LOADED || block.typeKey() == null) return failure(UNKNOWN_TERRAIN, observed);
        if (!ref.equals(block.ref()) || !Boolean.FALSE.equals(block.air())
                || !block.typeKey().equals(observed.getBlockTypeKey())) {
            return failure(REFERENCE_CHANGED, observed);
        }
        return success(observed, position, ref, observed.getBlockTypeKey(), null);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OUTCOME})
    private static SceneReferenceLiveResult success(@InfoParam(ParamTag.EVIDENCE) SceneReferenceResult observed,
            @InfoParam(ParamTag.POSITION) VecCoords livePoint, @InfoParam(ParamTag.REFERENCE) mcbot.platform.api.block.BlockRef block,
            @InfoParam(ParamTag.TYPE) String blockTypeKey,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) mcbot.platform.api.entity.EntityRef entity) {
        return new SceneReferenceLiveResult(VALID, observed.getDimensionKey(), observed.getFrame(), livePoint, block,
                blockTypeKey, entity);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OUTCOME})
    private static SceneReferenceLiveResult failure(@InfoParam(ParamTag.STATUS) SceneReferenceLiveStatus status,
            @InfoParam(ParamTag.EVIDENCE) SceneReferenceResult observed) {
        return new SceneReferenceLiveResult(status, observed.getDimensionKey(), observed.getFrame(), null,
                observed.getBlock(), observed.getBlockTypeKey(), observed.getEntity());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    private static SceneReferenceLiveStatus map(@InfoParam(ParamTag.STATUS) SceneReferenceStatus status) {
        return switch (status) {
            case UNKNOWN_REFERENCE -> UNKNOWN_REFERENCE;
            case STALE_BINDING -> STALE_BINDING;
            case WRONG_DIMENSION -> WRONG_DIMENSION;
            case UNKNOWN_DIMENSION -> UNKNOWN_DIMENSION;
            case EXPIRED -> EXPIRED;
            case RESOLVED -> VALID;
        };
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static boolean finite(@InfoParam(ParamTag.POSITION) VecCoords point) {
        if (point == null) return false;
        return Double.isFinite(point.x()) && Double.isFinite(point.y()) && Double.isFinite(point.z());
    }
}