package com.leipishu.pvpocket.platform.forge;

import com.leipishu.pvpocket.network.PvCodec;
import com.leipishu.pvpocket.network.PvCodecs;
import com.leipishu.pvpocket.network.PvPacket;
import com.leipishu.pvpocket.platform.PvPlatform;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Forge implementation of {@link PvPlatform}.
 *
 * <p>Same shape as {@code FabricPlatform}: forwards events and holds no decisions. The two
 * loaders differ in the event classes they expose, not in what the mod does with them, so every
 * method here is a translation.
 *
 * <p>Networking goes through one {@link ForgeChannel}; the payload id rides inside the message.
 */
public final class ForgePlatform implements PvPlatform {

    private final IEventBus gameBus;

    public ForgePlatform(IEventBus modBus, IEventBus gameBus) {
        this.gameBus = gameBus;
        ForgeChannel.register();
    }

    @Override
    public String name() {
        return "forge";
    }

    // ------------------------------------------------------------------ networking

    @Override
    public <T extends PvPacket> void registerPlayToServer(ResourceLocation id, PvCodec<T> codec) {
        ForgeChannel.registerToServer(id, codec);
    }

    @Override
    public <T extends PvPacket> void registerPlayToClient(ResourceLocation id, PvCodec<T> codec) {
        ForgeChannel.registerToClient(id, codec);
    }

    @Override
    public <T extends PvPacket> void onServerReceive(
            ResourceLocation id, Class<T> payloadType, BiConsumer<ServerPlayer, T> handler) {
        ForgeChannel.bindServerHandler(id,
                (player, payload) -> handler.accept(player, payloadType.cast(payload)));
    }

    @Override
    public boolean canSend(ServerPlayer player, ResourceLocation id) {
        // The channel is one per mod, so this answers "the client has this mod", which is the
        // question the call sites are really asking.
        return ForgeChannel.channel().isRemotePresent(player.connection.connection);
    }

    @Override
    public void send(ServerPlayer player, PvPacket payload) {
        PvCodec<?> codec = PvCodecs.codec(payload.id());
        if (codec == null) {
            throw new IllegalStateException("no codec registered for " + payload.id());
        }
        ForgeChannel.channel().send(PacketDistributor.PLAYER.with(() -> player),
                ForgeChannel.pack(payload, codec));
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    public void onServerStarted(Consumer<MinecraftServer> action) {
        gameBus.addListener((ServerStartedEvent event) -> action.accept(event.getServer()));
    }

    @Override
    public void onServerStopping(Consumer<MinecraftServer> action) {
        gameBus.addListener((ServerStoppingEvent event) -> action.accept(event.getServer()));
    }

    @Override
    public void onServerTick(Consumer<MinecraftServer> action) {
        gameBus.addListener((TickEvent.ServerTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                action.accept(event.getServer());
            }
        });
    }

    @Override
    public void onPlayerJoin(Consumer<ServerPlayer> action) {
        gameBus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                action.accept(player);
            }
        });
    }

    @Override
    public void onPlayerQuit(Consumer<ServerPlayer> action) {
        gameBus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                action.accept(player);
            }
        });
    }

    @Override
    public void onPlayerDeath(Consumer<ServerPlayer> action) {
        gameBus.addListener((LivingDeathEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                action.accept(player);
            }
        });
    }

    @Override
    public void onPlayerRespawn(Consumer<ServerPlayer> action) {
        gameBus.addListener((PlayerEvent.PlayerRespawnEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                action.accept(player);
            }
        });
    }

    @Override
    public void onCommands(Consumer<CommandDispatcher<CommandSourceStack>> action) {
        gameBus.addListener((RegisterCommandsEvent event) -> action.accept(event.getDispatcher()));
    }

    // ------------------------------------------------------------------ veto points

    @Override
    public void onAllowDamage(DamageVeto veto) {
        // LivingAttackEvent is the "may this land" stage, which is exactly what the interface
        // promises. LivingHurtEvent would also allow changing the amount, and no loader-neutral
        // code path does that.
        gameBus.addListener((LivingAttackEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer victim
                    && !veto.allow(victim, event.getSource(), event.getAmount())) {
                event.setCanceled(true);
            }
        });
    }

    @Override
    public void onAllowBlockBreak(BlockBreakVeto veto) {
        gameBus.addListener((BlockEvent.BreakEvent event) -> {
            // getLevel() is declared LevelAccessor; on the server path it is always a Level.
            if (!veto.allow(event.getPlayer(), (Level) event.getLevel(), event.getPos())) {
                event.setCanceled(true);
            }
        });
    }

    @Override
    public void onAllowChat(ChatVeto veto) {
        // ServerChatEvent fires before the broadcast, so cancelling suppresses it. The message is
        // the raw line rather than the decorated one; the veto only reads its text.
        gameBus.addListener((ServerChatEvent event) -> {
            Component message = event.getMessage();
            if (!veto.allow(event.getPlayer(), message)) {
                event.setCanceled(true);
            }
        });
    }

    @Override
    public void onUseItem(UseItemVeto veto) {
        gameBus.addListener((PlayerInteractEvent.RightClickItem event) -> {
            if (!(event.getEntity() instanceof ServerPlayer player)) {
                return;
            }
            if (veto.allow(player, player.level(), event.getHand()) == UseVerdict.DENY) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.FAIL);
            }
        });
    }
}
