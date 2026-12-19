package mcbot.forge.aniruf;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.frame.AnirufAccessPortSource;
import mcbot.platform.api.aniruf.frame.AnirufActionFrame;

/** Delegates frame commit to a wired {@link AnirufAccessPortSource}. */
public final class ForgeAnirufActionCommit {

    private final AnirufAccessPortSource portSource;

    public ForgeAnirufActionCommit(AnirufAccessPortSource portSource) {
        this.portSource = portSource;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    void commit(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.EVIDENCE) AnirufActionFrame frame) {
        frame.commit(portSource.ports(self));
    }
}