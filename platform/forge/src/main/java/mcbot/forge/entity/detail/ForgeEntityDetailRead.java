package mcbot.forge.entity.detail;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.forge.aniruf.inventory.ForgeAnirufItemStacks;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.aniruf.inventory.domain.AnirufItemStackView;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.detail.domain.EntityEffectView;
import mcbot.platform.api.entity.detail.domain.EntityEquipmentView;
import mcbot.platform.api.entity.detail.domain.EntityGeometryView;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

public final class ForgeEntityDetailRead implements EntityDetailRead {
    private final Supplier<MinecraftServer> server;

    public ForgeEntityDetailRead(Supplier<MinecraftServer> server) {
        this.server = server;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    private Entity require(@InfoParam(ParamTag.REFERENCE) EntityRef ref) {
        return ForgeEntityRefs.resolve(server.get(), ref)
                .orElseThrow(() -> ForgeException.invalidState("Entity not found: " + ref.uuid()));
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    @Override
    public EntityGeometryView geometry(@InfoParam(ParamTag.REFERENCE) EntityRef ref) {
        var entity = require(ref);
        return geometryView(entity.getPose(), entity.getBbWidth(), entity.getBbHeight(),
                entity.getEyeHeight(), entity.getBoundingBox());
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    static EntityGeometryView geometryView(
            @InfoParam(ParamTag.STATUS) Pose pose,
            @InfoParam(ParamTag.DISTANCE) float width,
            @InfoParam(ParamTag.DISTANCE) float height,
            @InfoParam(ParamTag.RANGE) float eyeHeight,
            @InfoParam(ParamTag.AREA) AABB box) {
        return new EntityGeometryView(pose.name().toLowerCase(Locale.ROOT), width, height, eyeHeight,
                new Box3d(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ));
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.EFFECT, MethodTag.OBSERVATION})
    @Override
    public Optional<List<EntityEffectView>> effects(@InfoParam(ParamTag.REFERENCE) EntityRef ref) {
        return effectViews(require(ref) instanceof LivingEntity living ? living.getActiveEffects() : null);
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    static Optional<List<EntityEffectView>> effectViews(
            @InfoParam(ParamTag.STATUS) Collection<MobEffectInstance> active) {
        if (active == null) return Optional.empty();
        return Optional.of(active.stream().map(ForgeEntityDetailRead::effect)
                .sorted(Comparator.comparing(EntityEffectView::getEffectId))
                .toList());
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    private static EntityEffectView effect(MobEffectInstance effect) {
        var id = BuiltInRegistries.MOB_EFFECT.getKey(effect.getEffect());
        if (id == null) throw ForgeException.invalidState("Unregistered active effect");
        return new EntityEffectView(id.toString(), effect.getAmplifier(), effect.getDuration(),
                effect.isAmbient(), effect.isVisible(), effect.showIcon());
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.EQUIPMENT, MethodTag.OBSERVATION})
    @Override
    public Optional<EntityEquipmentView> equipment(@InfoParam(ParamTag.REFERENCE) EntityRef ref) {
        return equipmentView(require(ref) instanceof LivingEntity living ? living::getItemBySlot : null);
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    static Optional<EntityEquipmentView> equipmentView(Function<EquipmentSlot, ItemStack> slots) {
        if (slots == null) return Optional.empty();
        return Optional.of(new EntityEquipmentView(
                ForgeAnirufItemStacks.toView(slots.apply(EquipmentSlot.MAINHAND)),
                ForgeAnirufItemStacks.toView(slots.apply(EquipmentSlot.OFFHAND)),
                ForgeAnirufItemStacks.toView(slots.apply(EquipmentSlot.HEAD)),
                ForgeAnirufItemStacks.toView(slots.apply(EquipmentSlot.CHEST)),
                ForgeAnirufItemStacks.toView(slots.apply(EquipmentSlot.LEGS)),
                ForgeAnirufItemStacks.toView(slots.apply(EquipmentSlot.FEET))));
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.ITEM, MethodTag.OBSERVATION})
    @Override
    public Optional<AnirufItemStackView> droppedItem(@InfoParam(ParamTag.REFERENCE) EntityRef ref) {
        return droppedItemView(require(ref) instanceof ItemEntity dropped ? dropped.getItem() : null);
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    static Optional<AnirufItemStackView> droppedItemView(@InfoParam(ParamTag.SUBJECT) ItemStack stack) {
        return Optional.ofNullable(ForgeAnirufItemStacks.toView(stack));
    }
}
