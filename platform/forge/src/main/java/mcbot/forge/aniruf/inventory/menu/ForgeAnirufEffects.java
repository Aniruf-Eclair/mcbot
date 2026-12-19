package mcbot.forge.aniruf.inventory.menu;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

/** Detached display values for one open menu. Do not tick effects against either player. */
final class ForgeAnirufEffects {
    private final int container;
    @InfoParam(ParamTag.SUBJECT)
    private final int companion;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final long sampledAt;
    @InfoParam(ParamTag.COLLECTION)
    private final List<MobEffectInstance> effects;

    ForgeAnirufEffects(int container,
            @InfoParam(ParamTag.SUBJECT) int companion,
            @InfoParam(ParamTag.SAMPLE_TICK) long sampledAt,
            @InfoParam(ParamTag.STATUS) Collection<MobEffectInstance> active) {
        this.container = container;
        this.companion = companion;
        this.sampledAt = sampledAt;
        this.effects = active.stream().map(MobEffectInstance::new).toList();
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    boolean matchesMenu(int container, @InfoParam(ParamTag.SUBJECT) int companion) {
        return this.container == container && this.companion == companion;
    }

    /** A normal countdown leaves the expiry time unchanged, so no packet is needed. */
    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    boolean matches(@InfoParam(ParamTag.STATUS) Map<MobEffect, MobEffectInstance> active, long now) {
        if (active.size() != effects.size()) return false;
        for (var before : effects) {
            var current = active.get(before.getEffect());
            if (current == null || current.getAmplifier() != before.getAmplifier()
                    || current.isAmbient() != before.isAmbient() || current.isVisible() != before.isVisible()
                    || current.showIcon() != before.showIcon() || remaining(before, now) != current.getDuration()
                    || current.isInfiniteDuration() != before.isInfiniteDuration()) return false;
        }
        return true;
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.PROGRESS})
    private int remaining(MobEffectInstance effect, long now) {
        if (effect.isInfiniteDuration()) return MobEffectInstance.INFINITE_DURATION;
        return (int) Math.max(0, effect.getDuration() - Math.max(0, now - sampledAt));
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    List<MobEffectInstance> at(long now) {
        if (effects.isEmpty()) return List.of();
        var visible = new ArrayList<MobEffectInstance>(effects.size());
        for (var effect : effects) {
            int duration = remaining(effect, now);
            if (duration != 0) {
                visible.add(new MobEffectInstance(effect.getEffect(), duration, effect.getAmplifier(),
                        effect.isAmbient(), effect.isVisible(), effect.showIcon()));
            }
        }
        return List.copyOf(visible);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.EFFECT, MethodTag.OBSERVATION})
    void write(FriendlyByteBuf buf) {
        buf.writeVarInt(container).writeVarInt(companion).writeVarLong(sampledAt);
        buf.writeCollection(effects, (out, effect) -> {
            out.writeId(BuiltInRegistries.MOB_EFFECT, effect.getEffect());
            out.writeVarInt(effect.getDuration()).writeVarInt(effect.getAmplifier());
            out.writeBoolean(effect.isAmbient()).writeBoolean(effect.isVisible()).writeBoolean(effect.showIcon());
        });
    }

    ForgeAnirufEffects(FriendlyByteBuf buf) {
        container = buf.readVarInt();
        companion = buf.readVarInt();
        sampledAt = buf.readVarLong();
        var registry = BuiltInRegistries.MOB_EFFECT;
        effects = buf.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, registry.size()), in ->
                new MobEffectInstance(registry.byIdOrThrow(in.readVarInt()), in.readVarInt(), in.readVarInt(),
                        in.readBoolean(), in.readBoolean(), in.readBoolean()));
    }
}
