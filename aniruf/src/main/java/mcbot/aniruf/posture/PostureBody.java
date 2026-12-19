package mcbot.aniruf.posture;

import java.util.List;
import mcbot.aniruf.posture.domain.PostureGeometry;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.status.domain.AnirufStatusResult;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.detail.domain.EntityEffectView;
import mcbot.platform.api.entity.detail.domain.EntityGeometryView;

/** Controlled-body identity, geometry, and sprint eligibility facts. */
public final class PostureBody {
    public static final String BLINDNESS_EFFECT_ID = "minecraft:blindness";
    public static final int SPRINT_MIN_FOOD = 6;

    private PostureBody() {}

    @InfoMethod({MethodTag.SELF, MethodTag.POSTURE, MethodTag.STATE})
    public static boolean matches(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.SUBJECT) EntitySnapshot body) {
        if (self == null || body == null || !body.alive()) {
            return false;
        }
        EntityRef expected = self.entity();
        return expected.equals(body.ref()) && self.uuid().equals(body.identity().uuid());
    }

    @InfoMethod({MethodTag.SELF, MethodTag.POSTURE, MethodTag.OBSERVATION})
    public static PostureGeometry geometry(EntityDetailRead details,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef body) {
        EntityGeometryView view = details.geometry(body);
        Box3d box = view.getBounds();
        Vec3d feet = feet(box);
        PostureGeometry geometry = new PostureGeometry();
        geometry.setBodyBox(box);
        geometry.setFeet(feet);
        geometry.setEye(new Vec3d(feet.x(), feet.y() + view.getEyeHeight(), feet.z()));
        geometry.setHalfWidth(view.getWidth() / 2.0);
        float liveHeight = view.getHeight();
        geometry.setStandingHeight(Math.max(1.8f, liveHeight));
        return geometry;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.POSTURE, MethodTag.STATE})
    public static Vec3d feet(@InfoParam(ParamTag.AREA) Box3d box) {
        return new Vec3d((box.minX() + box.maxX()) / 2, box.minY(), (box.minZ() + box.maxZ()) / 2);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.POSTURE, MethodTag.ASSESSMENT})
    public static boolean canSprint(
            @InfoParam(ParamTag.SUBJECT) EntitySnapshot body,
            @InfoParam(ParamTag.HUNGER) AnirufStatusResult status,
            EntityDetailRead details) {
        if (body == null || !body.alive() || status == null || details == null) {
            return false;
        }
        Integer food = status.getFoodLevel();
        if (food == null || food <= SPRINT_MIN_FOOD) {
            return false;
        }
        var kinematics = body.kinematics();
        if (kinematics.inWater() || kinematics.inLava()) {
            return false;
        }
        EntityGeometryView geometry = details.geometry(body.ref());
        if ("crouching".equals(geometry.getPose())) {
            return false;
        }
        return !hasBlindness(details.effects(body.ref()).orElse(null));
    }

    @InfoMethod({MethodTag.SELF, MethodTag.POSTURE, MethodTag.ASSESSMENT})
    private static boolean hasBlindness(@InfoParam(ParamTag.EVIDENCE) List<EntityEffectView> effects) {
        if (effects == null) {
            return false;
        }
        for (EntityEffectView effect : effects) {
            if (effect != null && BLINDNESS_EFFECT_ID.equals(effect.getEffectId())) {
                return true;
            }
        }
        return false;
    }
}