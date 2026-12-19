package mcbot.platform.api.aniruf.embodiment.domain;

import lombok.Data;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

/** Outcome of {@link mcbot.platform.api.aniruf.embodiment.AnirufEmbodiment#ensurePresent} and {@link
 * mcbot.platform.api.aniruf.embodiment.AnirufEmbodiment#respawn}. */
@Data
public class AnirufEmbodimentResult extends AnirufResult {
    @InfoParam(ParamTag.RESULT)
    private boolean success;
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private EntityRef body;
    /** Loader-neutral code when {@link #success} is {@code false}; {@code null} on success. */
    @InfoParam(ParamTag.FAILURE)
    private String failureCode;
    @InfoParam(ParamTag.DETAIL)
    private String message;

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.OUTCOME})
    public static AnirufEmbodimentResult ok(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef body) {
        var result = new AnirufEmbodimentResult();
        result.setSuccess(true);
        result.setBody(body);
        return result;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.PLAYER, MethodTag.OUTCOME})
    public static AnirufEmbodimentResult fail(@InfoParam(ParamTag.FAILURE) String failureCode,
            @InfoParam(ParamTag.DETAIL) String message) {
        var result = new AnirufEmbodimentResult();
        result.setSuccess(false);
        result.setFailureCode(failureCode);
        result.setMessage(message);
        return result;
    }
}