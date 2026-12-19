package mcbot.platform.console.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Plain-text message for console log / warn / error broadcast. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ConsoleMessageParam implements BasicParam {
    @InfoParam(ParamTag.DETAIL)
    @NonNull String message;
}