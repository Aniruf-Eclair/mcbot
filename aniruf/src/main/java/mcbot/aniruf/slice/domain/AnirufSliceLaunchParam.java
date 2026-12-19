package mcbot.aniruf.slice.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/**
 * Metadata for launching a frozen {@link mcbot.platform.api.aniruf.slice.AnirufSlicePlan} on a session.
 * The timeline body itself stays a platform {@code AnirufSlicePlan}; this type is for labels and attention.
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class AnirufSliceLaunchParam extends AnirufParam {
    /** Optional stable id or note for the frozen plan (not a substitute for the plan object). */
    @InfoParam(ParamTag.NAME)
    private String planLabel;
}