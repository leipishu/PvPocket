package com.leipishu.pvpocket.loadout;

import com.leipishu.pvpocket.compat.PvCompat;

import com.leipishu.pvpocket.PvPocket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Turns a {@link Loadout} into real items.
 *
 * <p>Attribute modifiers are replaced rather than appended, so the material is display only and the
 * chosen damage is what the item hits for. Enchantments carry the behaviour: sweeping, Infinity,
 * Riptide and knockback are vanilla enchantments rather than reimplemented effects.
 *
 * <p>1.20.1 keeps item data in NBT, so the three shapes the editor offers are written as tag keys:
 * {@code AttributeModifiers} for the numbers, {@code Enchantments} for the behaviour, and
 * {@code pvpocket:max_damage} for a durability the item itself does not have.
 *
 * <p>Nothing here is random or time-dependent, so the same loadout produces identical items on
 * every round. The attribute modifier UUIDs are derived from fixed names for that reason.
 */
public final class LoadoutBuilder {

    /** Damage is written as a modifier on top of the player's bare-hand 1.0. */
    private static final double BARE_HAND_DAMAGE = 1.0D;

    /** Tag key holding the durability the editor asked for; the mixin answers getMaxDamage from it. */
    public static final String MAX_DAMAGE_KEY = "pvpocket:max_damage";

    private LoadoutBuilder() {
    }

    /**
     * Builds every stack, in loadout order.
     *
     * <p>Companions are emitted here rather than in {@link #toStack}, because the stack list is the
     * only place that can express "this entry produced two things".
     */
    public static List<ItemStack> build(Loadout loadout, int teamIndex) {
        List<ItemStack> stacks = new ArrayList<>();
        if (loadout == null) {
            return stacks;
        }
        for (LoadoutEntry entry : loadout.entries) {
            ItemStack stack = toStack(entry, teamIndex);
            if (stack.isEmpty()) {
                continue;
            }
            stacks.add(stack);
            ItemStack companion = companionStack(entry);
            if (!companion.isEmpty()) {
                stacks.add(companion);
            }
        }
        return stacks;
    }

    /**
     * The second stack an entry brings, or {@link ItemStack#EMPTY} when it brings none.
     *
     * <p>Arrows for a bow, obsidian for an end crystal, flint and steel for TNT. {@link #grant}
     * needs the same answer when it looks for a free slot, so it must not be written twice.
     *
     * <p>An Infinity bow gets exactly one arrow, because vanilla refuses to draw unless the
     * inventory holds an arrow and the enchantment keeps that one in place. The count field is
     * ignored for that case rather than clamped.
     */
    private static ItemStack companionStack(LoadoutEntry entry) {
        if (!entry.kind.hasCompanion()) {
            return ItemStack.EMPTY;
        }
        if (entry.kind == ItemKind.BOW && entry.has(WeaponFlag.INFINITY)) {
            return lockIfNeeded(new ItemStack(Items.ARROW, 1), entry);
        }
        if (entry.companionCount <= 0) {
            return ItemStack.EMPTY;
        }
        Item item = switch (entry.kind) {
            case BOW -> Items.ARROW;
            case END_CRYSTAL -> Items.OBSIDIAN;
            case TNT -> Items.FLINT_AND_STEEL;
            default -> null;
        };
        if (item == null) {
            return ItemStack.EMPTY;
        }
        return lockIfNeeded(new ItemStack(item, entry.companionCount), entry);
    }

    /**
     * Builds one stack, or {@link ItemStack#EMPTY} for an item the registry cannot resolve.
     */
    public static ItemStack toStack(LoadoutEntry entry, int teamIndex) {
        Item item = resolveItem(entry, teamIndex);
        if (item == null || item == Items.AIR) {
            return ItemStack.EMPTY;
        }
        int count = Math.max(1, Math.min(entry.count, item.getMaxStackSize()));
        ItemStack stack = new ItemStack(item, count);

        if (entry.kind == ItemKind.POTION) {
            applyPotion(stack, entry);
        } else {
            applyAttributes(stack, entry);
            applyDurability(stack, entry);
            applyEnchantments(stack, entry);
            applyFireworks(stack, entry);
        }
        return lockIfNeeded(stack, entry);
    }

