package mcbot.platform.api.aniruf.frame;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.attack.AnirufAttackAccess;
import mcbot.platform.api.aniruf.interact.AnirufInteractAccess;
import mcbot.platform.api.aniruf.motion.AnirufMotionAccess;

/**
 * Self ref and motion, attack, and interact ports supplied to {@link AnirufActionFrame#commit} and
 * forwarded to each {@link AnirufActionKey#commit}.
 */
public final class AnirufAccessPorts {

    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final AnirufRef self;
    private final AnirufMotionAccess motion;
    private final AnirufAttackAccess attack;
    private final AnirufInteractAccess interact;

    public AnirufAccessPorts(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            AnirufMotionAccess motion,
            AnirufAttackAccess attack,
            AnirufInteractAccess interact) {
        this.self = self;
        this.motion = motion;
        this.attack = attack;
        this.interact = interact;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public AnirufRef self() {
        return self;
    }

    public AnirufMotionAccess motion() {
        return motion;
    }

    public AnirufAttackAccess attack() {
        return attack;
    }

    public AnirufInteractAccess interact() {
        return interact;
    }
}