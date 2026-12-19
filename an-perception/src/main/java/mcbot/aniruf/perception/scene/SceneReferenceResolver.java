package mcbot.aniruf.perception.scene;

import static mcbot.aniruf.perception.scene.constant.SceneObservationLimits.REFERENCE_LIMIT;
import static mcbot.aniruf.perception.scene.constant.SceneObservationLimits.REFERENCE_TTL_TICKS;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import lombok.Value;
import mcbot.common.domain.VecCoords;
import mcbot.aniruf.perception.scene.domain.SceneObservationFrame;
import mcbot.aniruf.perception.scene.domain.SceneReferenceParam;
import mcbot.aniruf.perception.scene.domain.SceneReferenceResult;
import mcbot.aniruf.perception.scene.enums.SceneReferenceStatus;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;

/** One instance per server session. Publish and resolve from the server thread. */
public final class SceneReferenceResolver {
    private final SecureRandom random = new SecureRandom();
    @InfoParam(ParamTag.TARGET)
    private final LinkedHashMap<String, ObservedTarget> targets = new LinkedHashMap<>();

    @Value
    private static class ObservedTarget {
        @InfoParam(ParamTag.REFERENCE)
        AnirufRef binding;
        @InfoParam(ParamTag.EVIDENCE)
        SceneObservationFrame frame;
        @InfoParam(ParamTag.POSITION)
        VecCoords point;
        @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
        BlockRef block;
        @InfoParam(ParamTag.TYPE)
        String blockTypeKey;
        @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
        EntityRef entity;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public String landmark(
            @InfoParam(ParamTag.REFERENCE) AnirufRef binding,
            @InfoParam(ParamTag.EVIDENCE) SceneObservationFrame frame,
            @InfoParam(ParamTag.POSITION) VecCoords point,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) BlockRef block,
            @InfoParam(ParamTag.TYPE) String typeKey) {
        return add(new ObservedTarget(binding, frame, point, block, typeKey, null));
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public String entity(
            @InfoParam(ParamTag.REFERENCE) AnirufRef binding,
            @InfoParam(ParamTag.EVIDENCE) SceneObservationFrame frame,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef entity) {
        return add(new ObservedTarget(binding, frame, null, null, null, entity));
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private String add(@InfoParam(ParamTag.TARGET) ObservedTarget target) {
        if (target.binding.dimensionKey().isBlank()) return null;
        byte[] token = new byte[12];
        String id;
        do {
            random.nextBytes(token);
            id = "obs_" + Base64.getUrlEncoder().withoutPadding().encodeToString(token);
        } while (targets.containsKey(id));
        targets.put(id, target);
        if (targets.size() > REFERENCE_LIMIT) targets.remove(targets.keySet().iterator().next());
        return id;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public SceneReferenceResult resolve(@InfoParam(ParamTag.GOAL) SceneReferenceParam param) {
        var target = targets.get(param.getReferenceId());
        if (target == null) return failure(SceneReferenceStatus.UNKNOWN_REFERENCE);
        var binding = param.getBinding();
        if (binding == null) return failure(SceneReferenceStatus.STALE_BINDING);
        var dimension = binding.dimensionKey();
        if (dimension.isBlank()) return failure(SceneReferenceStatus.UNKNOWN_DIMENSION);
        if (!target.binding.dimensionKey().equals(dimension)) return failure(SceneReferenceStatus.WRONG_DIMENSION);
        if (target.binding != binding) return failure(SceneReferenceStatus.STALE_BINDING);
        var now = param.getServerTick();
        long sampled = target.frame.getSampleTick();
        if (now == null || now < sampled || now - sampled >= REFERENCE_TTL_TICKS) {
            return failure(SceneReferenceStatus.EXPIRED);
        }
        return new SceneReferenceResult(SceneReferenceStatus.RESOLVED, dimension, target.frame,
                target.point, target.block, target.blockTypeKey, target.entity);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OUTCOME})
    private static SceneReferenceResult failure(@InfoParam(ParamTag.STATUS) SceneReferenceStatus status) {
        return new SceneReferenceResult(status, null, null, null, null, null, null);
    }
}