    /**
     * Applies the entry's {@code noDrop} to a stack it just produced.
     *
     * <p>Every stack the builder returns passes through here, including companion stacks, so the
     * three ways a loadout becomes items cannot drift.
     *
     * <p>The mark carries the entry's fingerprint rather than a bare flag, which lets
     * {@link LoadoutLock#restamp} take the lock back off a stack.
     */
    private static ItemStack lockIfNeeded(ItemStack stack, LoadoutEntry entry) {
        if (entry.noDrop) {
            LoadoutLock.mark(stack, entry.fingerprint());
        }
        return stack;
    }

    private static Item resolveItem(LoadoutEntry entry, int teamIndex) {
        return switch (entry.kind) {
            case POTION -> Items.SPLASH_POTION;
            case FOOD, BLOCK -> PvCompat.value(BuiltInRegistries.ITEM,
                    teamAdjustedVariant(entry, teamIndex));
            default -> entry.kind.resolve(entry.material);
        };
    }

    /**
     * Rewrites the white wool entry into the side's colour.
     *
     * <p>Both sides get wool, but not the same wool, so a player can tell their own structure from
     * the opponent's. Only the sentinel id is rewritten; a specific colour the player picked wins.
     */
    private static ResourceLocation teamAdjustedVariant(LoadoutEntry entry, int teamIndex) {
        String variant = entry.variant;
        if (entry.kind == ItemKind.BLOCK && "minecraft:white_wool".equals(variant)) {
            variant = "minecraft:" + LoadoutCatalog.teamColor(teamIndex) + "_wool";
        }
        return ResourceLocation.tryParse(variant);
    }

    /**
     * Writes the entry's damage and armour as attribute modifiers.
     *
     * <p>A stack that carries an {@code AttributeModifiers} tag uses that list instead of the
     * item's defaults, so writing one modifier is already a replacement. The UUIDs are derived
     * from fixed names because a random UUID would make two otherwise identical items unequal.
     */
    private static void applyAttributes(ItemStack stack, LoadoutEntry entry) {
        if (entry.damageTenths <= 0 && entry.armorTenths <= 0) {
            return;
        }
        if (entry.damageTenths > 0) {
            // The field is total damage, the modifier is the bonus over a bare hand.
            double bonus = Math.max(0.0D, entry.damage() - BARE_HAND_DAMAGE);
            stack.addAttributeModifier(Attributes.ATTACK_DAMAGE,
                    modifier("loadout.damage", bonus), EquipmentSlot.MAINHAND);
        }
        if (entry.armorTenths > 0) {
            stack.addAttributeModifier(Attributes.ARMOR,
                    modifier("loadout.armor", entry.armor()), armorSlot(entry.kind));
        }
    }

    private static AttributeModifier modifier(String name, double amount) {
        UUID id = UUID.nameUUIDFromBytes(("pvpocket:" + name).getBytes(StandardCharsets.UTF_8));
        return new AttributeModifier(id, "pvpocket." + name, amount,
                AttributeModifier.Operation.ADDITION);
    }

    private static EquipmentSlot armorSlot(ItemKind kind) {
        return switch (kind) {
            case HELMET -> EquipmentSlot.HEAD;
            case CHESTPLATE -> EquipmentSlot.CHEST;
            case LEGGINGS -> EquipmentSlot.LEGS;
            case BOOTS -> EquipmentSlot.FEET;
            default -> EquipmentSlot.CHEST;
        };
    }

    /**
     * Writes the durability the editor asked for.
     *
     * <p>1.20.1 has no per-stack maximum: the limit comes from the item, and only the current
     * damage is stored. A requested limit therefore goes into {@link #MAX_DAMAGE_KEY} and the
     * stack is reset to undamaged; {@code ItemStackMixin} answers {@code getMaxDamage} from that
     * key so the bar and the break check agree with the panel.
     */
    private static void applyDurability(ItemStack stack, LoadoutEntry entry) {
        if (!entry.kind.hasDurability()) {
            // A hand-edited string can put a durability on a firework rocket, where a maximum
            // would draw a bar that never moves.
            return;
        }
        if (entry.durability == LoadoutEntry.DURABILITY_UNBREAKABLE) {
            PvCompat.makeUnbreakable(stack);
            return;
        }
        if (entry.durability > 0) {
            stack.getOrCreateTag().putInt(MAX_DAMAGE_KEY, entry.durability);
            // A fresh item must not start damaged: the maximum alone keeps the base item's damage
            // value, which for a re-used stack carries the previous round's wear.
            stack.setDamageValue(0);
        }
    }

