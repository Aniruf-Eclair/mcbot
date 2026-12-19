package mcbot.platform.api.entity.hostile;

import java.util.List;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.player.PlayerRef;

/**
 * Dynamic catalog of world entities that currently hold hostile intent toward a player.
 *
 * <p>Recomputed on each call on the server thread. Loader implementations should include entities
 * that currently target the player, or neutral mobs angered at the player (wolf, polar bear, bee,
 * zombified piglin, etc.), in the player's dimension only.
 *
 * <p>Does not use aniruf ports; {@link PlayerRef} only. Entities in other dimensions are omitted.
 */
public interface HostileEntityCatalog {
    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    List<EntityRef> hostileTo(@InfoParam({ParamTag.PARTICIPANT, ParamTag.REFERENCE}) PlayerRef player);
}