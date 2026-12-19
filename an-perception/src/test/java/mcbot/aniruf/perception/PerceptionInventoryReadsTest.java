package mcbot.aniruf.perception;

import static org.junit.Assert.*;

import mcbot.aniruf.perception.survey.enums.PerceptionSection;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import mcbot.aniruf.perception.common.PerceptionQueries;
import mcbot.aniruf.perception.mcp.PerceptionMcpController;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.aniruf.perception.survey.SelfSurvey;
import mcbot.aniruf.status.StatusQuery;
import mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess;
import mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufReadBackpackResult;
import mcbot.platform.api.aniruf.inventory.equipment.AnirufEquipmentAccess;
import mcbot.platform.api.aniruf.inventory.equipment.domain.AnirufReadEquipmentResult;
import mcbot.platform.api.aniruf.inventory.mainhand.AnirufMainHandAccess;
import mcbot.platform.api.aniruf.inventory.mainhand.domain.AnirufReadMainHandResult;
import mcbot.platform.api.aniruf.inventory.offhand.AnirufOffhandAccess;
import mcbot.platform.api.aniruf.inventory.offhand.domain.AnirufReadOffhandResult;
import mcbot.platform.api.aniruf.status.AnirufStatusRead;
import mcbot.platform.api.aniruf.status.domain.AnirufStatusResult;
import org.junit.Test;

public class PerceptionInventoryReadsTest extends ObservationFixture {
    private final AtomicInteger backpackReads = new AtomicInteger();
    private final PerceptionQueries loadoutQueries = new PerceptionQueries(posture, vision, this::query, entities, this,
            this::inspect, null, null, null, new SelfSurvey(statusQuery(), backpackAccess(), mainHand(), offHand(), armor()));
    private final PerceptionMcpController tools = new PerceptionMcpController(queue, loadoutQueries,
            new SceneReferenceResolver());

    @Test public void visibleOnlyPerformsZeroInventoryReads() {
        var future = tools.perception(List.of(PerceptionSection.visible), 12d, null, null, null, null);
        for (long tick = 1; !future.isDone() && tick < 10; tick++) queue.tick(tick);
        assertTrue(future.isDone());
        assertNotNull(future.getNow(null));
        assertEquals(0, backpackReads.get());
    }

    @Test public void inventorySectionReadsBackpackOnce() {
        var future = tools.perception(List.of(PerceptionSection.visible, PerceptionSection.inventory),
                12d, null, null, null, null);
        for (long tick = 1; !future.isDone() && tick < 12; tick++) queue.tick(tick);
        assertTrue(future.isDone());
        assertNotNull(future.getNow(null));
        assertEquals(1, backpackReads.get());
    }

    private StatusQuery statusQuery() {
        AnirufStatusRead status = ref -> {
            var state = new AnirufStatusResult();
            state.setHealth(20f);
            state.setMaxHealth(20f);
            state.setFoodLevel(20);
            state.setSaturationLevel(5f);
            state.setAirSupply(300);
            state.setMaxAirSupply(300);
            state.setArmorValue(0);
            return state;
        };
        return new StatusQuery(status, this);
    }

    private AnirufBackpackAccess backpackAccess() {
        return new AnirufBackpackAccess() {
            @Override public AnirufReadBackpackResult readBackpack(
                    mcbot.platform.api.aniruf.AnirufRef self) {
                backpackReads.incrementAndGet();
                var empty = new AnirufReadBackpackResult();
                empty.setCapacity(36);
                return empty;
            }

            @Override public mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufSelectHotbarResult selectHotbarSlot(
                    mcbot.platform.api.aniruf.AnirufRef self,
                    mcbot.platform.api.aniruf.inventory.backpack.domain.AnirufSelectHotbarParam param) {
                throw new AssertionError();
            }
        };
    }

    private AnirufMainHandAccess mainHand() { return ref -> new AnirufReadMainHandResult(); }
    private AnirufOffhandAccess offHand() { return ref -> new AnirufReadOffhandResult(); }
    private AnirufEquipmentAccess armor() { return ref -> new AnirufReadEquipmentResult(); }
}