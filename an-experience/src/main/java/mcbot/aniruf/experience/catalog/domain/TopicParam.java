package mcbot.aniruf.experience.catalog.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class TopicParam extends AnirufParam {
    @InfoParam(ParamTag.NAME)
    private String topic;
}