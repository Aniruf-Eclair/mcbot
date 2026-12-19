package mcbot.aniruf.perception.information;

import static mcbot.aniruf.perception.survey.enums.PerceptionSection.*;
import static mcbot.common.information.enums.RelationKind.*;

import java.util.Collections;
import java.util.List;
import java.util.function.BiPredicate;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;
import mcbot.common.information.InfoRelationProvider;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.domain.InfoRule;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Relations describe the arguments bound at the tool boundary, including any earlier MCP corrections. */
public final class PerceptionRelations implements InfoRelationProvider<PerceptionResult> {
    @Override public Class<PerceptionResult> resultType() {
        return PerceptionResult.class;
    }

    @Override public List<InfoRule<PerceptionResult>> rules() {
        BiPredicate<List<?>, PerceptionResult> radius = (args, result) ->
                result.getApplied() != null && args.get(1).equals(result.getApplied().getRadius());
        BiPredicate<List<?>, PerceptionResult> direction = (args, result) ->
                includes(result, visible) && args.get(2) == result.getApplied().getDirection();
        BiPredicate<List<?>, PerceptionResult> coordinates = (args, result) -> {
            var applied = result.getApplied();
            return includes(result, block)
                    && applied.getX() != null && applied.getX().equals(args.get(3))
                    && applied.getY() != null && applied.getY().equals(args.get(4))
                    && applied.getZ() != null && applied.getZ().equals(args.get(5));
        };
        return List.of(
                new InfoRule<>(0, APPLIES, "applied.sections", (args, result) ->
                        !Collections.disjoint((List<?>) args.get(0), result.getApplied().getSections()), "sections"),
                selects(PerceptionSection.recent, "recent"),
                selects(PerceptionSection.drops, "drops"), selects(PerceptionSection.groups, "groups"),
                selects(PerceptionSection.threats, "threats"),
                new InfoRule<>(1, CONSTRAINS, "block.visibility", radius.and((a, r) -> includes(r, block)), "radius"),
                new InfoRule<>(1, CONSTRAINS, "block.faces", radius.and((a, r) -> includes(r, block)), "radius"),
                new InfoRule<>(1, CONSTRAINS, "drops", radius.and((a, r) -> includes(r, PerceptionSection.drops)), "radius"),
                new InfoRule<>(1, CONSTRAINS, "groups", radius.and((a, r) -> includes(r, PerceptionSection.groups)), "radius"),
                new InfoRule<>(1, CONSTRAINS, "threats", radius.and((a, r) -> includes(r, PerceptionSection.threats)), "radius"),
                new InfoRule<>(2, CONSTRAINS, "threats", direction.and((a, r) -> includes(r, PerceptionSection.threats)), "direction"),
                selects(PerceptionSection.inventory, "inventory"), selects(PerceptionSection.equipment, "equipment"),
                selects(PerceptionSection.events, "events"), selects(PerceptionSection.climate, "climate"),
                selects(PerceptionSection.environment, "environment"),
                new InfoRule<>(1, CONSTRAINS, "environment",
                        radius.and((a, r) -> includes(r, PerceptionSection.environment)), "radius"),
                new InfoRule<>(0, SELECTS, "senses", (a, r) -> r.getSenses() != null
                        && (includes(r, visible) && ((List<?>) a.get(0)).contains(visible)
                        || includes(r, nearby) && ((List<?>) a.get(0)).contains(nearby)), "sections"),
                new InfoRule<>(1, CONSTRAINS, "senses", radius.and((a, r) -> r.getSenses() != null), "radius"),
                new InfoRule<>(2, CONSTRAINS, "senses", direction.and((a, r) -> r.getSenses() != null), "direction"),
                selects(body, "body"), selects(nearby, "nearby"), selects(block, "block"),
                selects(visible, "visibleEntities"), selects(visible, "visibleBlocks"), selects(visible, "surroundings"),
                new InfoRule<>(1, APPLIES, "applied.radius", radius, "radius"),
                new InfoRule<>(1, CONSTRAINS, "nearby", radius.and((a, r) -> includes(r, nearby)), "radius"),
                new InfoRule<>(1, CONSTRAINS, "visibleEntities", radius.and((a, r) -> includes(r, visible)), "radius"),
                new InfoRule<>(1, CONSTRAINS, "visibleBlocks", radius.and((a, r) -> includes(r, visible)), "radius"),
                new InfoRule<>(1, CONSTRAINS, "surroundings", radius.and((a, r) -> includes(r, visible)), "radius"),
                new InfoRule<>(2, APPLIES, "applied.direction", direction, "direction"),
                new InfoRule<>(2, CONSTRAINS, "visibleEntities", direction, "direction"),
                new InfoRule<>(2, CONSTRAINS, "visibleBlocks", direction, "direction"),
                new InfoRule<>(2, CONSTRAINS, "surroundings", direction, "direction"),
                new InfoRule<>(3, APPLIES, "applied.x", coordinates, "x"),
                new InfoRule<>(4, APPLIES, "applied.y", coordinates, "y"),
                new InfoRule<>(5, APPLIES, "applied.z", coordinates, "z"),
                new InfoRule<>(3, TARGETS, "block", coordinates, "x"),
                new InfoRule<>(4, TARGETS, "block", coordinates, "y"),
                new InfoRule<>(5, TARGETS, "block", coordinates, "z"));
    }

    /** The same call supplies both the requested target and the measured orientation.
     * Seeing any particular target requires separate evidence from the survey. */
    public static final class Look implements InfoRelationProvider<PerceptionResult> {
        @Override public Class<PerceptionResult> resultType() { return PerceptionResult.class; }

        @Override public List<InfoRule<PerceptionResult>> rules() {
            return List.of(new InfoRule<>(6, MEASURED_BY, "lookAt", (a, r) -> true, "lookAt"),
                    new InfoRule<>(6, CONSTRAINS, "surroundings",
                            (a, r) -> r.getLookAt() != null && includes(r, visible), "lookAt"));
        }
    }

    // Unrequested lists and completed observations with no matches are both serialized as [].
    private static InfoRule<PerceptionResult> selects(PerceptionSection section, String path) {
        return new InfoRule<>(0, SELECTS, path, (args, result) ->
                includes(result, section) && ((List<?>) args.get(0)).contains(section), "sections");
    }

    @InfoMethod(MethodTag.ASSESSMENT)
    private static boolean includes(@InfoParam(ParamTag.RESULT) PerceptionResult result,
                                    @InfoParam(ParamTag.CATEGORY) PerceptionSection section) {
        var applied = result.getApplied();
        return applied != null && applied.getSections() != null && applied.getSections().contains(section);
    }
}
