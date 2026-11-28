package com.leipishu.pvpocket.platform.forge;

import com.leipishu.pvpocket.PvPocket;
import com.leipishu.pvpocket.client.platform.forge.ForgeClientBootstrap;
import com.leipishu.pvpocket.platform.PvBootstrap;
import com.leipishu.pvpocket.platform.PvPlatform;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.api.distmarker.Dist;

/**
 * Forge entrypoint.
 *
 * <p>Lives in {@code platform.forge} because it imports {@code net.minecraftforge}, which the
 * shared root package must not. {@code scripts/check-boundary.py} enforces that split.
 *
 * <p>Forge constructs this class itself, so the wiring runs from the constructor. The client half
 * is reached through {@link DistExecutor} so a dedicated server never loads a client class.
 *
 * <p>Add no business code here. Calls through {@code PvPlatform.get()} require
 * {@link PvPlatform#install} to have run first, and that order holds only inside this constructor.
 */
@Mod(PvPocket.MOD_ID)
public final class ForgeEntrypoint {

    public ForgeEntrypoint() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        IEventBus gameBus = MinecraftForge.EVENT_BUS;

        ForgePlatform platform = new ForgePlatform(modBus, gameBus);
        PvPlatform.install(platform);
        PvBootstrap.wire(platform);

        // The lambda body names a client-only class; it is never run on a dedicated server.
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ForgeClientBootstrap.install(platform, modBus, gameBus));
    }
}
