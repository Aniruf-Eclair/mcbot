package mcbot.platform.api.aniruf.slice;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.driver.AnirufTickSink;

/**
 * One slice timeline contributor at a given <strong>local slice tick</strong> (0-based, relative to when
 * the slice driver is adopted).
 */
@FunctionalInterface
public interface AnirufSliceCell {

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    void contribute(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self, int sliceTick, AnirufTickSink sink);
}