package mcbot.aniruf.motion.scheduler.domain;

import java.util.function.Consumer;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.basic.BasicParam;
import mcbot.aniruf.motion.exception.MotionException;
import mcbot.aniruf.motion.scheduler.ActionLane;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.driver.AnirufTickSink;

/** An owner's action for one arbitration tick. Only the winning offer writes to the frame. */
@Value
@Accessors(fluent = true)
public class ActionOffer implements BasicParam {
    @InfoParam(ParamTag.OWNER)
    long owner;
    @InfoParam(ParamTag.CATEGORY)
    ActionLane lane;
    @InfoParam(ParamTag.PRIORITY)
    int effectivePriority;
    Consumer<AnirufTickSink> sink;

    /**
     * The sink writes only the offered lanes (including reservations in submitTogether). An ATTACK offer writes either
     * block break or entity attack. Movement and look sinks use {@code MotionActuation}.
     */
    public ActionOffer(
            @InfoParam(ParamTag.OWNER) long owner,
            @InfoParam(ParamTag.CATEGORY) ActionLane lane,
            @InfoParam(ParamTag.PRIORITY) int effectivePriority, Consumer<AnirufTickSink> sink) {
        this.owner = owner;
        this.lane = MotionException.required(lane, "lane");
        this.effectivePriority = effectivePriority;
        this.sink = MotionException.required(sink, "sink");
    }
}