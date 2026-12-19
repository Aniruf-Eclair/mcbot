package mcbot.forge.entity.vision;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.entity.hostile.ForgeHostileEntityCatalog;
import mcbot.platform.api.entity.EntityRef;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;

/** Only detached refs cross the thread boundary. No world scan and no blocking on either game thread. */
@RequiredArgsConstructor
final class ForgeVisionThreats {
    static final ForgeVisionThreats UNKNOWN = new ForgeVisionThreats(null, Map.of());
    @InfoParam(ParamTag.SAMPLE_TICK)
    final Long gameTime;
    @InfoParam(ParamTag.THREAT)
    final Map<EntityRef, Boolean> threats;

    /** Called on the background encoder. A paused or closing server cannot establish intent. */
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    static ForgeVisionThreats check(MinecraftServer server, @InfoParam(ParamTag.SUBJECT) EntityRef observer,
            @InfoParam(ParamTag.COLLECTION) List<EntityRef> visible) {
        if (server == null || visible.isEmpty() || !server.isRunning()) return UNKNOWN;
        return server.submit(() -> {
            if (!(ForgeEntityRefs.resolve(server, observer).orElse(null) instanceof LivingEntity living)
                    || !living.isAlive()) return UNKNOWN;
            Map<EntityRef, Boolean> threats = new HashMap<>();
            for (var ref : visible) {
                var candidate = ForgeEntityRefs.resolve(server, ref).orElse(null);
                if (candidate != null) threats.put(ref, ForgeHostileEntityCatalog.hostileToward(living, candidate));
            }
            return new ForgeVisionThreats(living.level().getGameTime(), threats);
        }).completeOnTimeout(UNKNOWN, 250, TimeUnit.MILLISECONDS).join();
    }
}
