package mcbot.platform.console.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Single console command string (leading {@code /} is optional). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ConsoleCommandParam implements BasicParam {
    @InfoParam(ParamTag.DETAIL)
    @NonNull String command;
}