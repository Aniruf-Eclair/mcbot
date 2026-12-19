package mcbot.platform.api.aniruf.activity;

import java.util.Optional;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import mcbot.platform.api.aniruf.activity.domain.AnirufActivityStateResult;

public final class AnirufActivityReaders {

    private static final AnirufActivityReader NONE = requestId -> Optional.empty();

    private AnirufActivityReaders() {}

    @InfoMethod({MethodTag.SELF, MethodTag.INTERACTION, MethodTag.STATE})
    public static AnirufActivityReader none() {
        return NONE;
    }
}