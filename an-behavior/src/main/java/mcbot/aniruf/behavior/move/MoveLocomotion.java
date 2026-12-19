package mcbot.aniruf.behavior.move;

import mcbot.aniruf.posture.PostureBody;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.status.domain.AnirufStatusResult;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.detail.EntityDetailRead;

/** Sprint eligibility for route execution when a live status port is not wired in. */
final class MoveLocomotion {
    private MoveLocomotion() {}

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    static boolean canSprint(
            EntityDetailRead details,
            @InfoParam(ParamTag.SUBJECT) EntitySnapshot body) {
        if (details == null || body == null) {
            return false;
        }
        var status = new AnirufStatusResult();
        status.setFoodLevel(PostureBody.SPRINT_MIN_FOOD + 1);
        return PostureBody.canSprint(body, status, details);
    }
}