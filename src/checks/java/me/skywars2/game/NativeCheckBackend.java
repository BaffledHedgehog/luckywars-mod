package me.skywars2.game;

/** The test-server entrypoint for the command and its native tick witnesses. */
public final class NativeCheckBackend implements NativeCheckHooks {
    @Override public void run(GameController game, String suite) {
        try {
        if(suite.equals("snowball-cannon")) SnowballCannonChecks.run(game);
        else if(suite.equals("ground-crafting")) GroundCraftingChecks.run(game);
        else if(suite.equals("bot-possession")) BotPossessionChecks.run(game);
        else if(suite.equals("tablet-crafting")) FeedbackRoundTwoChecks.tabletCrafts(game);
        else if(suite.equals("gingerbread")) GingerbreadVictoryChecks.run(game);
        else if(suite.equals("father-frost-staff")) FatherFrostStaffChecks.run(game);
        else if(suite.equals("north-pole")) {try{NorthPoleChecks.run(game);}catch(ReflectiveOperationException e){throw new IllegalStateException(e);}}
        else if(suite.equals("christmas-snowman")) ChristmasSnowmanChecks.run(game);
        else if(suite.equals("new-year-snowfall")) NewYearSnowfallChecks.run(game);
        else if((suite.equals("new-year-santa")||suite.equals("santa-contract"))) me.skywars2.game.items.gadgets.SantaContractChecks.run(game);
        else if(suite.equals("christmas-donkey")) ChristmasDonkeyChecks.run(game);
        else if(suite.equals("new-year-fallback")) NewYearFallbackChecks.run(game);
        else if(suite.equals("new-year")) NewYearChecks.run(game);
        else if (suite.equals("chess-music")) me.skywars2.game.world.chess.ChessMusicChecks.run();
        else if(suite.equals("rune-gallery-cleanup")) me.skywars2.game.world.maps.RuntimeStructureCleanupChecks.run(game);
        else if(suite.equals("raid-omen-packets")) NativeRaidOmenPacketChecks.run(game);
        else if(suite.equals("proxy-unregister")) {try{ProxyUnregisterChecks.run(game);}catch(Exception e){throw new IllegalStateException(e);}}
        else if(suite.equals("chess-clock")) ChessClockChecks.run(game);
        else if (suite.equals("chessroom")) ChessroomChecks.run(game);
        else if (suite.equals("cunny-vitality")) CunnyVitalityChecks.run(game);
        else if (suite.equals("cunny-sun")) CunnySunChecks.run(game);
        else if (suite.equals("chessroom-lifecycle")) ChessroomLifecycleChecks.run(game);
        else if (suite.equals("genie-transport")) GenieTransportChecks.start(game);
        else if (suite.equals("twilight-speed")) TwilightSpeedChecks.start(game);
        else if (suite.equals("winter-traffic")) WinterTrafficChecks.start(game);
        else if (suite.equals("tiktok-queue")) me.skywars2.game.items.phone.TikTokAccountChecks.runQueue(game);
        else if (suite.equals("hylian-advancement")) HylianAdvancementChecks.run(game);
        else GameChecks.run(game, suite);
        } catch (RuntimeException | Error failure) {
            me.skywars2.SkyWars2.LOGGER.error("[check] FAIL " + suite, failure);
            throw failure;
        }
    }
    @Override public void tick(GameController game) { GameChecks.tick(game); WinterTrafficChecks.tick(game); GingerbreadVictoryChecks.tick(game); ChristmasDonkeyChecks.tick(game); NewYearFallbackChecks.tick(game); me.skywars2.game.world.maps.RuntimeStructureCleanupChecks.tick(game); ProxyUnregisterChecks.tick(game); GenieTransportChecks.tick(game); TwilightSpeedChecks.tick(game); ChessClockChecks.tick(game); ChessroomChecks.tick(game); ChessroomLifecycleChecks.tick(game); CunnyVitalityChecks.tick(game); CunnySunChecks.tick(game); }
    @Override public void startupPhase(GameController game, String name) { MatchStartup24Checks.phase(game, name); }
    @Override public void startupResetStep(GameController game, String name) { MatchStartup24Checks.resetStep(game, name); }
}
