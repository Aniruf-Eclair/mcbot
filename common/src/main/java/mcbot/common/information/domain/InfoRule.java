package mcbot.common.information.domain;

import java.util.List;
import java.util.function.BiPredicate;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.enums.RelationKind;

/** One rule over a bound argument and a completed result. Conditions must be pure and thread-safe. */
@Data
@RequiredArgsConstructor
@AllArgsConstructor
public final class InfoRule<R> implements BasicParam {
    /** Zero-based index in the declared Java signature. */
    private final Integer inputIndex;
    private final RelationKind kind;
    /** Dot-separated Java fields, or an empty string for a value tagged with @InfoReturn. */
    private final String outputPath;
    /** Receives a read-only list of this call's arguments (including nulls) and its result. */
    private final BiPredicate<List<?>, R> condition;
    /** Optional guard against parameter reordering, requires compilation with -parameters. */
    @Setter(AccessLevel.NONE)
    private String expectedInputName;
}