    /**
     * Applies the entry's enchantments.
     *
     * <p>1.20.1 names enchantments by constant rather than by registry key, and
     * {@code ItemStack.enchant} writes the {@code Enchantments} list itself.
     */
    private static void applyEnchantments(ItemStack stack, LoadoutEntry entry) {
        if (entry.knockback > 0) {
            stack.enchant(Enchantments.KNOCKBACK,
                    Math.min(entry.knockback, LoadoutCatalog.KNOCKBACK_MAX));
        }
        for (WeaponFlag flag : WeaponFlag.decode(entry.flags)) {
            if (!flag.appliesTo(entry.kind)) {
                continue;
            }
            stack.enchant(flag.enchantment, 1);
        }
        // Trident style is an enchantment but not a flag: it is one of three exclusive values, and
        // it is written at its maximum level rather than at 1 like the boolean flags.
        if (entry.kind == ItemKind.TRIDENT && entry.tridentStyle.enchantment != null) {
            stack.enchant(entry.tridentStyle.enchantment, TridentStyle.LEVEL);
        }
    }

    /**
     * Gives a firework rocket its flight duration and nothing else.
     *
     * <p>A rocket with a firework star deals area damage when it bursts, so the explosion list
     * stays empty and the rocket is pure thrust.
     */
    private static void applyFireworks(ItemStack stack, LoadoutEntry entry) {
        if (entry.kind != ItemKind.FIREWORK_ROCKET) {
            return;
        }
        int flight = Math.max(LoadoutCatalog.FIREWORK_FLIGHT_MIN,
                Math.min(LoadoutCatalog.FIREWORK_FLIGHT_MAX, entry.fireworkFlight));
        CompoundTag fireworks = new CompoundTag();
        fireworks.putByte("Flight", (byte) flight);
        fireworks.put("Explosions", new ListTag());
        stack.getOrCreateTag().put("Fireworks", fireworks);
    }

    private static void applyPotion(ItemStack stack, LoadoutEntry entry) {
        Holder.Reference<MobEffect> effect = PvCompat.holder(BuiltInRegistries.MOB_EFFECT,
                ResourceLocation.tryParse(entry.variant));
        if (effect == null) {
            return;
        }
        // Duration is seconds in the editor and ticks in the game; instant effects ignore it.
        int ticks = Math.max(20, entry.durationSec * 20);
        MobEffectInstance instance = new MobEffectInstance(effect.value(), ticks, entry.amplifier);
        PvCompat.applyPotion(stack, instance);
    }

    /**
     * Hands the loadout over without touching what the player already carries.
     *
     * <p>Used by the {@code /pvpocket loadout give} test path. {@link #grant} clears the inventory
     * instead, which is only correct at round start.
     */
    public static int give(ServerPlayer player, Loadout loadout, int teamIndex) {
        int given = 0;
        for (ItemStack stack : build(loadout, teamIndex)) {
            if (stack.isEmpty()) {
                continue;
            }
            PvCompat.placeInInventory(player, stack);
            given++;
        }
        player.containerMenu.broadcastChanges();
        return given;
    }

    /**
     * Replaces the player's inventory with the loadout.
     *
     * <p>Call after the snapshot is on disk: the snapshot is the only copy of the survival
     * inventory, and clearing first would delete it.
     */
    public static int grant(ServerPlayer player, Loadout loadout, int teamIndex) {
        Inventory inventory = player.getInventory();
        inventory.clearContent();
        int granted = 0;
        for (LoadoutEntry entry : loadout.entries) {
            if (entry.slot < 0 || entry.slot >= 41) {
                continue;
            }
            ItemStack stack = toStack(entry, teamIndex);
            if (stack.isEmpty()) {
                continue;
            }
            inventory.setItem(entry.slot, stack);
            granted++;
        }
        // The companion is a second stack for one entry and has no slot of its own, so it goes to
        // the first free slot rather than overwriting whatever the player put there.
        for (LoadoutEntry entry : loadout.entries) {
            ItemStack companion = companionStack(entry);
            if (companion.isEmpty()) {
                continue;
            }
            if (!inventory.add(companion)) {
                PvCompat.dropItem(player, companion);
            }
        }
        player.containerMenu.broadcastChanges();
        return granted;
    }
}
