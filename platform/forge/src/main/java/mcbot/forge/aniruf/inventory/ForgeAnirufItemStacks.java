package mcbot.forge.aniruf.inventory;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

public final class ForgeAnirufItemStacks {
    private ForgeAnirufItemStacks() {}

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    public static AnirufItemStackView toView(@InfoParam(ParamTag.SUBJECT) ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        AnirufItemStackView view = new AnirufItemStackView();
        view.setItemId(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        view.setCount(stack.getCount());
        view.setTagged(stack.hasTag());
        if (stack.getMaxDamage() > 0) {
            view.setDurabilityRemaining(stack.getMaxDamage() - stack.getDamageValue());
        }
        return view;
    }
}