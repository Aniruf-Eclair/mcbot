package mcbot.aniruf.behavior.look;

import java.util.function.LongSupplier;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.behavior.exception.BehaviorException;
import mcbot.aniruf.posture.PostureBody;
import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.aniruf.perception.look.domain.LookAtParam;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.scene.domain.SceneReferenceParam;
import mcbot.aniruf.perception.scene.enums.SceneReferenceStatus;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.block.BlockRead;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.EntityView;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.platform.api.entity.player.PlayerRef;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/** Relative angles are fixed at submission. World targets follow the eye and entity until alignment. */
@RequiredArgsConstructor
public final class LookTarget {
    @InfoParam(ParamTag.REFERENCE)
    private final AnirufRef self;
    private final EntityRead entities;
    private final PlayerRead players;
    private final BlockRead blocks;
    private final SceneReferenceResolver references;
    private final LongSupplier clock;
    @InfoParam(ParamTag.GOAL)
    private final MotionLookIntent intent = new MotionLookIntent();
    @InfoParam(ParamTag.POSITION)
    private VecCoords point;
    @InfoParam(ParamTag.REFERENCE)
    private String reference;

    @InfoMethod({MethodTag.POSTURE, MethodTag.ASSESSMENT})
    EntityView prepare(@InfoParam(ParamTag.GOAL) LookAtParam param) {
        if (param == null) throw new BehaviorException("invalid_target");
        var start = view();
        boolean coordinates = param.getX() != null || param.getY() != null || param.getZ() != null;
        reference = param.getReferenceId();
        if (param.getYaw() != null || param.getPitch() != null) {
            double yaw = param.getYaw() == null ? 0 : param.getYaw();
            double pitch = start.pitch() + (param.getPitch() == null ? 0 : param.getPitch());
            if (coordinates || reference != null || !Double.isFinite(yaw)
                    || !Double.isFinite(pitch) || Math.abs(pitch) > 90) throw new BehaviorException("invalid_target");
            intent.setYaw(relativeHeading(start.yaw(), yaw));
            intent.setPitch((float) pitch);
        } else if (coordinates) {
            if (reference != null || param.getX() == null || param.getY() == null || param.getZ() == null) {
                throw new BehaviorException("invalid_target");
            }
            point = new VecCoords(param.getX(), param.getY(), param.getZ());
        } else if (reference == null || reference.isBlank()) {
            throw new BehaviorException("invalid_target");
        }
        aim(start);
        return start;
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.OBSERVATION})
    EntityView view() {
        var body = entities.read(self.entity());
        if (!PostureBody.matches(self, body)) throw new BehaviorException("unavailable_body");
        var view = body.view().orElseThrow(() -> new BehaviorException("missing_view"));
        if (!Float.isFinite(view.yaw()) || !Float.isFinite(view.pitch())) throw new BehaviorException("missing_view");
        return view;
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.INTENTION})
    MotionLookIntent aim(@InfoParam(ParamTag.ORIENTATION) EntityView view) {
        var target = reference == null ? point : resolve();
        if (target == null) return intent;
        var eye = view.eyePosition();
        double x = target.x() - eye.x(), y = target.y() - eye.y(), z = target.z() - eye.z();
        double horizontal = Math.hypot(x, z);
        if (!Double.isFinite(horizontal) || !Double.isFinite(y) || horizontal == 0 && y == 0) {
            throw new BehaviorException("invalid_target");
        }
        intent.setYaw(horizontal == 0 ? view.yaw() : (float) Math.toDegrees(Math.atan2(-x, z)));
        intent.setPitch((float) Math.toDegrees(Math.atan2(-y, horizontal)));
        return intent;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private VecCoords resolve() {
        if (references == null || clock == null) throw new BehaviorException("reference_unavailable");
        var observed = references.resolve(new SceneReferenceParam(reference, self, clock.getAsLong()));
        if (observed.getStatus() != SceneReferenceStatus.RESOLVED) {
            throw new BehaviorException("reference_" + observed.getStatus().name());
        }
        var ref = observed.getEntity();
        if (ref != null) {
            if (self.uuid().equals(ref.uuid()) || !self.dimensionKey().equals(ref.dimensionKey())) {
                throw new BehaviorException("reference_changed");
            }
            var player = new PlayerRef(ref);
            var target = players.online(player) ? players.read(player) : entities.read(ref);
            if (target == null || !target.alive() || !ref.equals(target.ref())
                    || !ref.uuid().equals(target.identity().uuid())) throw new BehaviorException("reference_changed");
            return target.view().map(EntityView::eyePosition).orElse(target.placement().position());
        }
        var block = observed.getBlock();
        if (block == null || blocks == null || observed.getWorldPoint() == null
                || !self.dimensionKey().equals(block.dimensionKey())) throw new BehaviorException("reference_unavailable");
        var snapshot = blocks.read(block);
        if (snapshot == null || !block.equals(snapshot.ref()) || snapshot.status() != TerrainStatus.LOADED
                || !Boolean.FALSE.equals(snapshot.air()) || snapshot.typeKey() == null
                || !snapshot.typeKey().equals(observed.getBlockTypeKey())) throw new BehaviorException("reference_changed");
        return observed.getWorldPoint();
    }

    private static float relativeHeading(float yaw, double relativeAngle) {
        return (float) Math.IEEEremainder(yaw + Math.IEEEremainder(relativeAngle, 360), 360);
    }
}
