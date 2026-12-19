package mcbot.common.information.domain;

import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.information.enums.RelationKind;

/** Directed relation within one method. Describes endpoints without retaining any call values. */
@Data
@RequiredArgsConstructor
@AllArgsConstructor
@Setter(AccessLevel.NONE)
public final class InfoRelation implements BasicResult {
    private final Integer inputIndex;
    private final String inputName;
    private final List<ParamTag> inputTags;
    private final RelationKind kind;
    private final String outputPath;
    /** Tags of the enclosing fields in root-to-leaf order, excluding the endpoint itself. */
    private final List<List<ParamTag>> outputParents;
    private final List<ParamTag> outputTags;
    /** Static endpoint topics only. Method-wide topics and actual enum values are separate. */
    private List<MethodTag> inputTopics = List.of();
    private List<MethodTag> outputTopics = List.of();
}
