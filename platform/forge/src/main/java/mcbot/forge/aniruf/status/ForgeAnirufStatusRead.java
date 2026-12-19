package mcbot.forge.aniruf.status;

import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.aniruf.ForgeAnirufBoundPlayers;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.status.AnirufStatusRead;
import mcbot.platform.api.aniruf.status.domain.AnirufStatusResult;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.food.FoodData;

@RequiredArgsConstructor
public final class ForgeAnirufStatusRead implements AnirufStatusRead {
    private final Supplier<MinecraftServer> server;
    private final AnirufSession session;

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    @Override
    public AnirufStatusResult read(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        var body = ForgeAnirufBoundPlayers.requireBound(server, session, self);
        var result = new AnirufStatusResult();
        result.setHealth(body.getHealth());
        result.setMaxHealth(body.getMaxHealth());
        result.setAirSupply(body.getAirSupply());
        result.setMaxAirSupply(body.getMaxAirSupply());
        result.setArmorValue(body.getArmorValue());
        copyFood(body.getFoodData(), result);
        return result;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    static void copyFood(@InfoParam(ParamTag.HUNGER) FoodData food,
            @InfoParam(ParamTag.RESULT) AnirufStatusResult result) {
        result.setFoodLevel(food.getFoodLevel());
        result.setSaturationLevel(food.getSaturationLevel());
    }
}
