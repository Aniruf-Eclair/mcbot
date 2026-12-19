package mcbot.aniruf.perception.survey;

import java.util.List;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.backpack.AnirufBackpackQueries;
import mcbot.aniruf.equipment.AnirufEquipmentQueries;
import mcbot.aniruf.mainhand.AnirufMainHandQueries;
import mcbot.aniruf.offhand.AnirufOffhandQueries;
import mcbot.aniruf.perception.survey.domain.LoadoutView.Equipment;
import mcbot.aniruf.perception.survey.domain.LoadoutView.Inventory;
import mcbot.aniruf.perception.survey.domain.LoadoutView.Slot;
import mcbot.aniruf.perception.survey.domain.LoadoutView.Stack;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.status.StatusQuery;
import mcbot.aniruf.status.domain.StatusParam;
import mcbot.aniruf.status.domain.StatusResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufReadBackpackResult;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import mcbot.platform.api.aniruf.inventory.equipment.AnirufEquipmentAccess;
import mcbot.platform.api.aniruf.inventory.equipment.domain.AnirufReadEquipmentResult;
import mcbot.platform.api.aniruf.inventory.mainhand.AnirufMainHandAccess;
import mcbot.platform.api.aniruf.inventory.mainhand.domain.AnirufReadMainHandResult;
import mcbot.platform.api.aniruf.inventory.offhand.AnirufOffhandAccess;
import mcbot.platform.api.aniruf.inventory.offhand.domain.AnirufReadOffhandResult;

/** Bound body only. Each requested read goes through Aniruf and the shared tick cache. */
@RequiredArgsConstructor
public final class SelfSurvey {
    private final StatusQuery status;
    private final AnirufBackpackAccess backpack;
    private final AnirufMainHandAccess mainHand;
    private final AnirufOffhandAccess offhand;
    private final AnirufEquipmentAccess armor;

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.EFFECT, MethodTag.OBSERVATION})
    StatusResult status(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
        return status.read(frame, new StatusParam(true));
    }

    @InfoMethod({MethodTag.SELF, MethodTag.INVENTORY, MethodTag.OBSERVATION})
    Inventory inventory(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
        var items = frame.read(AnirufReadBackpackResult.class, backpack, 1,
                () -> AnirufBackpackQueries.read(backpack, frame.self()));
        var slots = items.getOccupiedSlots().stream()
                .map(slot -> new Slot(slot.getSlotIndex(), stack(slot.getStack()))).toList();
        return new Inventory(frame.tick(), items.getCapacity(), items.getSelectedHotbarIndex(), slots, List.of());
    }

    @InfoMethod({MethodTag.SELF, MethodTag.EQUIPMENT, MethodTag.OBSERVATION})
    Equipment equipment(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
        var main = frame.read(AnirufReadMainHandResult.class, mainHand, 1,
                () -> AnirufMainHandQueries.read(mainHand, frame.self()));
        var other = frame.read(AnirufReadOffhandResult.class, offhand, 1,
                () -> AnirufOffhandQueries.read(offhand, frame.self()));
        var worn = frame.read(AnirufReadEquipmentResult.class, armor, 1,
                () -> AnirufEquipmentQueries.read(armor, frame.self()));
        return new Equipment(frame.tick(), main.getHotbarSlotIndex(), stack(main.getStack()), stack(other.getStack()),
                stack(worn.getHead()), stack(worn.getChest()), stack(worn.getLegs()), stack(worn.getFeet()));
    }

    @InfoMethod({MethodTag.ITEM, MethodTag.OBSERVATION})
    private static Stack stack(@InfoParam(ParamTag.SUBJECT) AnirufItemStackView item) {
        return item == null ? null : new Stack(item.getItemId(), item.getCount(), item.getDurabilityRemaining());
    }
}
