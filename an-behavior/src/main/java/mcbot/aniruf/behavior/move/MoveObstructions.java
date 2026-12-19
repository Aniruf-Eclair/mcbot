package mcbot.aniruf.behavior.move;

import static mcbot.aniruf.behavior.move.enums.MoveStopReason.BLOCK_CLEARANCE;
import static mcbot.aniruf.behavior.move.enums.MoveStopReason.ENTITY_CLEARANCE;
import static mcbot.aniruf.behavior.move.enums.MoveStopReason.HAZARD;
import static mcbot.aniruf.behavior.move.enums.MoveStopReason.NO_SUPPORT;
import static mcbot.aniruf.behavior.move.enums.MoveStopReason.UNKNOWN_TERRAIN;

import mcbot.aniruf.behavior.move.enums.MoveStopReason;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Maps navigation {@link Obstruction} values to behavior stop reasons. */
final class MoveObstructions {
    private MoveObstructions() {}

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    static MoveStopReason toStopReason(@InfoParam(ParamTag.OBSTRUCTION) Obstruction obstruction) {
        if (obstruction == null) {
            return null;
        }
        return switch (obstruction) {
            case BLOCK_CLEARANCE -> BLOCK_CLEARANCE;
            case ENTITY_CLEARANCE -> ENTITY_CLEARANCE;
            case HAZARD -> HAZARD;
            case UNSUPPORTED -> NO_SUPPORT;
            case UNKNOWN -> UNKNOWN_TERRAIN;
            default -> UNKNOWN_TERRAIN;
        };
    }
}