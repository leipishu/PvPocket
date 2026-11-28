package com.leipishu.pvpocket.compat;


import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import com.mojang.authlib.GameProfile;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.GameRules;

import java.util.List;

/**
 * The 1.20.1 shape of the Minecraft calls the rest of the tree makes.
 *
 * <p>Every method here is one call the call sites write without naming a version. The file exists
 * because several of these calls have a different shape on 1.20.1 than on the modern cells: item
 * data is NBT rather than components, a registry cannot be asked for a holder by id, and an
 * attribute modifier carries a UUID.
 */
public final class PvCompat {

    private PvCompat() {
    }

    /** The server an entity belongs to. */
    public static MinecraftServer server(Entity entity) {
        return entity.getServer();
    }

    /** The world spawn point of a level. */
    public static BlockPos sharedSpawn(ServerLevel level) {
        return level.getSharedSpawnPos();
    }

    /** Looks a registry entry up as a holder, or null when the id names nothing. */
    public static <T> Holder.Reference<T> holder(Registry<T> registry, ResourceKey<T> key) {
        return registry.getHolder(key).orElse(null);
    }

    /**
     * Looks a registry entry up as a holder, or null when the id names nothing.
     *
     * <p>1.20.1 can only look a holder up by key, so the id is wrapped first. The registry supplies
     * its own key, which keeps the method generic.
     */
    public static <T> Holder.Reference<T> holder(Registry<T> registry, ResourceLocation id) {
        return registry.getHolder(ResourceKey.create(registry.key(), id)).orElse(null);
    }

    /**
     * Makes a splash potion carry one custom effect, tinted the way vanilla tints effect colours.
     *
     * <p>1.20.1 has no potion-contents component: the effects and the tint are separate tag keys,
     * and vanilla reads both when the potion is drunk or thrown.
     */
    public static void applyPotion(ItemStack stack, MobEffectInstance effect) {
        List<MobEffectInstance> effects = List.of(effect);
        PotionUtils.setCustomEffects(stack, effects);
        stack.getOrCreateTag().putInt("CustomPotionColor", PotionUtils.getColor(effects));
    }

    /** Turns the daylight cycle of a level on or off. */
    public static void setDaylightCycle(ServerLevel level, boolean running) {
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(running, level.getServer());
    }

    /** Freezes the overworld clock at one tick of the day. */
    public static void setDayTime(ServerLevel level, long ticks) {
        level.setDayTime(ticks);
    }

    /** Sets weather for a fixed number of ticks; a zero rain time means "clear for that long". */
    public static void setWeather(ServerLevel level, int clearTime, int rainTime,
                                  boolean raining, boolean thundering) {
        level.setWeatherParameters(clearTime, rainTime, raining, thundering);
    }

    /** Shows a message above the hotbar, for a receiver that is only known as a player. */
    public static void overlay(Player player, Component message) {
        player.displayClientMessage(message, true);
    }

    /**
     * Puts hunger back to a fresh-round state: full bar, five points of saturation, no exhaustion.
     *
     * <p>1.21.11 dropped {@code setExhaustion}, so the values are read in through the save format,
     * whose absent-key defaults are exactly the values wanted here.
     */
    public static void resetFood(Player player) {
        FoodData food = player.getFoodData();
        food.setFoodLevel(20);
        food.setSaturation(5.0F);
        food.setExhaustion(0.0F);
    }

    /** Looks a value up in a registry by id. */
    public static <T> T value(Registry<T> registry, ResourceLocation id) {
        return registry.get(id);
    }

    /** Marks an item stack as unbreakable. */
    public static void makeUnbreakable(ItemStack stack) {
        stack.getOrCreateTag().putBoolean("Unbreakable", true);
    }

    /** Attaches a click event that runs a command. */
    public static Style clickCommand(Style style, String command) {
        return style.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
    }

