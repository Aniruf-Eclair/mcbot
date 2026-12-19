package mcbot.aniruf.behavior.information;

import static mcbot.aniruf.behavior.move.enums.MoveOutcome.ARRIVED;
import static mcbot.common.information.enums.RelationKind.*;

import java.util.List;
import java.util.function.BiPredicate;
import mcbot.aniruf.behavior.move.WalkTargets;
import mcbot.aniruf.behavior.move.domain.MoveToParam;
import mcbot.aniruf.behavior.move.domain.WalkResult;
import mcbot.aniruf.behavior.move.enums.WalkDirection;
import mcbot.common.information.InfoRelationProvider;
import mcbot.common.information.domain.InfoRule;

/** Only relate the bound move request to evidence in its completed receipt. */
public final class MoveToRelations implements InfoRelationProvider<WalkResult> {
    @Override public Class<WalkResult> resultType() {
        return WalkResult.class;
    }

    @Override public List<InfoRule<WalkResult>> rules() {
        BiPredicate<List<?>, WalkResult> valid = (args, result) -> WalkTargets.valid(new MoveToParam(
                (Double) args.get(0), (Double) args.get(1), (Double) args.get(2), (Boolean) args.get(3),
                (Double) args.get(4), (WalkDirection) args.get(5), (Double) args.get(6), (String) args.get(7)));
        BiPredicate<List<?>, WalkResult> arrived = valid.and((args, result) ->
                result.isSuccess() && result.getOutcome() == ARRIVED);
        // Only a directional request echoes its distance. An echo alone cannot establish arrival.
        BiPredicate<List<?>, WalkResult> echoed = (args, result) ->
                args.get(6) != null && args.get(6).equals(result.getRequestedDistance());
        BiPredicate<List<?>, WalkResult> directed = arrived.and(echoed);
        // A reference constrains a nearby landing point. Its own position can differ from the selected target.
        BiPredicate<List<?>, WalkResult> selected = valid.and((args, result) ->
                result.isSuccess() && (Boolean.TRUE.equals(args.get(3)) || args.get(7) != null));
        return List.of(
                new InfoRule<>(0, MEASURED_BY, "finalFeet", arrived, "x"),
                new InfoRule<>(1, MEASURED_BY, "finalFeet", arrived, "y"),
                new InfoRule<>(2, MEASURED_BY, "finalFeet", arrived, "z"),
                new InfoRule<>(3, SELECTS, "selectedTarget", selected, "explore"),
                new InfoRule<>(4, CONSTRAINS, "selectedTarget", selected, "radius"),
                new InfoRule<>(5, CONSTRAINS, "selectedTarget", selected, "direction"),
                new InfoRule<>(5, MEASURED_BY, "finalFeet", directed, "direction"),
                new InfoRule<>(6, MEASURED_BY, "finalFeet", directed, "distance"),
                new InfoRule<>(6, APPLIES, "requestedDistance", valid.and(echoed), "distance"),
                new InfoRule<>(7, CONSTRAINS, "selectedTarget", selected, "referenceId"));
    }
}
