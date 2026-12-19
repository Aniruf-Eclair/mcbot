package mcbot.aniruf.experience.catalog.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import mcbot.common.aniruf.AnirufResult;
import mcbot.aniruf.experience.catalog.enums.TopicStatus;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class TopicResult extends AnirufResult {
    @InfoParam(ParamTag.STATUS)
    private TopicStatus status;
    @InfoParam(ParamTag.NAME)
    private String topic;
    @InfoParam(ParamTag.DETAIL)
    private String text;
}