    /** Attaches a hover event that shows text. */
    public static Style hoverText(Style style, Component text) {
        return style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, text));
    }

    /** The identifier of a dimension key. */
    public static ResourceLocation dimensionId(ResourceKey<Level> key) {
        return key.location();
    }

    /** The name of a game profile. */
    public static String profileName(GameProfile profile) {
        return profile.getName();
    }

    /** The hotbar slot the player has selected. */
    public static int selectedSlot(Player player) {
        return player.getInventory().selected;
    }

    /** Permission check by vanilla numeric level: 1 moderator, 2 gamemaster, 3 admin, 4 owner. */
    public static boolean hasPermission(CommandSourceStack source, int level) {
        return source.hasPermission(level);
    }

    /** Permission check on a player, same numeric levels as the command source one. */
    public static boolean hasPermission(Player player, int level) {
        return player.hasPermissions(level);
    }


    /**
     * Puts one stack into the first free inventory slot, or drops it when there is none.
     *
     * <p>26.3 moved the call off the player and onto the inventory, and made the caller say whether
     * this is a client prediction or a server decision. This mod only ever runs it on the server.
     */
    public static void placeInInventory(Player player, ItemStack stack) {
        player.getInventory().placeItemBackInInventory(stack);
    }

    /**
     * Drops one stack at the player's feet without the "drop everything" semantics of the
     * no-argument form.
     *
     * <p>26.3 added the same prediction argument to {@code drop} as to
     * {@code placeItemBackInInventory}.
     */
    public static void dropItem(ServerPlayer player, ItemStack stack) {
        player.drop(stack, false);
    }

    /**
     * Moves a player to an absolute position in another level.
     *
     * <p>The rotation is absolute: relative flags are not set. Callers that want to keep the
     * current rotation pass the current yaw and pitch.
     */
    public static void teleport(ServerPlayer player, ServerLevel level,
                                double x, double y, double z, float yaw, float pitch) {
        player.teleportTo(level, x, y, z, yaw, pitch);
    }

    /**
     * The base value an attribute has on a player before any modifier is applied.
     *
     * <p>The supplier is keyed by the attribute itself, not by a holder.
     */
    public static double playerAttributeBase(Attribute attribute) {
        return DefaultAttributes.getSupplier(EntityType.PLAYER).getValue(attribute);
    }

    /**
     * How far through its swing an entity is, as the partial-tick fraction used by the renderers.
     *
     * <p>26.3 renamed {@code getAttackAnim} to {@code getSwingAnimation} and, in the same pass,
     * turned the swing into a {@code SwingState} so that items can carry their own animation
     * timing. The renderer only wants the interpolated fraction, which both versions return.
     */
    public static float swingAnimation(LivingEntity entity, float tickDelta) {
        return entity.getAttackAnim(tickDelta);
    }

    /**
     * Kills a player through the normal damage path.
     *
     * <p>1.21.11 moved the hurt entry point to {@code hurtServer} on the server side, so the call
     * now names a level. Going through damage rather than dying directly keeps the death event,
     * the drop hook and the death message, which is what the arena builds its send-off on.
     */
    public static void kill(ServerPlayer player) {
        DamageSource source = player.damageSources().genericKill();
        player.hurt(source, Float.MAX_VALUE);
    }

    /**
     * A player's respawn point, in a shape both forms of the API can be read from and written back.
     *
     * <p>1.21.11 packed the four separate fields into a {@code RespawnConfig} record. The older
     * form has no pitch, so a point read there comes back with {@code 0}.
     */
    public record RespawnPoint(ResourceKey<Level> dimension, BlockPos pos, float yaw, float pitch,
                               boolean forced) {
    }

    /** The player's respawn point, or null when they have none. */
    public static RespawnPoint respawnPoint(ServerPlayer player) {
        BlockPos pos = player.getRespawnPosition();
        if (pos == null) {
            return null;
        }
        return new RespawnPoint(player.getRespawnDimension(), pos, player.getRespawnAngle(), 0.0F,
                player.isRespawnForced());
    }

    /** Writes a respawn point back, or clears it when {@code point} is null. */
    public static void setRespawnPoint(ServerPlayer player, RespawnPoint point) {
        if (point == null) {
            player.setRespawnPosition(null, null, 0.0F, false, false);
        } else {
            player.setRespawnPosition(point.dimension(), point.pos(), point.yaw(), point.forced(),
                    false);
        }
    }
}
