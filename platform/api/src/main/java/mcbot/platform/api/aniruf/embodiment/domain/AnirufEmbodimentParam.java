package mcbot.platform.api.aniruf.embodiment.domain;

import java.util.UUID;
import lombok.Data;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentIdentity;

/** Input for {@link mcbot.platform.api.aniruf.embodiment.AnirufEmbodiment#ensurePresent}. */
@Data
public class AnirufEmbodimentParam extends AnirufParam {
    /** {@code null} = {@code minecraft:overworld}. */
    @InfoParam(ParamTag.DIMENSION)
    private String dimensionKey;

    @InfoParam(ParamTag.IDENTITY)
    private UUID profileUuid;
    @InfoParam(ParamTag.NAME)
    private String profileName;

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    public static AnirufEmbodimentParam defaults() {
        var param = new AnirufEmbodimentParam();
        param.setProfileUuid(AnirufEmbodimentIdentity.EMBODIMENT_UUID);
        param.setProfileName(AnirufEmbodimentIdentity.EMBODIMENT_PROFILE_NAME);
        return param;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    public String effectiveDimensionKey() {
        return dimensionKey != null ? dimensionKey : "minecraft:overworld";
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    public UUID effectiveProfileUuid() {
        return profileUuid != null ? profileUuid : AnirufEmbodimentIdentity.EMBODIMENT_UUID;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.STATE})
    public String effectiveProfileName() {
        return profileName != null ? profileName : AnirufEmbodimentIdentity.EMBODIMENT_PROFILE_NAME;
    }
}