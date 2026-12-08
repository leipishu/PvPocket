package com.leipishu.pvpocket.client.platform.forge;

import com.leipishu.pvpocket.client.PvPocketClient;
import com.leipishu.pvpocket.client.platform.PvClientPlatform;
import com.leipishu.pvpocket.platform.forge.ForgePlatform;
import net.minecraftforge.eventbus.api.IEventBus;

/**
 * Client-side half of the Forge entrypoint.
 *
 * <p>A separate class on purpose: {@code ForgeEntrypoint} reaches it through {@code DistExecutor},
 * so a dedicated server never loads anything that names {@code net.minecraft.client}.
 */
public final class ForgeClientBootstrap {

    private ForgeClientBootstrap() {
    }

    /** Installs the client platform and wires it. Called once, on the physical client only. */
    public static void install(ForgePlatform server, IEventBus modBus, IEventBus gameBus) {
        ForgeClientPlatform client = new ForgeClientPlatform(modBus, gameBus);
        PvClientPlatform.install(client);
        PvPocketClient.wire(client);
    }
}
