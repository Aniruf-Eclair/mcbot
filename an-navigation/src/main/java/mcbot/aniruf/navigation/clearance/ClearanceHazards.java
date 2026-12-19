package mcbot.aniruf.navigation.clearance;

import java.util.Set;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Fluids and contact damage blocks that invalidate walking and jump runways. */
public final class ClearanceHazards {
    public static final Set<String> HAZARDS = Set.of("minecraft:water", "minecraft:lava", "minecraft:fire",
            "minecraft:soul_fire", "minecraft:powder_snow", "minecraft:cactus", "minecraft:magma_block");

    private ClearanceHazards() {}

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public static boolean isHazard(@InfoParam(ParamTag.TYPE) String typeKey) {
        return typeKey != null && HAZARDS.contains(typeKey);
    }
}