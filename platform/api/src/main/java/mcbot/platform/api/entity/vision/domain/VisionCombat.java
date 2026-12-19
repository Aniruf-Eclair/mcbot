package mcbot.platform.api.entity.vision.domain;

import lombok.Data;
import mcbot.common.information.annotation.InfoEntity;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Native combat facts for a central living contact. Null means unavailable. Never a verdict. */
@Data
@InfoEntity({MethodTag.COMBAT, MethodTag.OBSERVATION})
public final class VisionCombat {
    // Both quantities use the native melee range check's coordinate convention.
    @InfoParam(ParamTag.RANGE)
    private Double meleeReach;
    @InfoParam(ParamTag.DISTANCE)
    private Double meleeDistance;
    // Effective attributes already include equipment and effect modifiers.
    @InfoParam({ParamTag.QUANTITY, ParamTag.CURRENT})
    private Double attackDamage;
    @InfoParam(ParamTag.FREQUENCY)
    private Double attackSpeed;
    @InfoParam(ParamTag.VELOCITY)
    private Double movementSpeed;
    @InfoParam({ParamTag.DELTA, ParamTag.QUANTITY})
    private Double enchantmentBonus;
    @InfoParam(ParamTag.PROGRESS)
    private Double attackStrength;
    @InfoParam({ParamTag.STATUS, ParamTag.TARGET})
    private Boolean angryAtObserver;
    @InfoParam(ParamTag.STATUS)
    private Boolean swinging;
    @InfoParam(ParamTag.STATUS)
    private Boolean usingItem;
    @InfoParam(ParamTag.CATEGORY)
    private Boolean rangedCapable;
    @InfoParam({ParamTag.STATUS, ParamTag.EVIDENCE})
    private Defense defense;

    @Data
    public static final class Defense {
        @InfoParam({ParamTag.HEALTH, ParamTag.CURRENT})
        private final Double health;
        @InfoParam({ParamTag.HEALTH, ParamTag.CAPACITY})
        private final Double maxHealth;
        @InfoParam(ParamTag.QUANTITY)
        private final Double absorption;
        @InfoParam({ParamTag.ARMOR, ParamTag.CURRENT})
        private final Double armor;
        @InfoParam(ParamTag.STATUS)
        private final Integer resistanceLevel;
        @InfoParam(ParamTag.STATUS)
        private final Boolean blocking;
        @InfoParam(ParamTag.STATUS)
        private final Boolean burning;
        @InfoParam(ParamTag.STATUS)
        private final Boolean frozen;
    }
}
