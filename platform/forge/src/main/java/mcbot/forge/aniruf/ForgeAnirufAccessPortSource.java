package mcbot.forge.aniruf;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.attack.AnirufAttackAccess;
import mcbot.platform.api.aniruf.frame.AnirufAccessPortSource;
import mcbot.platform.api.aniruf.frame.AnirufAccessPorts;
import mcbot.platform.api.aniruf.interact.AnirufInteractAccess;
import mcbot.platform.api.aniruf.motion.AnirufMotionAccess;

/** Wires motion/attack/interact ports and builds {@link AnirufAccessPorts} per bound aniruf. */
public final class ForgeAnirufAccessPortSource implements AnirufAccessPortSource {

    private volatile AnirufMotionAccess motion;
    private volatile AnirufAttackAccess attack;
    private volatile AnirufInteractAccess interact;

    public void wire(AnirufMotionAccess motion, AnirufAttackAccess attack, AnirufInteractAccess interact) {
        this.motion = motion;
        this.attack = attack;
        this.interact = interact;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    @Override
    public AnirufAccessPorts ports(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        AnirufMotionAccess m = motion;
        AnirufAttackAccess a = attack;
        AnirufInteractAccess i = interact;
        if (m == null || a == null || i == null) {
            throw new IllegalStateException("ForgeAnirufAccessPortSource not wired");
        }
        return new AnirufAccessPorts(self, m, a, i);
    }
}