package mcbot.platform.api.aniruf.driver;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;

/** Factories for {@link AnirufTickDriver}. */
public final class AnirufTickDrivers {

    private static final AnirufTickDriver NO_OP = new AnirufTickDriver() {
        @InfoMethod({MethodTag.SELF, MethodTag.STATE})
        @Override
        public void tick(
                @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
                @InfoParam(ParamTag.TIMESTAMP) long worldTime, AnirufTickSink sink) {}

        @InfoMethod({MethodTag.SELF, MethodTag.STATE})
        @Override
        public boolean isFinished() {
            return false;
        }
    };

    private AnirufTickDrivers() {}

    public static AnirufTickDriver noOp() {
        return NO_OP;
    }
}