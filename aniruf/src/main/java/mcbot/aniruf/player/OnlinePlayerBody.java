package mcbot.aniruf.player;

import mcbot.aniruf.posture.PostureBody;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.platform.api.entity.player.PlayerRef;

/** Online other-player alive checks and geometry reads. */
public final class OnlinePlayerBody {

    private OnlinePlayerBody() {}

    @InfoMethod({MethodTag.PLAYER, MethodTag.OBSERVATION})
    public static boolean valid(
            PlayerRead players,
            @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE}) PlayerRef player,
            @InfoParam(ParamTag.SAMPLE_TICK) Long tick) {
        if (players == null || player == null) {
            return false;
        }
        try {
            if (!players.online(player)) {
                return false;
            }
            EntitySnapshot snapshot = players.read(player);
            return snapshot != null
                    && snapshot.alive()
                    && player.entity().equals(snapshot.ref())
                    && player.uuid().equals(snapshot.identity().uuid())
                    && (tick == null || snapshot.placement().worldGameTime() == tick);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.OBSERVATION})
    public static Box3d bounds(
            PlayerRead players,
            EntityDetailRead details,
            @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE}) PlayerRef player,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        if (players == null || details == null || player == null || self == null) {
            return null;
        }
        if (player.entity().dimensionKey().equals(self.dimensionKey())
                && player.entity().uuid().equals(self.uuid())) {
            return null;
        }
        try {
            if (!players.online(player)) {
                return null;
            }
            var bounds = details.geometry(player.entity()).getBounds();
            Vec3d feet = PostureBody.feet(bounds);
            return finite(feet) && Double.isFinite(bounds.maxY())
                            && bounds.maxX() > bounds.minX()
                            && bounds.maxY() > bounds.minY()
                            && bounds.maxZ() > bounds.minZ()
                    ? bounds
                    : null;
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.OBSERVATION})
    public static Vec3d feet(
            PlayerRead players,
            EntityDetailRead details,
            @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE}) PlayerRef player,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        Box3d bounds = bounds(players, details, player, self);
        return bounds == null ? null : PostureBody.feet(bounds);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.STATE})
    private static boolean finite(@InfoParam(ParamTag.POSITION) Vec3d position) {
        return position != null
                && Double.isFinite(position.x())
                && Double.isFinite(position.y())
                && Double.isFinite(position.z());
    }
}