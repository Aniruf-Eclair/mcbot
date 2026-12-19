package mcbot.forge.aniruf.motion;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.control.AnirufControlState;
import net.minecraft.server.level.ServerPlayer;

/** Stores resolved control per binding body; applied in embodiment tick before {@code doTick()}. */
public final class ForgeAnirufMovementBridge {

    @InfoParam(ParamTag.IDENTITY)
    private final ConcurrentMap<UUID, AnirufControlState> pendingByBody = new ConcurrentHashMap<>();

    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.STATE})
    public void stage(@InfoParam(ParamTag.IDENTITY) UUID bodyUuid,
            @InfoParam(ParamTag.STATUS) AnirufControlState control) {
        if (bodyUuid == null || control == null) {
            return;
        }
        pendingByBody.put(bodyUuid, control);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.STATE})
    public void clear(@InfoParam(ParamTag.IDENTITY) UUID bodyUuid) {
        if (bodyUuid != null) {
            pendingByBody.remove(bodyUuid);
        }
    }

    @InfoMethod({MethodTag.SELF, MethodTag.MOVEMENT, MethodTag.PROGRESS})
    public void applyBeforeDoTick(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player) {
        if (player == null) {
            return;
        }
        // Session LOOK pulses have committed. Project world-relative input against the yaw used by travel.
        AnirufControlState control = pendingByBody.getOrDefault(player.getUUID(), AnirufControlState.NEUTRAL)
                .forViewYaw(player.getYRot());
        if (control.neutral()) {
            player.zza = 0f;
            player.xxa = 0f;
            player.setSprinting(false);
            player.setShiftKeyDown(false);
            return;
        }
        player.setSprinting(control.sprint());
        player.setShiftKeyDown(control.sneak());
        player.zza = (float) control.forward();
        player.xxa = (float) control.strafe();
    }
}
