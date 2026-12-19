package mcbot.forge.aniruf.status;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.UUID;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.status.AnirufStatusRead;
import mcbot.platform.api.aniruf.status.domain.AnirufStatusResult;
import mcbot.platform.api.entity.EntityRef;
import net.minecraft.world.food.FoodData;
import org.junit.Test;

public class ForgeAnirufStatusReadTest {
    @Test
    public void copiesNativeNutritionWithoutMenuScalingOrLiveReferences() {
        var food = new FoodData();
        food.setFoodLevel(13);
        food.setSaturation(4.0625f);
        var snapshot = new AnirufStatusResult();
        ForgeAnirufStatusRead.copyFood(food, snapshot);

        food.setFoodLevel(0);
        food.setSaturation(0);
        assertEquals(Integer.valueOf(13), snapshot.getFoodLevel());
        assertEquals(4.0625f, snapshot.getSaturationLevel(), 0f);
    }

    @Test
    public void rejectsReadsWithoutServerBeforeQueryingSession() {
        var self = new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));
        AnirufStatusRead status = new ForgeAnirufStatusRead(() -> null, null);
        var failure = assertThrows(ForgeException.class, () -> status.read(self));
        assertEquals(ForgeException.INVALID_STATE, failure.getCode());
    }
}
