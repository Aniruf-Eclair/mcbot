package mcbot.forge.aniruf.embodiment;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Server-side fall damage for embodied companions without a real client. */
final class ForgeAnirufEmbodimentServerPhysics {
    private ForgeAnirufEmbodimentServerPhysics() {}

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.ASSESSMENT})
    static void checkFallDamage(@InfoParam(ParamTag.PARTICIPANT) ServerPlayer player,
            @InfoParam(ParamTag.POSITION) Vec3 tickStart) {
        if (player.isPassenger()) return;
        Vec3 displacement = player.position().subtract(tickStart);
        boolean grounded = player.onGround();
        if (displacement.y < 0 || grounded && player.fallDistance > 0) {
            player.doCheckFallDamage(displacement.x, displacement.y, displacement.z, grounded);
        }
    }
}