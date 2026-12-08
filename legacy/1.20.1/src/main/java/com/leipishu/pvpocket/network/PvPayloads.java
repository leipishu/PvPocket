package com.leipishu.pvpocket.network;

import net.minecraft.resources.ResourceLocation;
import com.leipishu.pvpocket.platform.PvPlatform;
import com.leipishu.pvpocket.session.SessionManager;
import net.minecraft.server.level.ServerPlayer;

/**
 * Registry of every payload plus the handler entry points for the client-to-server ones.
 *
 * <p>Registration goes through {@link PvPlatform#registerPlayToServer} and
 * {@link PvPlatform#registerPlayToClient}, inbound packets through
 * {@link PvPlatform#onServerReceive}. Field order lives in the payload classes, thread hops in the
 * platform implementations, and what happens on arrival here.
 *
 * <p>Adding a payload touches the payload class, the registry below, and the client receiver if the
 * client reads it. A missing registration does not fail to compile: the packet does nothing.
 */
public final class PvPayloads {

    private PvPayloads() {
    }

    /** Registers every payload and binds the inbound handlers. Called once by PvBootstrap.wire. */
    /**
     * Registers a client to server payload, and its codec for sending.
     *
     * <p>The codec table is filled here rather than in the platform implementations, because this
     * is the one place that knows every payload, and both sides run it.
     */
    private static <T extends PvPacket> void toServer(PvPlatform platform, ResourceLocation id,
                                                      PvCodec<T> codec) {
        PvCodecs.register(id, codec);
        platform.registerPlayToServer(id, codec);
    }

    private static <T extends PvPacket> void toClient(PvPlatform platform, ResourceLocation id,
                                                      PvCodec<T> codec) {
        PvCodecs.register(id, codec);
        platform.registerPlayToClient(id, codec);
    }

    public static void register(PvPlatform platform) {
        registerClientToServer(platform);
        registerServerToClient(platform);
        bindServerReceivers(platform);
    }

    /** Client to server: actions, submits and requests the client initiates. */
    private static void registerClientToServer(PvPlatform platform) {
        toServer(platform, BlockingPayload.ID, BlockingPayload.CODEC);
        toServer(platform, RulesSubmitPayload.ID, RulesSubmitPayload.CODEC);
        toServer(platform, VoteSubmitPayload.ID, VoteSubmitPayload.CODEC);
        toServer(platform, LoadoutRequestPayload.ID, LoadoutRequestPayload.CODEC);
        toServer(platform, LoadoutSubmitPayload.ID, LoadoutSubmitPayload.CODEC);
        toServer(platform, SpectateRequestPayload.ID, SpectateRequestPayload.CODEC);
        toServer(platform, PresetSharePayload.ID, PresetSharePayload.CODEC);
        toServer(platform, HomeRequestPayload.ID, HomeRequestPayload.CODEC);
        toServer(platform, HomeActionPayload.ID, HomeActionPayload.CODEC);
        toServer(platform, SurrenderAnswerPayload.ID, SurrenderAnswerPayload.CODEC);
        toServer(platform, ReconnectAnswerPayload.ID, ReconnectAnswerPayload.CODEC);
    }

    /** Server to client: state the server pushes, drawn by the client. */
    private static void registerServerToClient(PvPlatform platform) {
        toClient(platform, HomeStatePayload.ID, HomeStatePayload.CODEC);
        toClient(platform, CombatStatePayload.ID, CombatStatePayload.CODEC);
        toClient(platform, BlockingStatePayload.ID, BlockingStatePayload.CODEC);
        toClient(platform, RulesOpenPayload.ID, RulesOpenPayload.CODEC);
        toClient(platform, RulesClosePayload.ID, RulesClosePayload.CODEC);
        toClient(platform, VoteOpenPayload.ID, VoteOpenPayload.CODEC);
        toClient(platform, ResultOpenPayload.ID, ResultOpenPayload.CODEC);
        toClient(platform, VoteProgressPayload.ID, VoteProgressPayload.CODEC);
        toClient(platform, PrepareStatusPayload.ID, PrepareStatusPayload.CODEC);
        toClient(platform, LoadoutOpenPayload.ID, LoadoutOpenPayload.CODEC);
        toClient(platform, MatchHudPayload.ID, MatchHudPayload.CODEC);
        toClient(platform, ArenaBoundsPayload.ID, ArenaBoundsPayload.CODEC);
        toClient(platform, PrepareScreensPayload.ID, PrepareScreensPayload.CODEC);
        toClient(platform, MatchListPayload.ID, MatchListPayload.CODEC);
        toClient(platform, SpectateStatePayload.ID, SpectateStatePayload.CODEC);
        toClient(platform, PossessPayload.ID, PossessPayload.CODEC);
        toClient(platform, PresetShareResultPayload.ID, PresetShareResultPayload.CODEC);
        toClient(platform, SeriesResultPayload.ID, SeriesResultPayload.CODEC);
        toClient(platform, SurrenderStatePayload.ID, SurrenderStatePayload.CODEC);
        toClient(platform, ReconnectOfferPayload.ID, ReconnectOfferPayload.CODEC);
    }

