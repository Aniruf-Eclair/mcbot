package mcbot.platform.api.world.entities.domain;

import mcbot.common.domain.VecCoords;
import org.junit.Test;

public class WorldEntitiesQueryValidationTest {
    @Test
    public void acceptsValidBox() {
        WorldEntitiesQueryParam param = new WorldEntitiesQueryParam();
        param.setDimensionKey("minecraft:overworld");
        param.setMin(VecCoords.of(0, 0, 0));
        param.setMax(VecCoords.of(1, 1, 1));
        param.setLimit(10);
        WorldEntitiesQueryValidation.validate(param);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsInvertedAxis() {
        WorldEntitiesQueryParam param = new WorldEntitiesQueryParam();
        param.setDimensionKey("minecraft:overworld");
        param.setMin(VecCoords.of(2, 0, 0));
        param.setMax(VecCoords.of(1, 1, 1));
        WorldEntitiesQueryValidation.validate(param);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNegativeLimit() {
        WorldEntitiesQueryParam param = new WorldEntitiesQueryParam();
        param.setDimensionKey("minecraft:overworld");
        param.setMin(VecCoords.of(0, 0, 0));
        param.setMax(VecCoords.of(1, 1, 1));
        param.setLimit(-1);
        WorldEntitiesQueryValidation.validate(param);
    }
}