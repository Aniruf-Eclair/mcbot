package mcbot.aniruf.mainhand;

import mcbot.aniruf.exception.AnirufException;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import mcbot.platform.api.aniruf.inventory.mainhand.AnirufMainHandAccess;
import mcbot.platform.api.aniruf.inventory.mainhand.domain.AnirufReadMainHandResult;

/** Gameplay helpers over {@link AnirufMainHandAccess}. */
public final class AnirufMainHandQueries {

    private AnirufMainHandQueries() {}

    @InfoMethod({MethodTag.EQUIPMENT, MethodTag.OBSERVATION})
    public static AnirufReadMainHandResult read(AnirufMainHandAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        AnirufException.required(access, "mainHand");
        AnirufException.required(self, "self");
        return access.readMainHand(self);
    }

    @InfoMethod({MethodTag.EQUIPMENT, MethodTag.STATE})
    public static boolean isEmpty(AnirufMainHandAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        return read(access, self).getStack() == null;
    }

    /**
     * Lightweight heuristic: registry id suffix suggests a digging tool (pickaxe, shovel, axe, hoe).
     *
     * <p>Not a substitute for block-specific mining checks on the platform layer.
     */
    @InfoMethod({MethodTag.EQUIPMENT, MethodTag.STATE})
    public static boolean isLikelyDiggingTool(AnirufMainHandAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        AnirufItemStackView stack = read(access, self).getStack();
        if (stack == null || stack.getItemId() == null) {
            return false;
        }
        String path = stack.getItemId();
        int colon = path.indexOf(':');
        if (colon >= 0) {
            path = path.substring(colon + 1);
        }
        return path.endsWith("_pickaxe")
                || path.endsWith("_shovel")
                || path.endsWith("_axe")
                || path.endsWith("_hoe");
    }
}