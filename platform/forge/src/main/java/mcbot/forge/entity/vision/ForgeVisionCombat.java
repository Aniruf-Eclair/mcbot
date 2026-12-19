package mcbot.forge.entity.vision;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.domain.VisionCombat;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

/** Already resolved, selected contacts only. Do not materialize item NBT or run extra raycasts. */
final class ForgeVisionCombat {
    private ForgeVisionCombat() {}

    @InfoMethod({MethodTag.COMBAT, MethodTag.OBSERVATION, MethodTag.EQUIPMENT, MethodTag.EFFECT})
    static VisionCombat read(@InfoParam(ParamTag.SUBJECT) LivingEntity entity,
            @InfoParam(ParamTag.TARGET) LivingEntity observer) {
        var facts = new VisionCombat();
        facts.setDefense(defense(entity));
        facts.setAttackDamage(attribute(entity, Attributes.ATTACK_DAMAGE));
        facts.setAttackSpeed(attribute(entity, Attributes.ATTACK_SPEED));
        facts.setMovementSpeed(attribute(entity, Attributes.MOVEMENT_SPEED));
        facts.setSwinging(entity.swinging);
        facts.setUsingItem(entity.isUsingItem());
        facts.setRangedCapable(entity instanceof RangedAttackMob);
        if (entity instanceof NeutralMob neutral) facts.setAngryAtObserver(neutral.isAngryAt(observer));
        if (entity instanceof Mob mob && facts.getAttackDamage() != null) {
            facts.setMeleeReach(Math.sqrt(mob.getMeleeAttackRangeSqr(observer)));
            facts.setMeleeDistance(Math.sqrt(mob.getPerceivedTargetDistanceSquareForMeleeAttack(observer)));
        } else if (entity instanceof Player player) {
            facts.setMeleeReach(player.getEntityReach());
            facts.setMeleeDistance(Math.sqrt(observer.getBoundingBox().distanceToSqr(player.getEyePosition())));
            facts.setAttackStrength((double) player.getAttackStrengthScale(0));
        }
        // Native melee enchantments are separate from the final attribute. No second equipment sum.
        if (facts.getMeleeReach() != null && entity.getMainHandItem().isEnchanted()) {
            facts.setEnchantmentBonus((double) EnchantmentHelper.getDamageBonus(
                    entity.getMainHandItem(), observer.getMobType()));
        }
        return facts;
    }

    @InfoMethod({MethodTag.COMBAT, MethodTag.OBSERVATION, MethodTag.VITAL, MethodTag.EFFECT})
    static VisionCombat.Defense defense(@InfoParam(ParamTag.SUBJECT) LivingEntity entity) {
        var resistance = entity.getEffect(MobEffects.DAMAGE_RESISTANCE);
        return new VisionCombat.Defense((double) entity.getHealth(), (double) entity.getMaxHealth(),
                (double) entity.getAbsorptionAmount(), attribute(entity, Attributes.ARMOR),
                resistance == null ? 0 : resistance.getAmplifier() + 1,
                entity.isBlocking(), entity.isOnFire(), entity.isFullyFrozen());
    }

    @InfoMethod({MethodTag.COMBAT, MethodTag.OBSERVATION})
    private static Double attribute(@InfoParam(ParamTag.SUBJECT) LivingEntity entity,
            @InfoParam(ParamTag.CATEGORY) Attribute key) {
        return entity.getAttributes().hasAttribute(key) ? entity.getAttributeValue(key) : null;
    }
}