    /**
     * Binds the inbound handlers. They run on the server thread, so they read session state
     * directly.
     *
     * <p>Each handler fetches {@link SessionManager#get()} and checks for null: the session is
     * created on server start, and a client may send a packet before that.
     */
    private static void bindServerReceivers(PvPlatform platform) {
        platform.onServerReceive(SpectateRequestPayload.ID, SpectateRequestPayload.class, (player, payload) -> {
            SessionManager sessions = SessionManager.get();
            if (sessions != null) {
                sessions.onSpectateRequest(player, payload);
            }
        });

        platform.onServerReceive(BlockingPayload.ID, BlockingPayload.class,
                (player, payload) -> PvPocketNetworking.applyBlocking(player, payload.blocking()));

        platform.onServerReceive(RulesSubmitPayload.ID, RulesSubmitPayload.class, (player, payload) -> {
            SessionManager sessions = SessionManager.get();
            if (sessions != null) {
                sessions.onRulesSubmit(player, payload.action(), payload.rules(), payload.roster());
            }
        });

        platform.onServerReceive(VoteSubmitPayload.ID, VoteSubmitPayload.class, (player, payload) -> {
            SessionManager sessions = SessionManager.get();
            if (sessions != null) {
                sessions.onVoteSubmit(player, payload.sessionId(), payload.itemId(), payload.option());
            }
        });

        platform.onServerReceive(LoadoutRequestPayload.ID, LoadoutRequestPayload.class, (player, payload) -> {
            SessionManager sessions = SessionManager.get();
            if (sessions != null) {
                sessions.onLoadoutRequest(player);
            }
        });

        platform.onServerReceive(LoadoutSubmitPayload.ID, LoadoutSubmitPayload.class, (player, payload) -> {
            SessionManager sessions = SessionManager.get();
            if (sessions != null) {
                sessions.onLoadoutSubmit(player, payload.sessionId(), payload.loadout());
            }
        });

        platform.onServerReceive(PresetSharePayload.ID, PresetSharePayload.class,
                (player, payload) -> PvPocketNetworking.onPresetShare(player, payload));

        // Home snapshot: once per player per second. Opening the screen sends a request, and a
        // double tap on the hotkey would otherwise re-read the history file for nothing.
        platform.onServerReceive(HomeRequestPayload.ID, HomeRequestPayload.class, (player, payload) -> {
            SessionManager sessions = SessionManager.get();
            if (sessions == null || !PvPocketNetworking.allowHomeRequest(player.getUUID())) {
                return;
            }
            sessions.sendHomeState(player);
        });

        platform.onServerReceive(HomeActionPayload.ID, HomeActionPayload.class, (player, payload) -> {
            SessionManager sessions = SessionManager.get();
            if (sessions != null) {
                sessions.onHomeAction(player, payload);
            }
        });

        platform.onServerReceive(SurrenderAnswerPayload.ID, SurrenderAnswerPayload.class, (player, payload) -> {
            SessionManager sessions = SessionManager.get();
            if (sessions != null) {
                sessions.onSurrenderAnswer(player, payload.approve());
            }
        });
        platform.onServerReceive(ReconnectAnswerPayload.ID, ReconnectAnswerPayload.class, (player, payload) -> {
            SessionManager sessions = SessionManager.get();
            if (sessions != null) {
                sessions.onReconnectAnswer(player, payload);
            }
        });
    }
}
