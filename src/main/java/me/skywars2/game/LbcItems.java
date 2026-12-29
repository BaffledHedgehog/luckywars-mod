package me.skywars2.game;

import eu.pb4.polymer.core.api.item.SimplePolymerItem;
import me.skywars2.game.academy.LbcAcademy;
import me.skywars2.game.academy.LbcGaycasterAcademy;
import me.skywars2.game.academy.LbcLightningAcquisition;
import me.skywars2.game.academy.SauvojenMeditation;
import me.skywars2.game.combat.EnchantmentRules;
import me.skywars2.game.combat.LbcBeamAmmo;
import me.skywars2.game.combat.LbcDamage;
import me.skywars2.game.combat.LbcIndirectKills;
import me.skywars2.game.combat.LbcPendingCombat;
import me.skywars2.game.combat.LbcSpellSource;
import me.skywars2.game.combat.MatchDamageSources;
import me.skywars2.game.effects.ItemEffectLevels;
import me.skywars2.game.effects.LbcAttributeFood;
import me.skywars2.game.effects.LbcBloodConfuse;
import me.skywars2.game.effects.LbcFoodStatuses;
import me.skywars2.game.effects.LbcFrost;
import me.skywars2.game.effects.LbcParasite;
import me.skywars2.game.effects.LbcReactive;
import me.skywars2.game.effects.OwnedEffectLayers;
import me.skywars2.game.effects.SignedEnvironmentalEffects;
import me.skywars2.game.effects.magic.LbcMagic;
import me.skywars2.game.effects.magic.LbcMana;
import me.skywars2.game.effects.time.LbcTimeStop;
import me.skywars2.game.entities.LbcDimensionItems;
import me.skywars2.game.entities.bots.LbcWtf;
import me.skywars2.game.entities.drones.LbcDroneDropItem;
import me.skywars2.game.entities.drones.LbcDroneDrops;
import me.skywars2.game.entities.drones.LbcFpvDrone;
import me.skywars2.game.entities.mobs.LbcApocalypseActors;
import me.skywars2.game.entities.mobs.LbcGrimoireBoss;
import me.skywars2.game.entities.mobs.LbcGrimoireDungeon;
import me.skywars2.game.entities.mobs.LbcGrimoireRooms;
import me.skywars2.game.entities.mobs.LbcHelicopterEncounter;
import me.skywars2.game.entities.mobs.LbcHelicopterTriggerItem;
import me.skywars2.game.entities.mobs.LbcHohlopitek;
import me.skywars2.game.entities.mobs.LbcLuckyPigDropItem;
import me.skywars2.game.entities.mobs.LbcLuckyPigs;
import me.skywars2.game.entities.mobs.LbcPolymorph;
import me.skywars2.game.entities.mobs.LbcPsycho;
import me.skywars2.game.entities.mobs.LbcSauvojenBoss;
import me.skywars2.game.entities.mobs.LbcSheep;
import me.skywars2.game.entities.mobs.LbcShishEncounter;
import me.skywars2.game.entities.mobs.LbcSoulless;
import me.skywars2.game.entities.mobs.LbcStalin;
import me.skywars2.game.entities.mobs.LbcTransformator;
import me.skywars2.game.entities.mobs.bobs.LbcAimbobRewards;
import me.skywars2.game.entities.mobs.hedgehogs.LbcFallingHedgehogs;
import me.skywars2.game.entities.mobs.hedgehogs.LbcGodHedgehog;
import me.skywars2.game.entities.mobs.hedgehogs.LbcHedgehog;
import me.skywars2.game.entities.mobs.hedgehogs.LbcHedgehogDimensions;
import me.skywars2.game.entities.mobs.hedgehogs.LbcHedgehogItems;
import me.skywars2.game.entities.mobs.hedgehogs.LbcHedgehogSpikes;
import me.skywars2.game.entities.mobs.summons.LbcCommunism;
import me.skywars2.game.entities.mobs.summons.LbcSpecialEggs;
import me.skywars2.game.entities.mobs.summons.LbcStand;
import me.skywars2.game.entities.mobs.summons.LbcSummonerItems;
import me.skywars2.game.entities.mobs.summons.LbcSummons;
import me.skywars2.game.entities.projectiles.LbcBouncingPoop;
import me.skywars2.game.entities.projectiles.LbcClouds;
import me.skywars2.game.entities.projectiles.LbcCrocodildo;
import me.skywars2.game.entities.projectiles.LbcCrocodildoItems;
import me.skywars2.game.entities.projectiles.LbcDanmaku;
import me.skywars2.game.entities.projectiles.LbcDeltaTnt;
import me.skywars2.game.entities.projectiles.LbcFunnyTnt;
import me.skywars2.game.entities.projectiles.LbcGovnomet;
import me.skywars2.game.entities.projectiles.LbcHoming;
import me.skywars2.game.entities.projectiles.LbcHomingArrows;
import me.skywars2.game.entities.projectiles.LbcKaraSlabs;
import me.skywars2.game.entities.projectiles.LbcProjectileLevelups;
import me.skywars2.game.entities.projectiles.LbcRainbowAura;
import me.skywars2.game.entities.projectiles.LbcRasengan;
import me.skywars2.game.entities.projectiles.LbcTrinketArrows;
import me.skywars2.game.entities.projectiles.LbcWhiteArrowItem;
import me.skywars2.game.entities.projectiles.LbcWhiteArrows;
import me.skywars2.game.entities.projectiles.ProjectileLifetimes;
import me.skywars2.game.genie.GenieCombat;
import me.skywars2.game.gui.LbcCosmetics;
import me.skywars2.game.gui.hud.LbcHudIcons;
import me.skywars2.game.gui.loadouts.LbcSourceUnlocks;
import me.skywars2.game.items.ItemData;
import me.skywars2.game.items.LbcAccessoryItems;
import me.skywars2.game.items.LbcUtilityItems;
import me.skywars2.game.items.armor.LbcArmorSets;
import me.skywars2.game.items.armor.LbcDefensiveArcanums;
import me.skywars2.game.items.armor.LbcGovnomancer;
import me.skywars2.game.items.armor.LbcMoiseiBoots;
import me.skywars2.game.items.armor.LbcNyauwuCrafting;
import me.skywars2.game.items.armor.LbcShulkerArmor;
import me.skywars2.game.items.drops.LbcAntDropItem;
import me.skywars2.game.items.drops.LbcAntDrops;
import me.skywars2.game.items.drops.LbcAntigravity;
import me.skywars2.game.items.drops.LbcBeeDrop;
import me.skywars2.game.items.drops.LbcBeeDropItem;
import me.skywars2.game.items.drops.LbcBucksTrader;
import me.skywars2.game.items.drops.LbcCageDropItem;
import me.skywars2.game.items.drops.LbcCageDrops;
import me.skywars2.game.items.drops.LbcChaosRewardItems;
import me.skywars2.game.items.drops.LbcChaosTrapActors;
import me.skywars2.game.items.drops.LbcChaosTraps;
import me.skywars2.game.items.drops.LbcChestDropItem;
import me.skywars2.game.items.drops.LbcCorrosionDropItem;
import me.skywars2.game.items.drops.LbcCorrosionDrops;
import me.skywars2.game.items.drops.LbcCreatureDropItem;
import me.skywars2.game.items.drops.LbcCreatureDrops;
import me.skywars2.game.items.drops.LbcCreeperDropItem;
import me.skywars2.game.items.drops.LbcCreeperDrops;
import me.skywars2.game.items.drops.LbcEnzanDrop;
import me.skywars2.game.items.drops.LbcEternalWealth;
import me.skywars2.game.items.drops.LbcEternalWealthItems;
import me.skywars2.game.items.drops.LbcFallingNetheriteDropItem;
import me.skywars2.game.items.drops.LbcFallingNetheriteDrops;
import me.skywars2.game.items.drops.LbcFamilyDropItems;
import me.skywars2.game.items.drops.LbcFamilyDrops;
import me.skywars2.game.items.drops.LbcFeedbackDropItem;
import me.skywars2.game.items.drops.LbcFeedbackDrops;
import me.skywars2.game.items.drops.LbcHoleDropItem;
import me.skywars2.game.items.drops.LbcHoleDrops;
import me.skywars2.game.items.drops.LbcHomeItems;
import me.skywars2.game.items.drops.LbcHomes;
import me.skywars2.game.items.drops.LbcIslandDropItem;
import me.skywars2.game.items.drops.LbcIslandDrops;
import me.skywars2.game.items.drops.LbcKapusta;
import me.skywars2.game.items.drops.LbcLevitationDropItem;
import me.skywars2.game.items.drops.LbcLibraryDrop;
import me.skywars2.game.items.drops.LbcLibraryDropItem;
import me.skywars2.game.items.drops.LbcLuckyRoomDrops;
import me.skywars2.game.items.drops.LbcOpAnvilDrop;
import me.skywars2.game.items.drops.LbcOpAnvilDropItem;
import me.skywars2.game.items.drops.LbcPisaDrops;
import me.skywars2.game.items.drops.LbcPortalDrops;
import me.skywars2.game.items.drops.LbcPotionSpawnerDropItem;
import me.skywars2.game.items.drops.LbcPotionSpawnerDrops;
import me.skywars2.game.items.drops.LbcScareDropItem;
import me.skywars2.game.items.drops.LbcSlabDropItem;
import me.skywars2.game.items.drops.LbcSlabDrops;
import me.skywars2.game.items.drops.LbcSpecialDrops;
import me.skywars2.game.items.drops.LbcTntDropItem;
import me.skywars2.game.items.drops.LbcTntDrops;
import me.skywars2.game.items.drops.LbcUltraponos;
import me.skywars2.game.items.drops.LbcZombieTntDropItem;
import me.skywars2.game.items.drops.LbcZombieTntDrops;
import me.skywars2.game.items.food.LbcCannedFood;
import me.skywars2.game.items.food.LbcFoodLifecycle;
import me.skywars2.game.items.food.LbcKfcFood;
import me.skywars2.game.items.food.LbcKfcRewards;
import me.skywars2.game.items.food.LbcNamedFoodItems;
import me.skywars2.game.items.food.LbcNamedFoods;
import me.skywars2.game.items.food.LbcOreshek;
import me.skywars2.game.items.food.LbcPills;
import me.skywars2.game.items.food.LbcSyringe;
import me.skywars2.game.items.gadgets.LbcBadApple;
import me.skywars2.game.items.gadgets.LbcBadAppleItem;
import me.skywars2.game.items.gadgets.LbcBridgeBuilder;
import me.skywars2.game.items.gadgets.LbcBridgeBuilderItem;
import me.skywars2.game.items.gadgets.LbcCursedPumpkin;
import me.skywars2.game.items.gadgets.LbcCursedPumpkinItems;
import me.skywars2.game.items.gadgets.LbcDeathCompass;
import me.skywars2.game.items.gadgets.LbcEvokerBass;
import me.skywars2.game.items.gadgets.LbcGaaraPot;
import me.skywars2.game.items.gadgets.LbcGadgetItems;
import me.skywars2.game.items.gadgets.LbcGayradar;
import me.skywars2.game.items.gadgets.LbcGodDiceItem;
import me.skywars2.game.items.gadgets.LbcHalloweenWind;
import me.skywars2.game.items.gadgets.LbcImbaFollowup;
import me.skywars2.game.items.gadgets.LbcImbaFollowupItems;
import me.skywars2.game.items.gadgets.LbcImbaNativeItems;
import me.skywars2.game.items.gadgets.LbcImbaPlaceableItems;
import me.skywars2.game.items.gadgets.LbcImbaRecursionItems;
import me.skywars2.game.items.gadgets.LbcImbaRunes;
import me.skywars2.game.items.gadgets.LbcImbaTeleporterItem;
import me.skywars2.game.items.gadgets.LbcImbaTerrainUtilities;
import me.skywars2.game.items.gadgets.LbcKitUtilityItems;
import me.skywars2.game.items.gadgets.LbcMechanicalItems;
import me.skywars2.game.items.gadgets.LbcMellstroy;
import me.skywars2.game.items.gadgets.LbcMellstroyCrafting;
import me.skywars2.game.items.gadgets.LbcMellstroyMaskItem;
import me.skywars2.game.items.gadgets.LbcPopit;
import me.skywars2.game.items.gadgets.LbcPumpkinator;
import me.skywars2.game.items.gadgets.LbcPumpkinatorItem;
import me.skywars2.game.items.gadgets.LbcPursuitItems;
import me.skywars2.game.items.gadgets.LbcReactiveItems;
import me.skywars2.game.items.gadgets.LbcReactiveSkills;
import me.skywars2.game.items.gadgets.LbcSpecialArtifactItems;
import me.skywars2.game.items.gadgets.LbcTeleportGadgets;
import me.skywars2.game.items.gadgets.LbcThrownUtilities;
import me.skywars2.game.items.gadgets.LbcTotems;
import me.skywars2.game.items.gadgets.LbcTouhouCollectibles;
import me.skywars2.game.items.gadgets.LbcTouhouItems;
import me.skywars2.game.items.gadgets.LbcTrollBox;
import me.skywars2.game.items.gadgets.LbcWoolTrailItems;
import me.skywars2.game.items.loot.LbcAllItemPools;
import me.skywars2.game.items.loot.LbcBulkLoot;
import me.skywars2.game.items.loot.LbcLooseRewards;
import me.skywars2.game.items.loot.LbcLuckyBlocks;
import me.skywars2.game.items.tmt.LbcTmtAmmoPayloads;
import me.skywars2.game.items.tmt.LbcTmtItems;
import me.skywars2.game.items.tmt.LbcTmtPassiveQueries;
import me.skywars2.game.items.tmt.LbcTmtRuntime;
import me.skywars2.game.items.tmt.LbcTmtTotems;
import me.skywars2.game.items.tmt.LbcTmtTriggers;
import me.skywars2.game.items.tools.LbcImbaAxe;
import me.skywars2.game.items.tools.LbcImbaAxeItem;
import me.skywars2.game.items.tools.LbcImbaHoe;
import me.skywars2.game.items.tools.LbcImbaPickaxe;
import me.skywars2.game.items.tools.LbcImbaShovel;
import me.skywars2.game.items.tools.LbcImbaToolItems;
import me.skywars2.game.items.tools.LbcReforgeMachineItem;
import me.skywars2.game.items.tools.LbcRewardToolItems;
import me.skywars2.game.items.tools.LbcSpecialTools;
import me.skywars2.game.items.tools.LbcSteampunkBreaker;
import me.skywars2.game.items.tools.LbcSteampunkGlove;
import me.skywars2.game.items.tools.LbcSteampunkHook;
import me.skywars2.game.items.tools.LbcSteampunkRocket;
import me.skywars2.game.items.trinkets.LbcIncomingArtifacts;
import me.skywars2.game.items.trinkets.LbcIndolenceFingers;
import me.skywars2.game.items.trinkets.LbcInfinity;
import me.skywars2.game.items.trinkets.LbcJumpArtifacts;
import me.skywars2.game.items.trinkets.LbcOrdinaryAccessories;
import me.skywars2.game.items.trinkets.LbcReactiveArtifacts;
import me.skywars2.game.items.trinkets.LbcReactiveTrinkets;
import me.skywars2.game.items.trinkets.LbcRegenerationBelt;
import me.skywars2.game.items.trinkets.LbcTraveller;
import me.skywars2.game.items.trinkets.LbcTrinkets;
import me.skywars2.game.items.wands.LbcAcidCorruption;
import me.skywars2.game.items.wands.LbcAdvancedSnow;
import me.skywars2.game.items.wands.LbcAir;
import me.skywars2.game.items.wands.LbcAwakenedAcid;
import me.skywars2.game.items.wands.LbcBabylon;
import me.skywars2.game.items.wands.LbcBabylonEffects;
import me.skywars2.game.items.wands.LbcBedrock;
import me.skywars2.game.items.wands.LbcBlaze;
import me.skywars2.game.items.wands.LbcBlind;
import me.skywars2.game.items.wands.LbcBolts;
import me.skywars2.game.items.wands.LbcConsuming;
import me.skywars2.game.items.wands.LbcDiamondifier;
import me.skywars2.game.items.wands.LbcEdibleSpells;
import me.skywars2.game.items.wands.LbcElectro;
import me.skywars2.game.items.wands.LbcElementalGrimoires;
import me.skywars2.game.items.wands.LbcEnderWiki;
import me.skywars2.game.items.wands.LbcExasperato;
import me.skywars2.game.items.wands.LbcExoperso;
import me.skywars2.game.items.wands.LbcFartus;
import me.skywars2.game.items.wands.LbcFevgaleaStar;
import me.skywars2.game.items.wands.LbcIceMaterials;
import me.skywars2.game.items.wands.LbcIceWand;
import me.skywars2.game.items.wands.LbcSnowferz;
import me.skywars2.game.items.wands.LbcKiuas;
import me.skywars2.game.items.wands.LbcLibraryRandom;
import me.skywars2.game.items.wands.LbcLibrarySpells;
import me.skywars2.game.items.wands.LbcMusicStaff;
import me.skywars2.game.items.wands.LbcNeutral;
import me.skywars2.game.items.wands.LbcPrism;
import me.skywars2.game.items.wands.LbcRuby;
import me.skywars2.game.items.wands.LbcSauvojen;
import me.skywars2.game.items.wands.LbcStone;
import me.skywars2.game.items.wands.LbcStonekivi;
import me.skywars2.game.items.wands.LbcTanner;
import me.skywars2.game.items.wands.LbcTeleport;
import me.skywars2.game.items.wands.LbcTerra;
import me.skywars2.game.items.wands.LbcUniwand;
import me.skywars2.game.items.wands.LbcVoidArcanum;
import me.skywars2.game.items.wands.LbcWands;
import me.skywars2.game.items.weapons.firearms.LbcAk47;
import me.skywars2.game.items.weapons.firearms.LbcLaserMinigun;
import me.skywars2.game.items.weapons.firearms.LbcMagnum;
import me.skywars2.game.items.weapons.firearms.LbcMinigunMovement;
import me.skywars2.game.items.weapons.firearms.LbcMobgun;
import me.skywars2.game.items.weapons.melee.LbcChargedSwords;
import me.skywars2.game.items.weapons.melee.LbcClassicMelee;
import me.skywars2.game.items.weapons.melee.LbcDeus;
import me.skywars2.game.items.weapons.melee.LbcDevilSword;
import me.skywars2.game.items.weapons.melee.LbcLifestealer;
import me.skywars2.game.items.weapons.melee.LbcMetalPipe;
import me.skywars2.game.items.weapons.melee.LbcNovemberLightsaberItems;
import me.skywars2.game.items.weapons.melee.LbcNovemberLightsabers;
import me.skywars2.game.items.weapons.melee.LbcPendingSwords;
import me.skywars2.game.items.weapons.melee.LbcSoulhunter;
import me.skywars2.game.items.weapons.melee.LbcVexSword;
import me.skywars2.game.items.weapons.ranged.LbcChargedBowItems;
import me.skywars2.game.items.weapons.ranged.LbcChargedBows;
import me.skywars2.game.items.weapons.ranged.LbcErecto;
import me.skywars2.game.items.weapons.ranged.LbcImbaCrossbows;
import me.skywars2.game.items.weapons.ranged.LbcMadokaBow;
import me.skywars2.game.items.weapons.ranged.LbcProjectileWeaponItems;
import me.skywars2.game.items.weapons.ranged.LbcQuiver;
import me.skywars2.game.items.weapons.ranged.LbcRifleZoom;
import me.skywars2.game.items.weapons.ranged.LbcShooters;
import me.skywars2.game.items.weapons.ranged.LbcShulkerBow;
import me.skywars2.game.items.weapons.ranged.LbcSpecialFireballItems;
import me.skywars2.game.items.weapons.ranged.LbcSpecialFireballs;
import me.skywars2.game.match.LbcMatchReset;
import me.skywars2.game.match.checkpoints.MatchSpellCheckpoint;
import me.skywars2.game.match.events.LbcAbsoluteCinema;
import me.skywars2.game.match.events.LbcApocalypseEvents;
import me.skywars2.game.match.events.LbcNukeEvent;
import me.skywars2.game.match.events.LbcOreshnik;
import me.skywars2.game.match.events.LbcPozdmanBot;
import me.skywars2.game.match.events.LbcRuneGlobals;
import me.skywars2.game.match.events.LbcSeasonalEvents;
import me.skywars2.game.match.events.LbcSkyHazards;
import me.skywars2.game.match.events.LbcSupernova;
import me.skywars2.game.match.events.NuclearVisuals;
import me.skywars2.game.modes.bedwars.LbcBedwarsArena;
import me.skywars2.game.modes.bedwars.LbcBedwarsRoleGuards;
import me.skywars2.game.modes.legacy.LbcBalance;
import me.skywars2.game.modes.legacy.LbcBalanceItems;
import me.skywars2.game.modes.legacy.LbcLegacyEffects;
import me.skywars2.game.modes.legacy.LbcLegacySlabs;
import me.skywars2.game.players.MatchOfflinePlayers;
import me.skywars2.game.players.inventory.LbcInventoryHazards;
import me.skywars2.game.players.inventory.LbcUseInteractions;
import me.skywars2.game.presentation.effects.BlackHoleVisuals;
import me.skywars2.game.presentation.effects.LbcRadarDisplays;
import me.skywars2.game.skills.LbcChampionSkill;
import me.skywars2.game.skills.LbcCombatRewards;
import me.skywars2.game.skills.LbcContainedSkills;
import me.skywars2.game.skills.LbcExpansionSkill;
import me.skywars2.game.skills.LbcGodClawSkill;
import me.skywars2.game.skills.LbcHakureiSkill;
import me.skywars2.game.skills.LbcMachinegunSkill;
import me.skywars2.game.skills.LbcManaVampireSkill;
import me.skywars2.game.skills.LbcPhoenixSkill;
import me.skywars2.game.skills.LbcPlanetoidSkill;
import me.skywars2.game.skills.LbcPsychblindSkill;
import me.skywars2.game.skills.LbcSkills;
import me.skywars2.game.skills.LbcStoneGolemSkill;
import me.skywars2.game.skills.LbcSymbioteSkill;
import me.skywars2.game.skills.LbcZeusSkill;
import me.skywars2.game.skills.clone.CloneActorStates;
import me.skywars2.game.skills.clone.LbcCloneSkills;
import me.skywars2.game.skills.clone.LbcDuplicating;
import me.skywars2.game.skills.kits.LbcClownItems;
import me.skywars2.game.skills.kits.LbcClownKit;
import me.skywars2.game.skills.witch.LbcGreed;
import me.skywars2.game.skills.witch.LbcWitchClaims;
import me.skywars2.game.skills.witch.LbcWitchGluttony;
import me.skywars2.game.skills.witch.LbcWitchIndolence;
import me.skywars2.game.skills.witch.LbcWitchLust;
import me.skywars2.game.skills.witch.LbcWitchPassives;
import me.skywars2.game.skills.witch.LbcWitchWrath;
import me.skywars2.game.world.maps.MapManager;
import me.skywars2.game.world.nexus.LbcNexusAcquisition;
import me.skywars2.game.world.nexus.LbcNexusClone;
import me.skywars2.game.world.nexus.LbcNexusCombat;
import me.skywars2.game.world.nexus.LbcNexusCompass;
import me.skywars2.game.world.nexus.LbcNexusEcology;
import me.skywars2.game.world.nexus.LbcNexusPulsar;
import me.skywars2.game.world.nexus.LbcNexusToolItems;
import me.skywars2.game.world.nexus.LbcNexusTools;
import me.skywars2.game.world.nexus.LbcNexusWireItems;
import me.skywars2.game.world.nexus.LbcNexusWires;
import me.skywars2.game.world.terrain.LbcBoba;
import me.skywars2.game.world.terrain.LbcConsumedBlock;
import me.skywars2.game.world.terrain.LbcCorruptedGlyphs;
import me.skywars2.game.world.terrain.LbcCunny;
import me.skywars2.game.world.terrain.LbcCunnyItems;
import me.skywars2.game.world.terrain.LbcCunnyTerrain;
import me.skywars2.game.world.terrain.LbcMagicBean;
import me.skywars2.game.world.terrain.LbcMalevich;
import me.skywars2.game.world.terrain.LbcMysticalTree;
import me.skywars2.game.world.terrain.LbcRailroad;
import eu.pb4.polymer.core.api.item.PolymerItem;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.LingeringPotionItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Native item callbacks and temporary item state, independent of the selected kit. */
public final class LbcItems {
    public static final Item ROCKET_BOOTS = registerRocketBoots();
    public static final Item ICE_SWORD = registerIceSword();
    public static final Item TERMIT = registerChemicalPotion("skywars2:termit", "termit");
    public static final Item SULFUR = registerChemicalPotion("skywars2:sulfur", "sulfur");
    public static final Item PHOSPHIN = registerChemicalPotion("skywars2:phosphin", "phosphin");
    public static final Item GREMUCH = registerChemicalPotion("skywars2:gremuch", "gremuch");

    /** Native superclass сохраняет бросок, расход, статистику, звук и создание lingering cloud. */
    private static final class ChemicalPotionItem extends LingeringPotionItem implements PolymerItem {
        ChemicalPotionItem(Properties properties) { super(properties); }
        @Override public Item getPolymerItem(ItemStack stack, PacketContext context) { return Items.LINGERING_POTION; }
    }

    private static Item registerChemicalPotion(String id, String nameKey) {
        var key = ResourceKey.create(Registries.ITEM, Identifier.parse(id));
        var properties = new Item.Properties().setId(key).stacksTo(1).overrideDescription(nameKey)
                .component(DataComponents.ITEM_MODEL, Identifier.parse("minecraft:lingering_potion"))
                .component(DataComponents.POTION_CONTENTS, chemicalContents(nameKey))
                .component(DataComponents.CUSTOM_NAME, Component.translatable(nameKey).withStyle(style->style.withItalic(false)))
                .component(DataComponents.POTION_DURATION_SCALE, 0.25f);
        return Registry.register(BuiltInRegistries.ITEM, key, new ChemicalPotionItem(properties));
    }

    private static PotionContents chemicalContents(String name){
        int color,amplifier;
        switch(name){
            case "termit" -> {color=3672329;amplifier=234;}
            case "sulfur" -> {color=16760906;amplifier=235;}
            case "phosphin" -> {color=10197915;amplifier=236;}
            case "gremuch" -> {color=16777215;amplifier=237;}
            default -> throw new IllegalArgumentException("Unknown chemical potion "+name);
        }
        return new PotionContents(java.util.Optional.empty(),java.util.Optional.of(color),
                List.of(new net.minecraft.world.effect.MobEffectInstance(MobEffects.RAID_OMEN,20,amplifier)),java.util.Optional.empty());
    }

    public static boolean isChemicalPotion(ItemStack stack) {
        if (stack.getItem() instanceof ChemicalPotionItem) return true;
        return chemicalAmplifier(stack.get(DataComponents.POTION_CONTENTS)) != 0;
    }

    public static int chemicalAmplifier(PotionContents contents) {
        if (contents != null) for (var effect : contents.getAllEffects()) {
            if (effect.is(MobEffects.RAID_OMEN) && effect.getAmplifier() >= 234 && effect.getAmplifier() <= 237)
                return effect.getAmplifier();
        }
        return 0;
    }

    private static Item registerRocketBoots() {
        var key = ResourceKey.create(Registries.ITEM, Identifier.parse("skywars2:rocket_boots"));
        // Базовые свойства прежних кольчужных ботинок; точное оформление выдачи остаётся в исходной loot table.
        var properties = new Item.Properties().setId(key)
                .humanoidArmor(ArmorMaterials.CHAINMAIL, ArmorType.BOOTS).rarity(Rarity.UNCOMMON)
                .overrideDescription("lbckit.21").durability(280)
                .component(DataComponents.EQUIPPABLE,net.minecraft.world.item.equipment.Equippable.builder(EquipmentSlot.FEET)
                        .setAsset(ResourceKey.create(net.minecraft.world.item.equipment.EquipmentAssets.ROOT_ID,Identifier.parse("lbc:rocket"))).build())
                .component(DataComponents.ITEM_MODEL, Identifier.parse("lbc:armors/rocket_boots"));
        // Третий аргумент обязателен: двухаргументный конструктор SimplePolymerItem скрывает custom item_model.
        return Registry.register(BuiltInRegistries.ITEM, key, new SimplePolymerItem(properties, Items.CHAINMAIL_BOOTS, true));
    }

    private static Item registerIceSword() {
        var key = ResourceKey.create(Registries.ITEM, Identifier.parse("skywars2:ice_sword"));
        // Обычные свойства железного меча остаются нативными; имя/lore выдаёт исходная loot table.
        var properties = new Item.Properties().setId(key).sword(ToolMaterial.IRON, 3, -2.4f)
                .overrideDescription("ice_sword")
                .component(DataComponents.ITEM_MODEL, Identifier.parse("lbc:icesword"));
        return Registry.register(BuiltInRegistries.ITEM, key, new SimplePolymerItem(properties, Items.IRON_SWORD, true));
    }

    public static boolean isIceSword(ItemStack stack) {
        // Перенесённая способность узнаётся по custom_data и сохраняет тип/оформление получателя.
        if (stack.is(ICE_SWORD)) return true;
        var data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.matchedBy(ICE_SWORD_DATA);
    }

    /** Preserve the same pre-hit equipment/role admission for native and direct-HP damage. */
    public boolean withIncomingDamageAttempt(ServerPlayer player,java.util.function.BooleanSupplier action) {
        return rainbowAura.withIncomingAttempt(player,()->reactiveTrinkets.withIncomingAttempt(player,()->stoneGolemSkill.withIncomingAttempt(player,()->reactiveSkills.withIncomingAttempt(player,()->incomingArtifacts.withIncomingAttempt(player,()->shulkerArmor.withIncomingAttempt(player,
                ()->armorSets.nanobots().withIncomingAttempt(player,()->armorSets.glass().withIncomingAttempt(player,
                        ()->armorSets.berserk().withIncomingAttempt(player,()->armorSets.techno().withIncomingAttempt(player,
                                ()->armorSets.chaos().withIncomingAttempt(player,action)))))))))));
    }

    /** Мечи используют свои триггеры; немагическая киберкатана работает и под антимагией. */
    public void damaged(LivingEntity victim, DamageSource source) {
        legacyEffects.staticCharge().damaged(victim);
        crocodildo.damaged(victim);
        if(victim instanceof ServerPlayer player)tmt.damaged(player);
        reactiveSkills.damaged(victim,source);
        LbcParasite.damaged(victim,source);
        grimoireRooms.damaged(victim);
        witchPassives.damaged(victim,source);
        shishEncounter.damaged(victim,source);shishEncounter.incoming(victim);
        armorSets.phantom().damaged(victim,source);
        armorSets.nyauwu().damaged(victim,source);
        stand.onAcceptedDamage(victim,source);
        summons.damaged(victim,source);
        syringe.damaged(victim,source);
        shooters.damaged(victim,source);
        sauvojen.meditation().damaged(victim,source);
        incomingArtifacts.damaged(victim,source);
        reactiveArtifacts.damaged(victim,source);
    }
    /** The legacy player_hurt_entity criterion includes contacts whose HP damage was resisted. */
    public void outgoingHit(LivingEntity victim, DamageSource source) {
        if(tmt.heldTraitsNeeded(source))tmt.withHeldTraits(source,()->LbcChaosRewardItems.damaged(game,victim,source));
        else LbcChaosRewardItems.damaged(game,victim,source);
        if(tmt.heldTraitsNeeded(source))tmt.withHeldTraits(source,()->{specialTools.melee(victim,source);cursedPumpkin.damaged(victim,source);});
        else {specialTools.melee(victim,source);cursedPumpkin.damaged(victim,source);}
        if(tmt.heldTraitsNeeded(source))tmt.withHeldTraits(source,()->heldMeleeOwners(victim,source));
        else heldMeleeOwners(victim,source);
        if(tmt.heldTraitsNeeded(source))tmt.withHeldTraits(source,()->heldMeleeTail(victim,source));
        else heldMeleeTail(victim,source);
        if(source.getEntity() instanceof ServerPlayer owner)tmt.withHeldTraits(source,()->fartus.melee(owner,victim,source));
        tmt.withHeldTraits(source,()->wtf.melee(victim,source));
    }
    private void heldMeleeOwners(LivingEntity victim,DamageSource source){
        me.skywars2.game.items.weapons.melee.LbcFatherFrostStaff.hit(game,victim,source);
        fevgaleaStar.damaged(victim,source);
        chargedSwords.damaged(victim,source);
        karaSlabs.damaged(victim,source);
        classicMelee.damaged(victim,source);
        metalPipe.damaged(victim,source);thrownUtilities.damaged(victim,source);
        devilSword.damaged(victim,source);
        pendingCombat.damaged(victim,source);
        pendingSwords.damaged(victim,source);
    }
    /** Private item actions only: no fabricated damage receipt, player skill or kill event. */
    public void tmtMelee(ServerPlayer owner,LivingEntity victim,DamageSource source){
        if(!wands.projectileTarget(owner,victim,true))return;
        LbcChaosRewardItems.damaged(game,victim,source);specialTools.melee(victim,source);
        cursedPumpkin.damaged(victim,source);heldMeleeOwners(victim,source);heldMeleeTail(victim,source);
        fartus.melee(owner,victim,source);wtf.melee(victim,source);
    }
    private void heldMeleeTail(LivingEntity victim,DamageSource source){
        if (!game.playing() && !debugItemUseWindow() || !inArena(victim) || LbcDamage.isArrowDamage(source)
                || !(source.getEntity() instanceof ServerPlayer owner) || !LbcDamage.isMeleeAttack(source,owner) || !active(owner)
                || !owner.isAlive() || !inArena(owner)) return;
        var held = owner.getMainHandItem();
        boolean iceSword = isIceSword(held), terraSword = LbcTerra.isSword(held), katana=LbcElectro.isAnyKatana(held);
        // Дешёвый отбор предмета предшествует пространственной проверке подавления магии.
        if (!iceSword && !terraSword && !katana) return;
        if (katana) { electro.damaged(owner, source); return; }
        if (magic.suppressed(owner)) return;
        if (iceSword) frost.hitTargets(owner);
    }

    /** Загружаем регистрацию до freeze реестров и чтения loot tables, а не при первом обращении к предмету. */
    public static void register() { LbcAllItemPools.register();LbcTmtAmmoPayloads.register();LbcTmtItems.register();LbcUtilityItems.register();LbcProjectileWeaponItems.register();LbcSpecialArtifactItems.register();LbcTouhouItems.register();LbcAccessoryItems.register();LbcSpecialFireballItems.register();LbcLegacySlabs.register();LbcBucksTrader.register();LbcNamedFoodItems.register();LbcImbaCrossbows.register();LbcImbaRecursionItems.register();LbcImbaPlaceableItems.register();LbcImbaFollowupItems.register();LbcImbaToolItems.register();LbcImbaNativeItems.register();LbcHomingArrows.register();LbcKapusta.register();LbcCrocodildoItems.register();LbcPumpkinatorItem.register();LbcWoolTrailItems.register();LbcThrownUtilities.register();LbcImbaTerrainUtilities.register();LbcImbaTeleporterItem.register();LbcGodDiceItem.register();LbcWhiteArrowItem.register();LbcConsumedBlock.register();LbcImbaAxeItem.register();LbcMellstroyMaskItem.register();LbcCunnyItems.register();LbcCunnyTerrain.register();LbcOreshnik.registerTicket();LbcBridgeBuilderItem.register();LbcBadAppleItem.register();LbcPsychblindSkill.register(); LbcExpansionSkill.register();LbcGodClawSkill.register();LbcBulkLoot.register(); me.skywars2.game.genie.GenieItems.register(); GenieCombat.register(); EnchantmentRules.register(); LbcSkills.register(); LbcClouds.register(); LbcPrism.register(); LbcAcidCorruption.register(); LbcIceWand.register(); LbcVoidArcanum.register(); LbcDefensiveArcanums.register(); LbcBabylon.register(); LbcFartus.register(); LbcHalloweenWind.register(); LbcSoulhunter.register(); LbcSoulless.register(); LbcDanmaku.register(); LbcElementalGrimoires.register(); LbcLibrarySpells.register(); LbcUniwand.register(); LbcMechanicalItems.register(); LbcClassicMelee.register(); LbcGadgetItems.register(); LbcKitUtilityItems.register(); LbcClownItems.register(); LbcPursuitItems.register(); LbcPills.register(); LbcLuckyBlocks.register(); LbcEternalWealthItems.register(); LbcNexusWireItems.register(); LbcNexusToolItems.register(); LbcNexusTools.register(); LbcNexusPulsar.register(); LbcNexusEcology.register(); LbcNexusClone.register(); LbcSupernova.register(); LbcNukeEvent.registerLegacyTicket(); LbcChargedBowItems.register(); LbcBalanceItems.register(); LbcNovemberLightsaberItems.register();LbcPozdmanBot.register();LbcCursedPumpkinItems.register(); LbcNexusAcquisition.register(); LbcNexusWires.register(); LbcFamilyDropItems.register(); LbcBouncingPoop.register(); LbcSteampunkHook.register(); LbcGrimoireBoss.register(); LbcGrimoireRooms.register(); LbcSummonerItems.register(); LbcSyringe.register(); LbcCommunism.register(); LbcSpecialTools.register(); LbcSheep.register(); LbcHedgehogItems.register(); LbcWtf.register(); LbcIceMaterials.register(); LbcCorruptedGlyphs.register(); LbcTrinkets.register(); LbcFrost.register(); LbcMagic.register(); LbcMana.register(); LbcWands.register();LbcMusicStaff.register();me.skywars2.game.items.gadgets.LbcSantaContract.register();me.skywars2.game.entities.mobs.summons.LbcChristmasDonkey.register();me.skywars2.game.entities.mobs.summons.LbcChristmasSnowman.register();LbcRewardToolItems.register(); LbcLifestealer.register(); LbcFpvDrone.register(); LbcMobgun.register(); LbcTerra.register(); LbcFevgaleaStar.register(); LbcChargedSwords.register(); LbcKaraSlabs.register(); LbcShooters.register(); LbcLaserMinigun.register(); LbcAk47.register(); LbcVexSword.register(); LbcSpecialEggs.register(); LbcHohlopitek.register(); LbcMagnum.register(); LbcGovnomet.register(); LbcStand.register(); LbcKfcFood.register(); LbcOreshek.register(); LbcKfcRewards.register(); LbcReforgeMachineItem.register(); LbcHelicopterTriggerItem.register(); LbcChestDropItem.register(); LbcTntDropItem.register(); LbcCreeperDropItem.register(); LbcCageDropItem.register(); LbcHoleDropItem.register(); LbcCorrosionDropItem.register(); LbcZombieTntDropItem.register(); LbcFallingNetheriteDropItem.register(); LbcHomeItems.register(); LbcScareDropItem.register(); LbcLuckyPigDropItem.register(); LbcLevitationDropItem.register(); LbcLibraryDropItem.register(); LbcBeeDropItem.register(); LbcOpAnvilDropItem.register(); LbcSlabDropItem.register(); LbcFeedbackDropItem.register(); LbcCreatureDropItem.register(); LbcPotionSpawnerDropItem.register(); LbcIslandDropItem.register(); LbcDroneDropItem.register(); LbcAntDropItem.register(); LbcElectro.register(); LbcExasperato.register(); LbcExoperso.register(); LbcStone.register(); LbcBlind.register(); LbcPsycho.register(); LbcAir.register(); LbcTeleport.register(); LbcRuby.register(); LbcBolts.register(); LbcAcademy.register(); LbcTanner.register(); LbcKiuas.register(); }

    private static final CompoundTag BROKEN_TOTEM = new CompoundTag();
    private static final CompoundTag DYNAMITE = new CompoundTag();
    private static final CompoundTag ICE_SWORD_DATA = new CompoundTag();
    private record NanoAttributes(double maxHealth, double armor, double toughness) {}
    static {
        BROKEN_TOTEM.putInt("broken_totem", 1);
        DYNAMITE.putInt("special", 1);
        DYNAMITE.putInt("dynamite", 1);
        ICE_SWORD_DATA.putInt("icesword", 1);
    }
    private record Rotation(int yaw, int pitch) {}
    private static final Rotation ZERO_ROTATION = new Rotation(0, 0);
    private static final class TurnCurse {
        final ServerPlayer owner;
        int remaining;
        boolean retainedOffline;
        TurnCurse(ServerPlayer owner) { this.owner = owner; }
    }
    private final GameController game;
    private final LbcRadarDisplays radar;
    private final LbcClouds clouds;
    private final LbcTrinkets trinkets;
    private final LbcReactiveTrinkets reactiveTrinkets;
    private final LbcRainbowAura rainbowAura;
    private final LbcPsychblindSkill psychblindSkill;
    private final LbcProjectileLevelups projectileLevelups;
    private final LbcBadApple badApple;
    private final LbcBridgeBuilder bridgeBuilder;
    private final LbcImbaAxe imbaAxe;
    private final LbcMellstroy mellstroy;
    private final LbcMellstroyCrafting mellstroyCrafting;
    private final LbcCunny cunny;
    private final LbcCunnyTerrain cunnyTerrain;
    private final LbcImbaTerrainUtilities imbaTerrainUtilities;
    private final LbcWhiteArrows whiteArrows;
    private final LbcImbaShovel imbaShovel;
    private final LbcImbaHoe imbaHoe;
    private final LbcImbaPickaxe imbaPickaxe;
    private final LbcDiamondifier diamondifier;
    private final LbcMysticalTree mysticalTree;
    private final LbcRailroad railroad;
    private final LbcFunnyTnt funnyTnt;
    private final LbcDeltaTnt deltaTnt;
    private final LbcHomingArrows homingArrows;
    private final LbcKapusta kapusta;
    private final LbcPumpkinator pumpkinator;
    private final LbcThrownUtilities thrownUtilities;
    private final LbcAbsoluteCinema cinema;
    private final LbcPhoenixSkill phoenix;
    private final LbcCosmetics cosmetics;
    private final LbcTrinketArrows trinketArrows;
    private final LbcShulkerBow shulkerBow;
    private final LbcMadokaBow madokaBow;
    private final LbcFrost frost;
    private final LbcMagic magic;
    private final LbcMana mana;
    private final LbcTerra terra;
    private final LbcWands wands;
    private final LbcTmtRuntime tmt;
    private final LbcPrism prism;
    private final LbcAwakenedAcid awakenedAcid;
    private final LbcErecto erecto;
    private final LbcDefensiveArcanums defensiveArcanums;
    private final LbcBabylon babylon;
    private final LbcFartus fartus;
    private final LbcHalloweenWind halloweenWind;
    private final LbcSoulhunter soulhunter;
    private final LbcSoulless soulless;
    private final LbcDanmaku danmaku;
    private final LbcMusicStaff musicStaff;
    private final me.skywars2.game.match.events.LbcNewYearEvent newYear;
    private final me.skywars2.game.items.gadgets.LbcSantaContract santaContract;
    private final me.skywars2.game.entities.mobs.summons.LbcChristmasDonkey christmasDonkey;
    private final me.skywars2.game.entities.mobs.summons.LbcChristmasSnowman christmasSnowman;
    private final me.skywars2.game.genie.GenieService genie;
    private final LbcSauvojen sauvojen;
    private final LbcFevgaleaStar fevgaleaStar;
    private final LbcChargedSwords chargedSwords;
    private final LbcKaraSlabs karaSlabs;
    private final LbcClassicMelee classicMelee;
    private final LbcDevilSword devilSword;
    private final LbcPendingCombat pendingCombat;
    private final LbcPendingSwords pendingSwords;
    private final LbcIncomingArtifacts incomingArtifacts;
    private final me.skywars2.game.items.wands.LbcTinyWandInteractions tinyWands;
    private final LbcReactiveArtifacts reactiveArtifacts;
    private final LbcJumpArtifacts jumpArtifacts;
    private final LbcTraveller traveller;
    private final LbcPopit popit;
    private final LbcOrdinaryAccessories ordinaryAccessories;
    private final LbcArmorSets armorSets;
    private final LbcChaosTraps chaosTraps;
    private final LbcSpellSource spellSources;
    private final LbcApocalypseEvents apocalypseEvents;
    private final LbcApocalypseActors apocalypseActors;
    private final LbcShishEncounter shishEncounter;
    private final LbcWitchPassives witchPassives;
    private final LbcWitchClaims witchClaims;
    private final LbcWitchLust witchLust;
    private final LbcWitchWrath witchWrath;
    private final LbcWitchGluttony witchGluttony;
    private final LbcWitchIndolence witchIndolence;
    private final LbcIndolenceFingers indolenceFingers;
    private final LbcFpvDrone fpvDrone;
    private final LbcChaosTrapActors chaosTrapActors;
    private final LbcSauvojenBoss sauvojenBoss;
    private final LbcInfinity infinity;
    private final LbcAimbobRewards aimbobRewards;
    private final LbcMagicBean magicBean;
    private final LbcAttributeFood attributeFood;
    private final LbcEdibleSpells edibleSpells;
    private final LbcFoodStatuses foodStatuses;
    private final LbcNukeEvent nukeEvent;
    private final LbcNamedFoods namedFoods;
    private final LbcFoodLifecycle foodLifecycle;
    private final LbcOreshek oreshek;
    private final LbcLegacyEffects legacyEffects;
    private final OwnedEffectLayers ownedEffects=new OwnedEffectLayers();
    private final LbcShulkerArmor shulkerArmor;
    private final LbcInventoryHazards inventoryHazards;
    private final LbcEternalWealth eternalWealth;
    private final LbcNexusWires nexusWires;
    private final LbcNexusCompass nexusCompass;
    private final LbcNexusTools nexusTools;
    private final LbcNexusCombat nexusCombat;
    private final LbcNexusAcquisition nexusAcquisition;
    private final LbcSupernova supernova;
    private final LbcChargedBows chargedBows;
    private final LbcBalance balance;
    private final LbcNovemberLightsabers lightsabers;
    private final LbcSeasonalEvents seasonal;
    private final LbcPozdmanBot pozdmanBot;
    private final LbcCursedPumpkin cursedPumpkin;
    private final LbcCannedFood cannedFood;
    private final LbcDeathCompass deathCompass;
    private final LbcMalevich malevich;
    private final LbcMetalPipe metalPipe;
    private final LbcMoiseiBoots moiseiBoots;
    private final LbcRegenerationBelt regenerationBelt;
    private final LbcQuiver quiver;
    private final LbcSheep sheep;
    private final LbcPolymorph polymorph;
    private final LbcHedgehog hedgehog;
    private final LbcGodHedgehog godHedgehog;
    private final LbcHedgehogSpikes hedgehogSpikes;
    private final LbcHedgehogDimensions hedgehogDimensions;
    private final LbcWtf wtf;
    private final LbcBabylonEffects babylonEffects;
    private final LbcVoidArcanum voidArcanum;
    private final LbcIceWand iceWand;
    private final LbcSnowferz snowferz;
    private final LbcIceMaterials iceMaterials;
    private final LbcAcidCorruption acidCorruption;
    private final LbcCorruptedGlyphs corruptedGlyphs;
    private final LbcGaycasterAcademy gaycasterAcademy;
    private final LbcAdvancedSnow advancedSnow;
    private final LbcEnderWiki enderWiki;
    private final LbcLibraryRandom libraryRandom;
    private final LbcNeutral neutral;
    private final LbcNyauwuCrafting nyauwuCrafting;
    private final LbcBloodConfuse bloodConfuse;
    private final LbcEvokerBass evokerBass;
    private final LbcLifestealer lifestealer;
    private final LbcMobgun mobgun;
    private final LbcStonekivi stonekivi;
    private final LbcTanner tanner;
    private final LbcKiuas kiuas;
    private final LbcBlaze blaze;
    private final LbcPsycho psycho;
    private final LbcSummons summons;
    private final LbcSyringe syringe;
    private final LbcCommunism communism;
    private final LbcSpecialTools specialTools;
    private final LbcTotems totems;
    private final LbcHoming homing;
    private final LbcBolts bolts;
    private final LbcLightningAcquisition lightningAcquisition;
    private final LbcShooters shooters;
    private final LbcLaserMinigun laserMinigun;
    private final LbcAk47 ak47;
    private final LbcVexSword vexSword;
    private final LbcMagnum magnum;
    private final LbcRifleZoom rifleZoom;
    private final LbcGovnomet govnomet;
    private final LbcStand stand;
    private final LbcTimeStop timeStop;
    private final NuclearVisuals nuclearVisuals;
    private final BlackHoleVisuals blackHoleVisuals;
    private final LbcKfcFood kfcFood;
    private final LbcKfcRewards kfcRewards;
    private final LbcHelicopterEncounter helicopterEncounter;
    private final LbcCrocodildo crocodildo;
    private final LbcSpecialDrops specialDrops;
    private final LbcFamilyDrops familyDrops;
    private final LbcTeleportGadgets teleportGadgets;
    private final LbcLuckyPigs luckyPigs;
    private final LbcEnzanDrop enzanDrop;
    private final LbcLibraryDrop libraryDrop;
    private final LbcBeeDrop beeDrops;
    private final LbcOpAnvilDrop opAnvilDrops;
    private final LbcSlabDrops slabDrops;
    private final LbcFeedbackDrops feedbackDrops;
    private final LbcCreatureDrops creatureDrops;
    private final LbcPotionSpawnerDrops potionSpawnerDrops;
    private final LbcIslandDrops islandDrops;
    private final LbcPortalDrops portalDrops;
    private final LbcLuckyRoomDrops luckyRoomDrops;
    private final LbcPisaDrops pisaDrops;
    private final LbcAntigravity antigravity;
    private final LbcUltraponos ultraponos;
    private final LbcReactive reactive;
    private final LbcTransformator transformator;
    private final LbcStalin stalin;
    private final LbcSkyHazards skyHazards;
    private final LbcDroneDrops droneDrops;
    private final LbcHohlopitek hohlopitek;
    private final LbcAntDrops antDrops;
    private final LbcTntDrops tntDrops;
    private final LbcCreeperDrops creeperDrops;
    private final LbcCageDrops cageDrops;
    private final LbcHoleDrops holeDrops;
    private final LbcCorrosionDrops corrosionDrops;
    private final LbcZombieTntDrops zombieTntDrops;
    private final LbcFallingNetheriteDrops fallingNetheriteDrops;
    private final LbcHomes homes;
    private final LbcElectro electro;
    private final ProjectileLifetimes lifetimes;
    private final LbcExasperato exasperato;
    private final LbcExoperso exoperso;
    private final LbcStone stone;
    private final LbcBedrock bedrock;
    private final LbcBlind blind;
    private final LbcAir air;
    private final LbcTeleport teleport;
    private final LbcRuby ruby;
    private final LbcConsuming consuming;
    private final LbcDuplicating duplicating;
    private final LbcAcademy academy;
    private final LbcIndirectKills indirectKills;
    private record HudState(UUID source,Component content,int sentAt) { }
    private final Map<UUID,HudState> hudStates=new HashMap<>();
    private String entityEpochTag = newEntityEpochTag();
    private final Map<UUID, TurnCurse> turnCurses = new HashMap<>();
    // Source rotation storage survives curse expiry/death; bound its lifetime to this match.
    private final Map<UUID, Rotation> rotations = new HashMap<>();
    private final ArrayList<TurnCurse> tickBatch = new ArrayList<>();
    private final LbcSpecialFireballs specialFireballs;
    private final LbcLegacySlabs legacySlabs;
    public LbcLegacySlabs legacySlabs(){return legacySlabs;}
    private final LbcAllItemPools allItemPools;
    public LbcAllItemPools allItemPools(){return allItemPools;}
    private final LbcSteampunkRocket steampunkRocket;
    private final LbcTrollBox trollBox;
    public LbcSteampunkRocket steampunkRocket(){return steampunkRocket;}
    public LbcTrollBox trollBox(){return trollBox;}
    private final LbcBucksTrader bucksTrader;
    public LbcBucksTrader bucksTrader(){return bucksTrader;}
    public LbcSpecialFireballs specialFireballs(){return specialFireballs;}
    private final LbcLooseRewards looseRewards;
    private final LbcRasengan rasengan;
    private final LbcImbaRunes imbaRunes;
    private final LbcBoba boba;
    private final LbcGrimoireDungeon grimoireDungeon;
    private final LbcGrimoireRooms grimoireRooms;
    private final LbcGrimoireBoss grimoireBoss;
    private final LbcUniwand uniwand;
    private final LbcSteampunkBreaker steampunkBreaker;
    private final LbcClownKit clownKit;
    private final LbcGaaraPot gaaraPot;
    private final LbcBouncingPoop bouncingPoop;
    private final LbcDeus deus;
    private final LbcPills pills;
    public LbcPills pills(){return pills;}
    private final LbcGovnomancer govnomancer;
    private final LbcReactiveSkills reactiveSkills;
    private final LbcContainedSkills containedSkills;
    private final LbcCombatRewards combatRewards;
    private final LbcMachinegunSkill machinegunSkill;
    private final LbcZeusSkill zeusSkill;
    private final LbcSymbioteSkill symbioteSkill;
    private final LbcCloneSkills cloneSkills;
    private final LbcPlanetoidSkill planetoidSkill;
    private final LbcExpansionSkill expansionSkill;
    private final LbcHakureiSkill hakureiSkill;
    private final LbcTouhouCollectibles touhouCollectibles;
    private final LbcGodClawSkill godClaw;
    private final LbcChampionSkill championSkill;
    private final LbcManaVampireSkill manaVampireSkill;
    private final LbcStoneGolemSkill stoneGolemSkill;
    private final LbcFallingHedgehogs fallingHedgehogs;
    public LbcDeus deus(){return deus;}
    public LbcGovnomancer govnomancer(){return govnomancer;}
    public LbcReactiveSkills reactiveSkills(){return reactiveSkills;}
    public LbcContainedSkills containedSkills(){return containedSkills;}
    public LbcCombatRewards combatRewards(){return combatRewards;}
    public LbcMachinegunSkill machinegunSkill(){return machinegunSkill;}
    public LbcZeusSkill zeusSkill(){return zeusSkill;}
    public LbcSymbioteSkill symbioteSkill(){return symbioteSkill;}
    public LbcCloneSkills cloneSkills(){return cloneSkills;}
    public LbcPlanetoidSkill planetoidSkill(){return planetoidSkill;}
    public LbcExpansionSkill expansionSkill(){return expansionSkill;}
    public LbcHakureiSkill hakureiSkill(){return hakureiSkill;}
    public LbcTouhouCollectibles touhouCollectibles(){return touhouCollectibles;}
    public LbcGodClawSkill godClaw(){return godClaw;}
    public LbcChampionSkill championSkill(){return championSkill;}
    public LbcManaVampireSkill manaVampireSkill(){return manaVampireSkill;}
    public LbcStoneGolemSkill stoneGolemSkill(){return stoneGolemSkill;}
    public LbcFallingHedgehogs fallingHedgehogs(){return fallingHedgehogs;}
    public LbcBouncingPoop bouncingPoop(){return bouncingPoop;}
    public LbcClownKit clownKit(){return clownKit;}
    public LbcGaaraPot gaaraPot(){return gaaraPot;}
    private final LbcSteampunkGlove steampunkGlove;
    private final LbcSteampunkHook steampunkHook;
    public LbcSteampunkBreaker steampunkBreaker(){return steampunkBreaker;}
    public LbcSteampunkGlove steampunkGlove(){return steampunkGlove;}
    public LbcSteampunkHook steampunkHook(){return steampunkHook;}
    public LbcGrimoireDungeon grimoireDungeon(){return grimoireDungeon;}
    public LbcGrimoireRooms grimoireRooms(){return grimoireRooms;}
    public LbcGrimoireBoss grimoireBoss(){return grimoireBoss;}
    public LbcUniwand uniwand(){return uniwand;}
    public LbcBoba boba(){return boba;}
    public LbcRasengan rasengan(){return rasengan;}
    public LbcImbaRunes imbaRunes(){return imbaRunes;}
    public LbcLooseRewards looseRewards(){return looseRewards;}
    private final Set<Snowball> pendingThrows = new LinkedHashSet<>();
    private final Set<PrimedTnt> dynamites = new LinkedHashSet<>();
    private final Set<Marker> nanoTraps = new LinkedHashSet<>();
    private final Map<UUID, NanoAttributes> originalNanoAttributes = new HashMap<>();
    private final ArrayList<Entity> entityBatch = new ArrayList<>();
    private final ArrayList<Marker> markerBatch = new ArrayList<>();
    private final Set<Marker> nearbyTraps = new LinkedHashSet<>();
    private static final int ROCKET_CHARGE_TICKS = 300;
    private static final class RocketState {
        final ServerPlayer owner;
        int jumps = 3;
        long nextCharge;
        long restoredChargeDelay=-1;
        boolean retainedOffline;
        boolean initialCharging;
        RocketState(ServerPlayer owner) { this.owner = owner; }
    }
    private final Map<UUID, RocketState> rockets = new HashMap<>();
    private final Set<RocketState> rechargingRockets = new LinkedHashSet<>();
    private final ArrayList<RocketState> rocketBatch = new ArrayList<>();
    private final Set<ItemEntity> rocketCraftDrops = new LinkedHashSet<>();

    /** Сохраняем распознавание старого Paper PDC; обычный glider не становится ракетной способностью. */
    public static boolean isRocketBoots(ItemStack stack) {
        if(stack.is(ROCKET_BOOTS))return true;
        if(LbcTmtItems.matches(stack))return LbcTmtPassiveQueries.rocketFeet(stack);
        if(ItemData.intValue(stack,"explosive_feets",0)==1)return true;
        if(!ItemData.contains(stack,"PublicBukkitValues"))return false;
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (stack.isEmpty() || data == null) return false;
        CompoundTag tag = data.copyTag();
        if (tag.getIntOr("explosive_feets", 0) == 1) return true;
        CompoundTag pdc = tag.getCompoundOrEmpty("PublicBukkitValues");
        return rocketPdc(pdc, "lws:item", "lws:type", "lws:additionals", "lws:glider")
                || rocketPdc(pdc, "luckywars:item", "luckywars:type", "luckywars:additionals", "luckywars:glider")
                || rocketPdc(pdc, "lucky_wars:item", "lucky_wars:type", "lucky_wars:additionals", "lucky_wars:glider");
    }

    private static boolean rocketPdc(CompoundTag pdc, String item, String type, String additional, String glider) {
        if (pdc.getCompound(glider).isPresent()) return true;
        CompoundTag nested = pdc.getCompoundOrEmpty(item);
        if (rocketType(nested.getStringOr(type, ""))) return true;
        for (String key : List.of(additional, "minecraft:additionals")) {
            if (rocketType(nested.getStringOr(key, ""))) return true;
            var values = nested.getListOrEmpty(key);
            for (int index = 0; index < values.size(); index++) {
                if (rocketType(values.getStringOr(index, ""))) return true;
            }
        }
        return false;
    }

    private static boolean rocketType(String type) {
        return type.equalsIgnoreCase("rocket_armor") || type.equalsIgnoreCase("rocketarmor") || type.equalsIgnoreCase("rocket");
    }

    public void startRocketKit(ServerPlayer player) {
        var state=new RocketState(player);
        state.jumps=0;
        state.initialCharging=true;
        var previous=rockets.put(player.getUUID(),state);
        if(previous!=null)rechargingRockets.remove(previous);
        scheduleRocketCharge(state,game.server().getTickCount());
    }

    private void scheduleRocketCharge(RocketState state,int now) {
        scheduleRocketCharge(state, now, ROCKET_CHARGE_TICKS);
    }

    private void scheduleRocketCharge(RocketState state, int now, int remaining) {
        state.nextCharge=(long)now+remaining+1;
        rechargingRockets.add(state);
    }

    /** onEquipItem бывает вызван до записи слота: изменяем переданный новый стек, не читаем старые ноги. */
    public void rocketEquipment(ServerPlayer player, ItemStack boots) {
        // Login may load equipment before the retained ability is rebound to this new body.
        var retained=rockets.get(player.getUUID());
        if(retained!=null&&retained.retainedOffline&&retained.owner!=player)return;
        if(isRocketBoots(boots))syncRocketGlider(boots,false);
        if (!active(player) || !isRocketBoots(boots)) {
            if (!active(player) || retained==null || !retained.initialCharging) resetRocket(player);
            return;
        }
        RocketState state = rockets.computeIfAbsent(player.getUUID(), ignored -> new RocketState(player));
        syncRocketGlider(boots, state.jumps > 0);
        rocketHud(state);
    }

    private static void syncRocketGlider(ItemStack boots, boolean available) {
        // Migrate saved boots too: jumping is native input, never an Elytra surrogate.
        if(!LbcTmtItems.matches(boots)&&boots.has(DataComponents.GLIDER))boots.remove(DataComponents.GLIDER);
    }

    /** A rising edge of accepted logical jump input; holding jump never re-enters this action. */
    public boolean rocketJumpPressed(ServerPlayer player) {
        if(!active(player)||player.onGround()||player.isInWater()||player.isInLava()
                ||player.isPassenger()||player.getAbilities().flying||player.isFallFlying()
                ||player.hasEffect(MobEffects.LEVITATION)||actionsBlocked(player))return false;
        ItemStack boots=player.getItemBySlot(EquipmentSlot.FEET);
        if(!isRocketBoots(boots))return false;
        RocketState state=rockets.computeIfAbsent(player.getUUID(),ignored->new RocketState(player));
        boolean stopped=magic.mechanismSuppressedAt(player.level(),player.position())
                ||!player.level().getEntitiesOfClass(Marker.class,new AABB(player.position(),player.position()).inflate(20),
                    marker->marker.entityTags().contains("stopper")).isEmpty();
        if(stopped||state.jumps==0)return false;
        state.jumps--;
        if(state.nextCharge==0)scheduleRocketCharge(state,game.server().getTickCount());
        syncRocketGlider(boots,false);
        Vec3 velocity=player.getDeltaMovement(),direction=player.getLookAngle();
        double y=velocity.y>0?velocity.y+.5:direction.y<0?.5:velocity.y;
        player.setDeltaMovement(new Vec3(velocity.x,y,velocity.z).add(direction));
        player.connection.send(new ClientboundSetEntityMotionPacket(player));
        player.level().sendParticles(ParticleTypes.EXPLOSION,player.getX(),player.getY(),player.getZ(),1,0,0,0,1);
        player.level().sendParticles(ParticleTypes.FLAME,player.getX(),player.getY(),player.getZ(),10,.5,.5,.5,1);
        player.level().playSound(null,player.getX(),player.getY(),player.getZ(),SoundEvents.GENERIC_EXPLODE.value(),SoundSource.PLAYERS,1.5F,2F);
        rocketHud(state);return true;
    }

    public int rocketJumps(ServerPlayer player) {

        var state = rockets.get(player.getUUID());

        return state == null ? 0 : state.jumps;

    }



    public int rocketCooldownTicks(ServerPlayer player) {

        var state = rockets.get(player.getUUID());

        return state == null || state.nextCharge == 0 ? 0
                : (int)Math.clamp(state.nextCharge - game.server().getTickCount() - 1, 0, Integer.MAX_VALUE);

    }



    private RocketState scriptRocketState(ServerPlayer player) {
        var state = rockets.get(player.getUUID());
        if (state == null || state.owner != player || state.retainedOffline || !active(player) || !player.isAlive()
                || !(state.initialCharging || isRocketBoots(player.getItemBySlot(EquipmentSlot.FEET)))) return null;
        return state;
    }

    public Integer scriptRocketJumps(ServerPlayer player) {
        var state = scriptRocketState(player);
        return state == null ? null : state.jumps;
    }

    public Integer scriptRocketCooldown(ServerPlayer player) {
        return scriptRocketState(player) == null ? null : rocketCooldownTicks(player);
    }

    public void scriptRocketJumps(ServerPlayer player, int count) {
        var state = scriptRocketState(player);
        if (state == null) return;
        state.jumps = Math.max(0, count);
        if (state.jumps >= 3) {
            state.nextCharge = 0;
            state.initialCharging = false;
            rechargingRockets.remove(state);
        } else if (state.nextCharge == 0) {
            scheduleRocketCharge(state, game.server().getTickCount());
        }
        rocketHud(state);
    }

    public void scriptRocketCooldown(ServerPlayer player, int ticks) {
        var state = scriptRocketState(player);
        if (state == null) return;
        scheduleRocketCharge(state, game.server().getTickCount(), Math.max(0, ticks));
        rocketHud(state);
    }

    private void rocketHud(RocketState state) {
        refreshHud(state.owner);
    }
    private Component rocketHudComponent(RocketState state) {
        // Исходная строка CoreUiElements: четыре пробела, glyph E173, белые числа, без нового текста.
        return Component.literal("    \uE173 ").withStyle(style -> style.withItalic(false))
                .append(Component.literal(Integer.toString(state.jumps)).withStyle(ChatFormatting.WHITE))
                .append(" - ").append(Component.literal(Long.toString((rocketCooldownTicks(state.owner) + 19L) / 20))
                        .withStyle(ChatFormatting.WHITE));
    }
    /** Ported entries follow ui/get_data, charging and cooldown order; read native counters only. */
    MutableComponent hud(ServerPlayer source) {
        if(game.balanceLegacy())return Component.empty();
        var component=Component.empty().append(mana.hud(source));
        component.append(nexusCompass.hud(source));hudCooldown(component,nexusTools.cooldown(source));
        if(magic.beaconSuppressed(source.position()))
            component.append(Component.literal(" \uE175").withColor(0x4e5c24));
        if(magic.mechanismSuppressed(source))
            component.append(Component.literal(" \uE176").withColor(0x4e5c24));
        int cold=frost.cold(source), frozen=frost.frozenSeconds(source);
        if(cold>0) component.append(Component.literal("  \uE137 \u00a7fx")).append(Component.literal(Integer.toString(cold)).withStyle(ChatFormatting.RED));
        hudPositive(component,"  \uE138 ",frozen,ChatFormatting.RED);
        hudPositive(component,"  \uE20A ",hudSeconds(snowferz().blizzardTicks(source)),ChatFormatting.AQUA);
        hudPositive(component,"  \uE139 ",babylonEffects.queued(source,110),ChatFormatting.RED);
        hudPositive(component,"  \uE144 ",quiver.queued(source,102),ChatFormatting.RED);
        hudPositive(component,"  \uE145 ",quiver.queued(source,103),ChatFormatting.RED);
        hudPositive(component,"  \uE147 ",quiver.queued(source,112),ChatFormatting.RED);
        hudPositive(component,"  \uE148 ",quiver.queued(source,113),ChatFormatting.RED);
        component.append(fartus.hud(source));
        component.append(halloweenWind.hud(source));
        component.append(soulhunter.hud(source));
        component.append(specialTools.hud(source));
        component.append(soulless.hud(source));
        component.append(danmaku.hud(source));
        hudPositive(component,"  \uE163 ",babylonEffects.queued(source,101),ChatFormatting.RED);
        hudPositive(component,"  \uE164 ",babylonEffects.queued(source,109),ChatFormatting.RED);
        if(heldArrowWeapon(source)) {
            // The source uses /clear ... 0: native counting-only includes crafting slots and cursor, without mutation.
            int arrows=source.getInventory().clearOrCountMatchingItems(stack->stack.is(net.minecraft.tags.ItemTags.ARROWS),true,0,source.inventoryMenu.getCraftSlots());
            component.append(Component.literal("    \uE108 "))
                    .append(Component.literal(Integer.toString(arrows)).withStyle(ChatFormatting.WHITE));
        }
        if(LbcShooters.isSnowballCannon(source.getMainHandItem())||LbcShooters.isSnowballCannon(source.getOffhandItem()))
            component.append(Component.literal("    \uE178 ")).append(Component.literal(Integer.toString(shooters.snowballCannonAmmo(source))).withStyle(ChatFormatting.WHITE));
        int katanaCharges=electro.hudCharges(source);
        if(katanaCharges>=0) component.append(Component.literal("    \uE103 \u00a7fx"))
                .append(Component.literal(Integer.toString(katanaCharges)).withStyle(ChatFormatting.WHITE))
                .append(Component.literal(" [")).append(Component.literal(Integer.toString(electro.charging(source))).withStyle(ChatFormatting.AQUA))
                .append(Component.literal("/\u00a7b10\u00a7f]"));
        if(LbcVexSword.isSword(source.getMainHandItem()) || LbcVexSword.isSword(source.getOffhandItem()))
            component.append(Component.literal("    \uE103 \u00a7fx"))
                    .append(Component.literal(Integer.toString(vexSword.charges(source))).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(" [")).append(Component.literal(Integer.toString(vexSword.chargeProgress(source))).withStyle(ChatFormatting.GRAY))
                    .append(Component.literal("/\u00a7710\u00a7f]"));
        if(LbcFevgaleaStar.isSword(source.getMainHandItem())||LbcFevgaleaStar.isSword(source.getOffhandItem()))
            component.append(Component.literal("    \uE103 \u00a7fx"))
                    .append(Component.literal(Integer.toString(fevgaleaStar.charges(source))).withColor(0x41BBE0));
        if(LbcChargedSwords.isTriple(source.getMainHandItem())||LbcChargedSwords.isTriple(source.getOffhandItem()))
            component.append(Component.literal("    \uE103 \u00a7fx")).append(Component.literal(Integer.toString(chargedSwords.tripleCharges(source))).withStyle(ChatFormatting.GOLD));
        if(LbcChargedSwords.isBlaze(source.getMainHandItem())||LbcChargedSwords.isBlaze(source.getOffhandItem()))
            component.append(Component.literal("    \uE103 \u00a7fx")).append(Component.literal(Integer.toString(chargedSwords.blazeCharges(source))).withStyle(ChatFormatting.GOLD));
        int swordCharges=terra.hudCharges(source);
        if(swordCharges>=0) component.append(Component.literal("    \uE103 \u00a7fx"))
                .append(Component.literal(Integer.toString(swordCharges)).withStyle(ChatFormatting.WHITE))
                .append(Component.literal(" [")).append(Component.literal("0").withStyle(ChatFormatting.GREEN))
                .append(Component.literal("/\u00a7a1\u00a7f]"));
        int yellowCharges=electro.yellowHudCharges(source);
        if(yellowCharges>=0) component.append(Component.literal("    \uE103 \u00a7fx"))
                .append(Component.literal(Integer.toString(yellowCharges)).withStyle(ChatFormatting.WHITE))
                .append(Component.literal(" ["))
                .append(Component.literal(Integer.toString(electro.yellowCharging(source))).withColor(0xA55E50))
                .append(Component.literal("/"))
                .append(Component.literal("7\u00a7f]").withColor(0xA55E50));
        // Mobgun is a source tick counter; Stand ability counters are source seconds.
        if(LbcMobgun.isMobgun(source.getMainHandItem()) || LbcMobgun.isMobgun(source.getOffhandItem()))
            hudCooldown(component,mobgun.cooldown(source));
        hudCooldown(component,helicopterHudValue(source));
        if(LbcReactiveItems.isReactive(source.getMainHandItem()) || LbcReactiveItems.isReactive(source.getOffhandItem()))
            hudCooldown(component,reactive.hudValue(source));
        hudCooldown(component,dividerHudValue(source));
        if(LbcMetalPipe.divider(source.getMainHandItem())||LbcMetalPipe.divider(source.getOffhandItem()))
            hudCooldown(component,hudSeconds(metalPipe.cooldownTicks(source)));
        if(LbcStand.isOraora(source.getMainHandItem()) || LbcStand.isOraora(source.getOffhandItem()))
            hudCooldown(component,hudSeconds(stand.cooldownTicks(source)));
        if(LbcStand.isHomingLightning(source.getMainHandItem()) || LbcStand.isHomingLightning(source.getOffhandItem()))
            hudCooldown(component,hudSeconds(stand.lightningCooldownTicks(source)));
        hudCooldown(component,bossHelicopterHudValue(source));
        if(LbcHohlopitek.isItem(source.getMainHandItem()) || LbcHohlopitek.isItem(source.getOffhandItem()))
            hudCooldown(component,hohlopitek.hudValue(source));
        if(LbcTimeStop.isOrdinaryClock(source.getMainHandItem()) || LbcTimeStop.isOrdinaryClock(source.getOffhandItem()))
            hudCooldown(component,hudSeconds(timeStop.ordinaryCooldownTicks(source)));
        if(LbcStand.isClocks(source.getMainHandItem()) || LbcStand.isClocks(source.getOffhandItem()))
            hudCooldown(component,hudSeconds(timeStop.cooldownTicks(source)));
        hudPositive(component,"  \uE110 ",blaze.headCharges(source),ChatFormatting.GREEN);
        hudPositive(component,"  \uE109 ",awakenedAcid.pending(source),ChatFormatting.GREEN);
        hudPositive(component,"  \uE112 ",blind.queued(source),ChatFormatting.GREEN);
        hudPositive(component,"  \uE113 ",psycho.hudValue(source,"lookback"),ChatFormatting.RED);
        int nanobotTier=mana.hudValue(source,"nanobots_tier");
        if(nanobotTier>=4)hudPositive(component,"  \uE114 ",nanobotTier,
                nanobotTier<12?ChatFormatting.RED:nanobotTier<24?ChatFormatting.GOLD:
                nanobotTier<40?ChatFormatting.YELLOW:nanobotTier<60?ChatFormatting.GREEN:ChatFormatting.AQUA);
        hudPositive(component,"  \uE115 ",mana.hudValue(source,"nomagic"),ChatFormatting.RED);
        hudPositive(component,"  \uE116 ",psycho.hudValue(source,"piss"),ChatFormatting.RED);
        hudPositive(component,"  \uE146 ",mana.hudValue(source,"effect_kiuaskivi"),ChatFormatting.RED);
        hudPositive(component,"  \uE118 ",mana.hudValue(source,"reverse_mana"),ChatFormatting.RED);
        hudPositive(component,"  \uE119 ",psycho.hudValue(source,"scared"),ChatFormatting.RED);
        hudPositive(component,"  \uE111 ",acidCorruption.deathRemaining(source),ChatFormatting.RED);
        hudPositive(component,"  \uE117 ",erecto.rayPending(source),ChatFormatting.GREEN);
        hudPositive(component,"  \uE120 ",psycho.hudValue(source,"screamray"),ChatFormatting.GREEN);
        hudPositive(component,"  \uE121 ",electro.shocks(source),ChatFormatting.RED);
        hudPositive(component,"  \uE122 ",homing.curseSeconds(source),ChatFormatting.RED);
        hudPositive(component," \uE123 ",psycho.hudValue(source,"twitching"),ChatFormatting.RED);
        hudPositive(component,"  \uE125 ",mana.hudValue(source,"dimensional_shifting"),ChatFormatting.WHITE);
        hudPositive(component,"  \uE126 ",mana.hudValue(source,"void_resistance"),ChatFormatting.GREEN);
        hudPositive(component,"  \uE127 ",mana.hudValue(source,"all_seeing_eye"),ChatFormatting.GREEN);
        hudPositive(component,"  \uE128 ",mana.hudValue(source,"living_legend"),ChatFormatting.GREEN);
        hudPositive(component,"  \uE129 ",curseTicks(source),ChatFormatting.RED);
        hudPositive(component,"  \uE162 ",pendingCombat.curseSeconds(source),ChatFormatting.RED);
        // Overheaven is authored as matches remaining, not an elapsed-time estimate.
        hudPositive(component,"  \uE131 ",mana.hudValue(source,"overheaven"),ChatFormatting.GREEN);
        hudPositive(component,"  \uE135 ",kfcFood.gigaponosRemaining(source),ChatFormatting.WHITE);
        hudPositive(component,"  \uE136 ",mana.hudValue(source,"sprint_cooldown"),ChatFormatting.WHITE);
        hudPositive(component,"  \uE168 ",deus.cooldown(source),ChatFormatting.GOLD);
        hudPositive(component,"  \uE140 ",mana.hudValue(source,"effect_explosion"),ChatFormatting.RED);
        hudPositive(component,"  \uE141 ",mana.hudValue(source,"effect_big_explosion"),ChatFormatting.RED);
        hudPositive(component,"  \uE143 ",mana.hudValue(source,"effect_traps"),ChatFormatting.RED);
        hudPositive(component,"  \uE149 ",mana.hudValue(source,"effect_dimshifting"),ChatFormatting.WHITE);
        hudPositive(component,"  \uE150 ",mana.hudValue(source,"effect_witch_gens_reset"),ChatFormatting.RED);
        hudPositive(component,"  \uE151 ",mana.hudValue(source,"effect_hedgehog_boom"),ChatFormatting.RED);
        hudPositive(component,"  \uE152 ",mana.hudValue(source,"effect_stand_arrow_hit"),ChatFormatting.RED);
        hudPositive(component,"  \uE153 ",mana.hudValue(source,"effect_nuking"),ChatFormatting.RED);
        hudPositive(component,"  \uE154 ",mana.hudValue(source,"effect_vacuum"),ChatFormatting.RED);
        hudPositive(component,"  \uE155 ",mana.hudValue(source,"effect_timestop"),ChatFormatting.RED);
        hudPositive(component,"  \uE156 ",mana.hudValue(source,"effect_shock_potion"),ChatFormatting.WHITE);
        mana.appendHudManaStatuses(source,component);
        hudPositive(component,"  \uE161 ",mana.hudValue(source,"effect_snus"),ChatFormatting.WHITE);
        hudPositive(component,"  \uE166 ",godClaw.score(source),ChatFormatting.DARK_PURPLE);
        hudPositive(component,"  \uE167 ",expansionSkill.score(source),ChatFormatting.GOLD);
        var touhou=touhouCollectibles.counters(source);
        hudPositive(component," \uE169 ",touhou.power(),ChatFormatting.WHITE);
        hudPositive(component," \uE170 ",touhou.bombFragments(),ChatFormatting.WHITE);
        hudPositive(component," \uE171 ",touhou.lifeFragments(),ChatFormatting.WHITE);
        hudPositive(component," \uE172 ",touhou.timeOrbs(),ChatFormatting.WHITE);
        int stoneLayers=stoneGolemSkill.layers(source),stoneCharge=stoneGolemSkill.charge(source);
        if(stoneLayers>0||stoneCharge>0)component.append(Component.literal("  \uE205 "))
                .append(Component.literal(Integer.toString(stoneLayers)).withStyle(ChatFormatting.WHITE));
        if(stoneCharge>0)component.append(Component.literal(" | "+stoneCharge).withStyle(ChatFormatting.GRAY));
        armorSets.techno().appendHud(source,component);component.append(shishEncounter.hud(source));
        hudPositive(component,"  \uE142 ",mana.hudValue(source,"effect_rtp_1"),ChatFormatting.WHITE);
        hudPositive(component,"  \uE142 ",mana.hudValue(source,"effect_rtp_2"),ChatFormatting.WHITE);
        hudPositive(component,"  \uE142 ",mana.hudValue(source,"effect_rtp_3"),ChatFormatting.WHITE);
        hudPositive(component,"  \uE142 ",mana.hudValue(source,"effect_rtp_4"),ChatFormatting.WHITE);
        var rocket=rockets.get(source.getUUID());
        if(rocket!=null&&isRocketBoots(source.getItemBySlot(EquipmentSlot.FEET))) component.append(rocketHudComponent(rocket));
        double bufferedDamage=cunny.vitality().pending(source);
        if(bufferedDamage>0)component.append(LbcHudIcons.cunnyDamageBuffer(bufferedDamage));
        int akAmmo=akAmmoHudValue(source);
        if(akAmmo>=0) component.append(Component.literal("  \uE206 ")).append(Component.literal(Integer.toString(akAmmo)).withStyle(ChatFormatting.WHITE));
        return component;
    }
    private static boolean heldArrowWeapon(ServerPlayer source) {
        return source.getMainHandItem().getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem
                || source.getOffhandItem().getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem
                || LbcShooters.isSlr(source.getMainHandItem()) || LbcShooters.isSlr(source.getOffhandItem());
    }
    private static int hudSeconds(int ticks) { return ticks<=0 ? 0 : (int)(((long)ticks+19)/20); }
    private static void hudPositive(MutableComponent hud,String prefix,int value,ChatFormatting color) {
        if(value>0) hud.append(Component.literal(prefix)).append(Component.literal(Integer.toString(value)).withStyle(color));
    }
    private static void hudCooldown(MutableComponent hud,int remaining) {
        if(remaining<0) return;
        hud.append(Component.literal(remaining>0 ? "    \uE105 " : "    \uE104 "))
                .append(remaining>0 ? Component.literal(Integer.toString(remaining)).withStyle(ChatFormatting.WHITE)
                        : Component.translatable("ready").withStyle(ChatFormatting.GREEN));
    }
    /** One shared actionbar; observers with a player camera see that target's live HUD. */
    public void invalidateHud(ServerPlayer viewer) { hudStates.remove(viewer.getUUID()); }

    public void refreshHud(ServerPlayer viewer) {
        if(game.isObserver(viewer) && viewer.getCamera()==viewer) {
            var content=game.spectators().nearestHud(viewer);
            var old=hudStates.get(viewer.getUUID());
            int now=game.server().getTickCount();
            if(old!=null && old.source().equals(viewer.getUUID()) && old.content().equals(content) && now-old.sentAt()<20) return;
            viewer.connection.send(new ClientboundSetActionBarTextPacket(content));
            hudStates.put(viewer.getUUID(),new HudState(viewer.getUUID(),content,now));
            return;
        }
        if(!LbcDimensionItems.ordinary(viewer)||game.lbc().hidesKnowledge(viewer)) { clearHud(viewer); return; }
        ServerPlayer source=viewer;
        if(game.isObserver(viewer)) {
            if(viewer.getCamera() instanceof ServerPlayer target && target!=viewer) source=target;
            else { clearHud(viewer); return; }
        }
        if(polymorph.masked(source)||!mana.visible(source)) { clearHud(viewer); return; }
        UUID viewerId=viewer.getUUID();
        // Compare the whole freshly built row, including styles and status counters.
        // Splitting icons into styled runs is only needed for a real transmission.
        var content=hud(source);
        var old=hudStates.get(viewerId); int now=game.server().getTickCount(); UUID sourceId=source.getUUID();
        if(old!=null && old.source().equals(sourceId) && old.content().equals(content) && now-old.sentAt()<20) return;
        viewer.connection.send(new ClientboundSetActionBarTextPacket(LbcHudIcons.mark(content)));
        hudStates.put(viewerId,new HudState(sourceId,content,now));
    }
    private int akAmmoHudValue(ServerPlayer player) {
        return LbcAk47.isFinite(player.getMainHandItem()) || LbcAk47.isFinite(player.getOffhandItem())
                ? mana.hudValue(player,"hitbullet") : -1;
    }
    private int bossHelicopterHudValue(ServerPlayer player) {
        return LbcShooters.isBossHelicopter(player.getMainHandItem()) || LbcShooters.isBossHelicopter(player.getOffhandItem())
                ? Math.max(0,shooters.bossHelicopterCooldownRemaining(player)) : -1;
    }
    private int helicopterHudValue(ServerPlayer player) {
        return LbcShooters.isHelicopter(player.getMainHandItem()) || LbcShooters.isHelicopter(player.getOffhandItem())
                ? Math.max(0,shooters.helicopterCooldownRemaining(player)) : -1;
    }
    private int dividerHudValue(ServerPlayer player) {
        return LbcWands.isDivider(player.getMainHandItem()) || LbcWands.isDivider(player.getOffhandItem())
                ? Math.max(0,mana.hudValue(player,"divider_cd")) : -1;
    }
    private void clearHud(ServerPlayer viewer) {
        if(hudStates.remove(viewer.getUUID())!=null) viewer.connection.send(new ClientboundSetActionBarTextPacket(Component.empty()));
    }
    UUID hudSource(ServerPlayer viewer) {
        var state=hudStates.get(viewer.getUUID());
        return state==null ? null : state.source();
    }

    public void resetRocket(ServerPlayer player) {
        RocketState state = rockets.remove(player.getUUID());
        if (state != null) {
            rechargingRockets.remove(state);
            refreshHud(player);
        }
    }

    private void tickRockets() {
        int now = game.server().getTickCount();
        rocketBatch.addAll(rechargingRockets);
        for (RocketState state : rocketBatch) {
            if(state.retainedOffline)continue;
            ItemStack boots = state.owner.getItemBySlot(EquipmentSlot.FEET);
            if (!active(state.owner) || !state.owner.isAlive() || !state.initialCharging&&!isRocketBoots(boots)) { resetRocket(state.owner); continue; }
            if (now < state.nextCharge) continue;
            if (state.jumps < Integer.MAX_VALUE) state.jumps++;
            if(state.jumps<3)scheduleRocketCharge(state,now);
            else {
                state.nextCharge=0;
                state.initialCharging=false;
                rechargingRockets.remove(state);
            }
            if(isRocketBoots(boots))syncRocketGlider(boots, true);
            rocketHud(state);
        }
        rocketBatch.clear();
        if (now % 20 == 0) {
            rocketBatch.addAll(rockets.values());
            for (RocketState state : rocketBatch) {
                if(state.retainedOffline)continue;
                if (active(state.owner) && (state.initialCharging||isRocketBoots(state.owner.getItemBySlot(EquipmentSlot.FEET)))) rocketHud(state);
                else resetRocket(state.owner);
            }
            rocketBatch.clear();
        }
    }

    /** Только два ингредиента: native ResultSlot расходует по одному из каждой занятой клетки. */
    public static ItemStack rocketCraftTarget(CraftingInput input) {
        if (input.ingredientCount() != 2) return ItemStack.EMPTY;
        boolean donor = false;
        ItemStack target = ItemStack.EMPTY;
        for (ItemStack stack : input.items()) {
            if (rocketIngredient(stack)) donor = true;
            else if (rocketRecipient(stack)) target = stack;
        }
        return donor ? target : ItemStack.EMPTY;
    }

    public ItemStack rocketCraftResult(CraftingInput input) {
        ItemStack target = rocketCraftTarget(input);
        return target.isEmpty() ? ItemStack.EMPTY : addRocketAbility(game.maps().level(), Vec3.ZERO, target.copyWithCount(1));
    }

    /** Preview не имеет побочных эффектов; частицы и звуки запускаются только при взятии результата. */
    public void rocketCraftTaken(ServerPlayer player, CraftingInput input) {
        if (game.canUseGameplayItems(player)&&LbcDimensionItems.crafting(game,player.level()) && !rocketCraftTarget(input).isEmpty()) rocketCraftEffects(player);
    }

    public static boolean rocketIngredient(ItemStack stack) {
        if(stack.is(ROCKET_BOOTS))return true;
        if(LbcTmtItems.matches(stack))return LbcTmtPassiveQueries.rocketFeet(stack);
        if(ItemData.intValue(stack,"explosive_feets",0)==1)return true;
        if(!ItemData.contains(stack,"PublicBukkitValues"))return false;
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (stack.isEmpty() || data == null) return false;
        var tag = data.copyTag();
        return tag.getIntOr("explosive_feets", 0) == 1 && tag.getIntOr("craftusable", 0) == 1;
    }

    private static boolean rocketRecipient(ItemStack stack) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (stack.isEmpty() || data == null || isRocketBoots(stack)) return false;
        var tag = data.copyTag();
        return tag.getIntOr("transformable", 0) == 1 && tag.getIntOr("boots", 0) == 1;
    }

    private ItemStack addRocketAbility(Entity source, ItemStack target) {
        return addRocketAbility((ServerLevel) source.level(), source.position(), target);
    }

    private ItemStack addRocketAbility(ServerLevel level, Vec3 origin, ItemStack target) {
        var key = ResourceKey.create(Registries.ITEM_MODIFIER, Identifier.parse("lbc:add_lore_rocket"));
        var modifier = game.server().reloadableRegistries().lookup().lookupOrThrow(Registries.ITEM_MODIFIER).getOrThrow(key).value();
        // Исходный modifier полностью статический: preview рецепта не требует игрока/THIS_ENTITY.
        var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, origin).create(LootContextParamSets.COMMAND);
        var context = new LootContext.Builder(params).create(java.util.Optional.empty());
        context.pushVisitedElement(LootContext.createVisitedEntry(modifier));
        return modifier.apply(target.copy(), context);
    }

    private static void rocketCraftEffects(Entity source) {
        var level = (ServerLevel) source.level();
        level.sendParticles(ParticleTypes.FLAME, true, false, source.getX(), source.getY() + 1, source.getZ(), 10, .2, .2, .2, .1);
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.IRON_BLOCK), true, false,
                source.getX(), source.getY() + 1, source.getZ(), 10, .2, .2, .2, 1);
        // В datapack playsound отправляется @a, сохраняя master и исходные volume/pitch.
        for (ServerPlayer viewer : level.getServer().getPlayerList().getPlayers()) {
            viewer.connection.send(new ClientboundSoundPacket(net.minecraft.core.Holder.direct(SoundEvents.FIRECHARGE_USE),
                    SoundSource.MASTER, source.getX(), source.getY(), source.getZ(), 1F, 1F, source.getRandom().nextLong()));
            viewer.connection.send(new ClientboundSoundPacket(net.minecraft.core.Holder.direct(SoundEvents.ANVIL_USE),
                    SoundSource.MASTER, source.getX(), source.getY(), source.getZ(), .5F, 1.3F, source.getRandom().nextLong()));
        }
    }

    private void tickRocketCrafts() {
        if (game.server().getTickCount() % 20 != 0 || rocketCraftDrops.isEmpty()) return;
        entityBatch.addAll(rocketCraftDrops);
        for (Entity entity : entityBatch) {
            var donor = (ItemEntity) entity;
            if (donor.isRemoved() || !game.playing() || !LbcDimensionItems.crafting(game,donor.level()) || !rocketIngredient(donor.getItem())) {
                rocketCraftDrops.remove(donor); continue;
            }
            if(timeStop.stopped((ServerLevel)donor.level())||timeStop.frozen(donor))continue;
            var targets = donor.level().getEntitiesOfClass(ItemEntity.class,
                    new AABB(donor.position(), donor.position()).inflate(1.000001), target -> target != donor
                            && donor.distanceToSqr(target) >= .000001 && donor.distanceToSqr(target) <= 1 && rocketRecipient(target.getItem()));
            if (targets.isEmpty()) continue;
            var target = targets.getFirst();
            target.setItem(addRocketAbility(donor, target.getItem()));
            // Получатель может сохранить craftusable и затем сам стать донором без повторной загрузки entity.
            if (rocketIngredient(target.getItem())) rocketCraftDrops.add(target);
            rocketCraftEffects(donor);
            donor.getItem().shrink(1);
            if (donor.getItem().isEmpty()) donor.discard();
        }
        entityBatch.clear();
    }

    public LbcItems(GameController game) {
        this.looseRewards=new LbcLooseRewards(game);this.specialFireballs=new LbcSpecialFireballs(game);this.legacySlabs=new LbcLegacySlabs(game);this.bucksTrader=new LbcBucksTrader(game);this.steampunkRocket=new LbcSteampunkRocket(game);this.trollBox=new LbcTrollBox(game);this.allItemPools=new LbcAllItemPools(game);
        this.game = game;this.radar=new LbcRadarDisplays(game); this.clouds = new LbcClouds(game); this.trinkets = new LbcTrinkets(game); this.reactiveTrinkets=new LbcReactiveTrinkets(game); this.trinketArrows = new LbcTrinketArrows(game);this.shulkerBow = new LbcShulkerBow(game);this.madokaBow = new LbcMadokaBow(game); this.frost = new LbcFrost(game);
        this.mana = new LbcMana(game); LbcChaosRewardItems.prepare(mana); this.magic = new LbcMagic(game); this.wands = new LbcWands(game,mana);this.tmt=new LbcTmtRuntime(game);
        this.terra = new LbcTerra(game);
        this.shooters = new LbcShooters(game);
        this.laserMinigun = new LbcLaserMinigun(game);
        this.ak47 = new LbcAk47(game);
        this.vexSword = new LbcVexSword(game,mana);
        this.magnum = new LbcMagnum(game);
        this.rifleZoom = new LbcRifleZoom(game);
        this.govnomet = new LbcGovnomet(game);
        this.stand = new LbcStand(game);
        this.timeStop = new LbcTimeStop(game);
        this.nuclearVisuals = new NuclearVisuals(game);
        this.blackHoleVisuals = new BlackHoleVisuals(game);
        this.kfcFood = new LbcKfcFood(game);
        this.kfcRewards = new LbcKfcRewards(game);
        this.helicopterEncounter = new LbcHelicopterEncounter(game);
        this.crocodildo = new LbcCrocodildo(game);
        this.specialDrops = new LbcSpecialDrops(game);
        this.familyDrops = new LbcFamilyDrops(game);
        this.teleportGadgets = new LbcTeleportGadgets(game);
        this.luckyPigs = new LbcLuckyPigs(game);
        this.enzanDrop = new LbcEnzanDrop(game);
        this.libraryDrop = new LbcLibraryDrop(game);
        this.beeDrops = new LbcBeeDrop(game);
        this.opAnvilDrops = new LbcOpAnvilDrop(game);
        this.slabDrops = new LbcSlabDrops(game);
        this.feedbackDrops = new LbcFeedbackDrops(game);
        this.creatureDrops = new LbcCreatureDrops(game);
        this.potionSpawnerDrops = new LbcPotionSpawnerDrops(game);
        this.islandDrops = new LbcIslandDrops(game);
        this.portalDrops = new LbcPortalDrops(game);
        this.luckyRoomDrops = new LbcLuckyRoomDrops(game);
        this.pisaDrops = new LbcPisaDrops(game);
        this.antigravity = new LbcAntigravity(game);
        this.ultraponos = new LbcUltraponos(game);
        this.reactive = new LbcReactive(game,mana);
        this.transformator = new LbcTransformator(game);
        this.stalin = new LbcStalin(game);
        this.skyHazards = new LbcSkyHazards(game);
        this.droneDrops = new LbcDroneDrops(game);
        this.hohlopitek = new LbcHohlopitek(game,mana);
        this.antDrops = new LbcAntDrops(game);
        this.tntDrops = new LbcTntDrops(game);
        this.creeperDrops = new LbcCreeperDrops(game);
        this.cageDrops = new LbcCageDrops(game);
        this.holeDrops = new LbcHoleDrops(game);
        this.corrosionDrops = new LbcCorrosionDrops(game);
        this.zombieTntDrops = new LbcZombieTntDrops(game);
        this.fallingNetheriteDrops = new LbcFallingNetheriteDrops(game);
        this.homes = new LbcHomes(game);
        this.electro = new LbcElectro(game);
        this.lifetimes = new ProjectileLifetimes(game);
        this.exasperato = new LbcExasperato(game);
        this.exoperso = new LbcExoperso(game);
        this.stone = new LbcStone(game);
        this.bedrock = new LbcBedrock(game);
        this.blind = new LbcBlind(game);
        this.air = new LbcAir(game);
        this.teleport = new LbcTeleport(game);
        this.ruby = new LbcRuby(game);
        this.consuming = new LbcConsuming(game);
        this.prism = new LbcPrism(game);
        this.awakenedAcid = new LbcAwakenedAcid(game);
        this.erecto = new LbcErecto(game);
        this.defensiveArcanums = new LbcDefensiveArcanums(game,mana);
        this.babylon = new LbcBabylon(game,mana);
        this.fartus = new LbcFartus(game);
        this.halloweenWind = new LbcHalloweenWind(game,mana);
        this.soulhunter = new LbcSoulhunter(game,mana);
        this.soulless = new LbcSoulless(game,mana);
        this.danmaku = new LbcDanmaku(game,mana);
        this.musicStaff = new LbcMusicStaff(game);
        this.newYear = new me.skywars2.game.match.events.LbcNewYearEvent(game);
        this.santaContract = new me.skywars2.game.items.gadgets.LbcSantaContract(game);
        this.christmasDonkey = new me.skywars2.game.entities.mobs.summons.LbcChristmasDonkey(game);
        this.christmasSnowman = new me.skywars2.game.entities.mobs.summons.LbcChristmasSnowman(game);
        this.genie = new me.skywars2.game.genie.GenieService(game);
        this.sauvojen = new LbcSauvojen(game);
        this.fevgaleaStar = new LbcFevgaleaStar(game);
        this.chargedSwords = new LbcChargedSwords(game);
        this.karaSlabs = new LbcKaraSlabs(game);
        this.classicMelee = new LbcClassicMelee(game);
        this.devilSword = new LbcDevilSword(game);
        this.pendingCombat = new LbcPendingCombat(game);
        this.pendingSwords = new LbcPendingSwords(game);
        this.incomingArtifacts = new LbcIncomingArtifacts(game);
        this.tinyWands = new me.skywars2.game.items.wands.LbcTinyWandInteractions(game);
        this.reactiveArtifacts = new LbcReactiveArtifacts(game);
        this.jumpArtifacts = new LbcJumpArtifacts(game);
        this.traveller = new LbcTraveller(game);
        this.popit = new LbcPopit(game);
        this.ordinaryAccessories = new LbcOrdinaryAccessories(game);
        this.chaosTraps = new LbcChaosTraps(game);
        this.spellSources = new LbcSpellSource(game);
        this.apocalypseEvents = new LbcApocalypseEvents(game);
        this.apocalypseActors = new LbcApocalypseActors(game);
        this.shishEncounter = new LbcShishEncounter(game);
        this.witchClaims=new LbcWitchClaims(game);this.witchLust=new LbcWitchLust(game);this.witchPassives = new LbcWitchPassives(game);this.witchWrath=new LbcWitchWrath(game);this.witchGluttony=new LbcWitchGluttony(game);this.witchIndolence=new LbcWitchIndolence(game);this.indolenceFingers=new LbcIndolenceFingers(game);this.fpvDrone=new LbcFpvDrone(game);
        this.chaosTrapActors = new LbcChaosTrapActors(game);
        this.sauvojenBoss = new LbcSauvojenBoss(game);
        this.infinity = new LbcInfinity(game);
        this.aimbobRewards = new LbcAimbobRewards(game);
        this.magicBean = new LbcMagicBean(game);
        this.attributeFood = new LbcAttributeFood(game);
        this.edibleSpells = new LbcEdibleSpells(game);
        this.foodStatuses = new LbcFoodStatuses(game);
        this.nukeEvent = new LbcNukeEvent(game);
        this.namedFoods = new LbcNamedFoods(game);
        this.foodLifecycle = new LbcFoodLifecycle(game);
        this.rasengan = new LbcRasengan(game);
        this.imbaRunes = new LbcImbaRunes(game,new LbcRuneGlobals(game),true);
        this.boba = new LbcBoba(game);
        this.grimoireBoss=new LbcGrimoireBoss(game);
        this.grimoireRooms=new LbcGrimoireRooms(game,(marker,level,at)->grimoireBoss.spawn(level,at,marker.getYRot(),spellSources.source(marker)),(source,at,yaw,pitch,bone)->chargedSwords.spawnHostile(source,at,yaw,pitch,bone));
        this.grimoireDungeon=new LbcGrimoireDungeon(game);
        this.uniwand=new LbcUniwand(game);
        this.steampunkBreaker=new LbcSteampunkBreaker(game);
        this.clownKit=new LbcClownKit(game);this.gaaraPot=new LbcGaaraPot(game);this.bouncingPoop=new LbcBouncingPoop(game);this.deus=new LbcDeus(game);this.pills=new LbcPills(game);this.govnomancer=new LbcGovnomancer(game);this.reactiveSkills=new LbcReactiveSkills(game);
        this.containedSkills=new LbcContainedSkills(game);this.fallingHedgehogs=new LbcFallingHedgehogs(game);
        this.combatRewards=new LbcCombatRewards(game);this.machinegunSkill=new LbcMachinegunSkill(game);this.zeusSkill=new LbcZeusSkill(game);this.symbioteSkill=new LbcSymbioteSkill(game);
        this.planetoidSkill=new LbcPlanetoidSkill(game);
        this.expansionSkill=new LbcExpansionSkill(game,(p,level,pos)->!magic.homeMarkerSuppressedAt(level,net.minecraft.world.phys.Vec3.atCenterOf(pos)));
        java.util.function.Predicate<ServerPlayer> touhouAdmission=p->p.isAlive()&&!p.isRemoved()&&!p.isSpectator()&&!game.isObserver(p)&&game.canUseGameplayItems(p)&&LbcDimensionItems.ordinary(p.level())&&!actionsBlocked(p);
        this.hakureiSkill=new LbcHakureiSkill(game,touhouAdmission);
        this.touhouCollectibles=new LbcTouhouCollectibles(game,touhouAdmission);
        var auraMobs=net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE,Identifier.parse("minecraft:mobs"));
        this.cosmetics=new LbcCosmetics(game,new LbcCosmetics.Policy(){
            public boolean has(ServerPlayer p,String key){return LbcSourceUnlocks.has(p,game.players().get(p.getUUID()),key);}
            public boolean active(String epoch){return currentEpoch(epoch)&&!game.maps().busy()&&(game.playing()||game.stage()==GameController.Stage.ENDING);}
            public boolean postgame(String epoch){return active(epoch)&&game.stage()==GameController.Stage.ENDING;}
            public boolean death(ServerPlayer p){return game.playing()&&!game.isObserver(p);}
            public boolean kill(ServerPlayer p,LivingEntity victim){return game.playing()&&p!=victim&&!game.isObserver(p)&&wands.validRoleTarget(victim,true);}
            public boolean winner(ServerPlayer p){return game.stage()==GameController.Stage.ENDING&&p!=null&&p.isAlive()&&!p.isRemoved();}
            public boolean mobTarget(ServerPlayer p,LivingEntity target){return target!=p&&wands.validRoleTarget(target,false);}
            public boolean magicStopped(ServerLevel level,net.minecraft.core.BlockPos at){var pos=Vec3.atCenterOf(at);return magic.beaconSuppressedAabb(level,pos,20)||magic.homeMarkerSuppressedAt(level,pos);}
            public boolean admittedCell(ServerPlayer p,ServerLevel level,net.minecraft.core.BlockPos at){return level.isInValidBounds(at)&&LbcBedwarsRoleGuards.publication(level);}
            public boolean admittedEntity(ServerPlayer p,Entity e){return LbcImbaFollowup.admitted(game,e)&&!magic.suppressedAt((ServerLevel)e.level(),e.position());}
            public void affectEntity(ServerPlayer p,Entity e,LbcIndirectKills.Owner cause){LbcImbaFollowup.erase(game,e,cause);}
            public boolean write(ServerPlayer p,ServerLevel level,net.minecraft.core.BlockPos at,net.minecraft.world.level.block.state.BlockState state,LbcIndirectKills.Owner cause){return writeOwnedTerrain(level,at,state,cause);}
            public boolean explosion(ServerPlayer p,ServerLevel level,Vec3 at){return game.stage()==GameController.Stage.ENDING&&level==game.maps().level()&&!game.maps().busy()&&LbcBedwarsRoleGuards.publication(level);}
            public void cageWrite(ServerLevel level,net.minecraft.core.BlockPos at,net.minecraft.world.level.block.state.BlockState state){game.maps().cageBlock(level,at,state);}
        });
        this.mellstroy=new LbcMellstroy(game);this.mellstroyCrafting=new LbcMellstroyCrafting(game);this.cunnyTerrain=new LbcCunnyTerrain(game);this.cunny=new LbcCunny(game);
        this.imbaTerrainUtilities=new LbcImbaTerrainUtilities(game,(player,kind,origin)->kind!=LbcImbaTerrainUtilities.Kind.DEBRIS||!magic.suppressed(player)&&!magic.suppressedAt(player.level(),origin));
        this.diamondifier=new LbcDiamondifier(game,()->new ItemStack(LbcImbaFollowupItems.DIAMONDIFIER),new LbcDiamondifier.Policy(){
            public boolean admission(ServerPlayer p,ServerLevel level,Vec3 at){return !magic.suppressed(p)&&!magic.suppressedAt(level,at);}
            public boolean tick(ServerLevel level,Vec3 at){return !magic.suppressedAt(level,at);}
            public boolean deletion(Entity e,LbcIndirectKills.Owner cause){return !magic.suppressedAt((ServerLevel)e.level(),e.position())&&LbcImbaFollowup.erase(game,e,cause);}
        });
        this.railroad=new LbcRailroad(game);
        this.mysticalTree=new LbcMysticalTree(game,new LbcMysticalTree.Policy(){
            public boolean admission(ServerPlayer author,Vec3 at){return true;}
            public boolean continues(ServerLevel level,Vec3 at){return true;}
        });
        this.funnyTnt=new LbcFunnyTnt(game,new LbcFunnyTnt.Policy(){
            public boolean admission(ServerPlayer p,ServerLevel level,Vec3 at){return !magic.mechanismSuppressed(p)&&!magic.mechanismSuppressedAt(level,at);}
            public boolean continues(ServerLevel level,Vec3 at){return !magic.mechanismSuppressedAt(level,at);}
            public boolean globalStop(){return true;}
        });
        this.deltaTnt=new LbcDeltaTnt(game,new LbcDeltaTnt.Policy(){
            public boolean admission(ServerPlayer p,ServerLevel level,Vec3 at){return !magic.mechanismSuppressed(p)&&!magic.mechanismSuppressedAt(level,at);}
            public boolean continues(ServerLevel level,Vec3 at){return !magic.mechanismSuppressedAt(level,at);}
            public void exoperso(LbcSpellSource.Source source,ServerLevel level,Vec3 at,Vec3 direction){exoperso.releaseAt(source,level,at,direction);}
            public boolean globalFireballs(){return true;}
        });
        this.whiteArrows=new LbcWhiteArrows(game);
        this.imbaShovel=new LbcImbaShovel(game);this.imbaHoe=new LbcImbaHoe(game);this.imbaPickaxe=new LbcImbaPickaxe(game);this.homingArrows=new LbcHomingArrows(game);
        this.imbaHoe.configure(new LbcImbaHoe.Policy(){
            public boolean activation(ServerPlayer owner){return !magic.mechanismSuppressed(owner)&&!magic.mechanismSuppressedAt(owner.level(),owner.getEyePosition());}
            public boolean sample(ServerPlayer owner,ServerLevel level,Vec3 at){return !magic.mechanismSuppressedAt(level,at);}
        });
        this.kapusta=new LbcKapusta(game);this.pumpkinator=new LbcPumpkinator(game);
        this.thrownUtilities=new LbcThrownUtilities(game);
        this.thrownUtilities.policy(new LbcThrownUtilities.Policy(){
            public boolean allowsLaunch(LbcThrownUtilities.Kind kind,ServerPlayer owner){
                return kind!=LbcThrownUtilities.Kind.HONEW||!magic.suppressedAt(owner.level(),owner.position())&&!magic.suppressedAt(owner.level(),owner.getEyePosition());
            }
            public boolean allowsFlight(LbcThrownUtilities.Kind kind,ServerLevel level,Vec3 at){
                return kind!=LbcThrownUtilities.Kind.HONEW||!magic.suppressedAt(level,at);
            }
            public boolean allowsFlight(LbcThrownUtilities.Kind kind,ServerLevel level,Vec3 from,Vec3 to){
                return kind!=LbcThrownUtilities.Kind.HONEW||!Double.isFinite(magic.suppressionFraction(level,from,to));
            }
            public boolean allowsPayload(LbcThrownUtilities.Kind kind,ServerPlayer owner,ServerPlayer target){
                return kind!=LbcThrownUtilities.Kind.HONEW||!magic.suppressedAt(target.level(),target.position());
            }
        });
        this.teleportGadgets.configureImba(new LbcTeleportGadgets.ImbaPolicy(){
            public boolean launch(ServerPlayer player){return !magic.mechanismSuppressedAt(player.level(),player.position(),24);}
            public boolean write(ServerPlayer player,ServerLevel level,net.minecraft.core.BlockPos pos,MapManager.BlockSnapshot snapshot,LbcIndirectKills.Owner cause){
                return writeOwnedTerrain(level,pos,snapshot.state(),cause);
            }
        });
        this.cunny.policy(LbcCunny.Part.ACTIVATION,LbcCunny.Suppression.MAGIC);this.cunny.policy(LbcCunny.Part.PAIR,LbcCunny.Suppression.MAGIC);this.imbaAxe=new LbcImbaAxe(game);this.cinema=new LbcAbsoluteCinema(game);this.phoenix=new LbcPhoenixSkill(game);
        this.bridgeBuilder=new LbcBridgeBuilder(game,new LbcBridgeBuilder.Policy(){
            public boolean launch(LivingEntity author,ServerLevel level,Vec3 at){
                if(!game.playing()||game.stage()==GameController.Stage.ENDING||game.maps().busy()
                        ||!LbcDimensionItems.ordinary(level)||!LbcBedwarsRoleGuards.publication(level)
                        ||author==null||!author.isAlive()||author.isRemoved()||author.level()!=level
                        ||magic.mechanismSuppressedAt(level,at)
                        ||actionsBlocked(author)||!wands.validRoleTarget(author,true))return false;
                return !(author instanceof ServerPlayer p)||!game.isObserver(p)&&!game.awaitingRespawn(p.getUUID())
                        &&game.canUseGameplayItems(p)&&!wands.inputTimeStopped(p);
            }
            public boolean write(LivingEntity author,ServerLevel level,net.minecraft.core.BlockPos at,MapManager.BlockSnapshot cell,LbcIndirectKills.Owner cause){
                return writeOwnedTerrain(level,at,cell.state(),cause);
            }
        });
        this.badApple=new LbcBadApple(game,new LbcBadApple.Policy(){
            public boolean admittedLaunch(ServerPlayer p,ServerLevel level,Vec3 at){return game.playing()&&game.stage()!=GameController.Stage.ENDING&&!game.maps().busy()&&LbcDimensionItems.ordinary(level)&&LbcBedwarsRoleGuards.publication(level)&&(p==null||p.isAlive()&&!p.isRemoved()&&!game.isObserver(p)&&game.canUseGameplayItems(p));}
            public boolean admittedCell(ServerPlayer p,ServerLevel level,net.minecraft.core.BlockPos pos){return level.isInValidBounds(pos)&&LbcBedwarsRoleGuards.publication(level);}
            public boolean write(ServerPlayer p,ServerLevel level,net.minecraft.core.BlockPos pos,net.minecraft.world.level.block.state.BlockState wanted,LbcIndirectKills.Owner cause){
                return writeOwnedTerrain(level,pos,wanted,cause);
            }
            public boolean restore(ServerPlayer p,ServerLevel level,net.minecraft.core.BlockPos pos,MapManager.BlockSnapshot original,LbcIndirectKills.Owner cause){
                if(!level.hasChunkAt(pos)||!LbcBedwarsRoleGuards.publication(level))return false;
                indirectKills.capturedWorldChanges(level,cause,()->{
                    if(level==game.maps().level())game.maps().recordBlockChange(pos);
                    indirectKills.supportRemoved(level,cause,pos);
                    game.maps().restoreSnapshot(level,pos,original,net.minecraft.world.level.block.Block.UPDATE_CLIENTS|net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE|net.minecraft.world.level.block.Block.UPDATE_SUPPRESS_DROPS|net.minecraft.world.level.block.Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS);
                });
                return level.getBlockState(pos)==original.state();
            }
        });
        this.rainbowAura=new LbcRainbowAura(game,p->true,(p,t)->t.getType().builtInRegistryHolder().is(auraMobs)&&wands.target(p,t));
        this.projectileLevelups=new LbcProjectileLevelups(game,new LbcProjectileLevelups.Policy(){
            public boolean hasLevelup(ServerPlayer p,int id){return game.lbc().hasLevelup(p,id);}
            public boolean auraTarget(ServerPlayer p,Entity e){return wands.validRoleTarget(e,false)&&!cloneSkills.protectedFamilyActor(e);}
        });
        this.psychblindSkill=new LbcPsychblindSkill(game,new LbcPsychblindSkill.Policy(){
            public boolean selected(ServerPlayer p){return game.lbc().hasSkill(p,36);}
            public boolean acquirable(ServerPlayer p,LivingEntity target){return target!=p&&wands.validRoleTarget(target,false);}
            public boolean target(ServerPlayer p,LivingEntity target){return psycho.doppelTarget(p,target);}
        });
        this.championSkill=new LbcChampionSkill(game,p->true,(p,t)->wands.projectileTarget(p,t,true));
        this.manaVampireSkill=new LbcManaVampireSkill(game,p->!magic.suppressed(p),(p,t)->wands.projectileTarget(p,t,true)&&!magic.suppressedAt((ServerLevel)t.level(),t.position()));
        this.stoneGolemSkill=new LbcStoneGolemSkill(game,p->!magic.suppressed(p),2);
        this.godClaw=new LbcGodClawSkill(game,new LbcGodClawSkill.Policy(){
            public boolean owner(ServerPlayer p){return !magic.suppressed(p);}
            public boolean cell(ServerPlayer p,ServerLevel level,net.minecraft.core.BlockPos pos){return !magic.homeMarkerSuppressedAt(level,net.minecraft.world.phys.Vec3.atCenterOf(pos));}
            public boolean target(ServerPlayer p,Entity e){return !LbcGreed.active(e)&&!cloneSkills.protectedFamilyActor(e)&&!magic.homeMarkerSuppressedAt((ServerLevel)e.level(),e.position());}
            public boolean removeFamily(ServerPlayer p,Entity e){if(!(e instanceof LbcWtf.Chef))return false;if(consuming.summonVoidMan(p,e.position()))wtf.erase(e);return true;}
            public boolean summonVoidMan(ServerPlayer p,net.minecraft.world.phys.Vec3 pos){return consuming.summonVoidMan(p,pos);}
        });
        this.cloneSkills=new LbcCloneSkills(game);this.cloneSkills.installAdapter(new CloneActorStates(game));
        this.steampunkGlove=new LbcSteampunkGlove(game);
        this.steampunkHook=new LbcSteampunkHook(game);
        this.oreshek = new LbcOreshek(game);
        this.legacyEffects = new LbcLegacyEffects(game);
        this.armorSets = new LbcArmorSets(game);
        this.shulkerArmor = new LbcShulkerArmor(game);
        this.inventoryHazards = new LbcInventoryHazards(game);
        this.eternalWealth = new LbcEternalWealth(game);
        this.nexusWires=new LbcNexusWires(game);
        this.nexusCompass=new LbcNexusCompass(game,p->game.items().magic().suppressed(p));
        this.nexusTools=new LbcNexusTools(game);
        this.nexusCombat=new LbcNexusCombat(game);
        this.nexusAcquisition=new LbcNexusAcquisition(game);
        this.supernova=new LbcSupernova(game,new LbcSupernova.GlobalActions(){
            public boolean canBegin(ServerLevel level,UUID owner){return game.canBeginSupernova(level,owner);}
            public void preparingMap(UUID event,UUID owner,LbcIndirectKills.Owner cause){game.prepareSupernovaMap(event,owner,cause);}
            public void replaceMap(UUID event,UUID owner,LbcIndirectKills.Owner cause){game.replaceSupernovaMap(event,owner,cause);}
            public void finished(UUID event,UUID owner,boolean success){game.finishSupernovaMap(event,owner,success);}
        },()->!game.vanity().capturePreparing()&&!game.supernovaMapTransition());
        this.chargedBows=new LbcChargedBows(game,(owner,weapon,family)->LbcBeamAmmo.capture(game,owner,weapon,family));
        this.balance=new LbcBalance(game,game::activateBalance,game::balanceLegacy);
        this.balance.woolPolicy(new LbcBalance.WoolPolicy(){
            public boolean allowsLaunch(ServerPlayer owner,InteractionHand hand){return !magic.mechanismSuppressedAt(owner.level(),owner.position(),20);}
            public boolean allowsField(ServerLevel level,Vec3 position){return !magic.mechanismSuppressedAt(level,position,20);}
        });
        this.lightsabers=new LbcNovemberLightsabers(game,p->true);
        this.seasonal=new LbcSeasonalEvents(game);
        this.pozdmanBot=new LbcPozdmanBot(game,p->!magic.mechanismSuppressedAt(p.level(),p.position())&&!magic.artifactSuppressedAt(p.level(),p.position()));
        this.cursedPumpkin=new LbcCursedPumpkin(game);
        this.cannedFood = new LbcCannedFood(game);
        this.deathCompass = new LbcDeathCompass(game);
        this.malevich = new LbcMalevich(game);
        this.metalPipe = new LbcMetalPipe(game);
        this.moiseiBoots = new LbcMoiseiBoots(game);
        this.regenerationBelt = new LbcRegenerationBelt(game);regenerationBelt.commandBase(rainbowAura::regenerationBase);
        this.quiver = new LbcQuiver(game);
        this.sheep = new LbcSheep(game,mana);
        this.polymorph = new LbcPolymorph(game);
        this.hedgehog = new LbcHedgehog(game,mana);
        this.godHedgehog = new LbcGodHedgehog(game);
        this.hedgehogSpikes = new LbcHedgehogSpikes(game);
        this.hedgehogDimensions = new LbcHedgehogDimensions(game);
        mana.score(net.minecraft.world.scores.ScoreHolder.forNameOnly("soulcorruption_wand_mana_use"),"lbc.math").set(1500);
        mana.score(net.minecraft.world.scores.ScoreHolder.forNameOnly("vex_wand_mana_use"),"lbc.math").set(700);
        this.wtf = new LbcWtf(game);
        mana.score(net.minecraft.world.scores.ScoreHolder.forNameOnly("fartus_nadristailo_mana_use"),"lbc.math").set(1250);
        this.babylonEffects = new LbcBabylonEffects(game,mana);
        this.voidArcanum = new LbcVoidArcanum(game);
        mana.score(net.minecraft.world.scores.ScoreHolder.forNameOnly("void_arcanum_mana_activate"),"lbc.math").set(4000);
        mana.score(net.minecraft.world.scores.ScoreHolder.forNameOnly("void_arcanum_mana_tick"),"lbc.math").set(11);
        mana.score(net.minecraft.world.scores.ScoreHolder.forNameOnly("void_arcanum_mana_tick_sec"),"lbc.math").set(220);
        this.iceWand = new LbcIceWand(game);
        this.snowferz = new LbcSnowferz(game);
        this.iceMaterials = new LbcIceMaterials(game,mana);
        mana.score(net.minecraft.world.scores.ScoreHolder.forNameOnly("ice_wand_shift_mana_use"),"lbc.math").set(200);
        this.acidCorruption = new LbcAcidCorruption(game);
        this.corruptedGlyphs = new LbcCorruptedGlyphs(game);
        this.gaycasterAcademy = new LbcGaycasterAcademy(game);
        this.advancedSnow = new LbcAdvancedSnow(game);
        this.enderWiki = new LbcEnderWiki(game);
        this.libraryRandom = new LbcLibraryRandom(game);
        this.neutral = new LbcNeutral(game);
        this.nyauwuCrafting = new LbcNyauwuCrafting(game);
        this.bloodConfuse = new LbcBloodConfuse(game);
        this.evokerBass = new LbcEvokerBass(game);
        this.lifestealer = new LbcLifestealer(game);
        this.mobgun = new LbcMobgun(game);
        this.duplicating = new LbcDuplicating(game);
        this.academy = new LbcAcademy(game);
        this.indirectKills = new LbcIndirectKills(game);
        this.stonekivi = new LbcStonekivi(game);
        this.tanner = new LbcTanner(game);
        this.kiuas = new LbcKiuas(game,mana);
        this.blaze = new LbcBlaze(game);
        this.psycho = new LbcPsycho(game);
        this.summons = new LbcSummons(game,mana);
        this.syringe = new LbcSyringe(game);
        this.communism = new LbcCommunism(game);
        this.specialTools = new LbcSpecialTools(game);
        this.totems = new LbcTotems(game);
        this.homing = new LbcHoming(game);
        this.bolts = new LbcBolts(game);
        this.lightningAcquisition = new LbcLightningAcquisition(game);
        this.bridgeBuilder.prepare();this.cunnyTerrain.prepare();this.imbaTerrainUtilities.prepare();
        this.summons.prepare();this.trollBox.prepare();LbcGayradar.prepare(game);
        this.nukeEvent.prepare();apocalypseEvents.prepare();
    }

    public String epoch() { return entityEpochTag; }
    public boolean currentEpoch(String value) { return entityEpochTag.equals(value); }
    public boolean currentEpoch(Entity entity) { return entity.entityTags().contains(entityEpochTag); }
    public boolean debugItemUseWindow() {
        return game.inLobby() || game.stage() == GameController.Stage.LOADING;
    }
    public boolean debugItemUseWindowOrCountdown() {
        return debugItemUseWindow() || game.stage() == GameController.Stage.COUNTDOWN;
    }
    public LbcClouds clouds() { return clouds; }
    public LbcTrinkets trinkets() { return trinkets; }
    public LbcReactiveTrinkets reactiveTrinkets(){return reactiveTrinkets;}
    public LbcRainbowAura rainbowAura(){return rainbowAura;}
    public LbcPsychblindSkill psychblindSkill(){return psychblindSkill;}
    public LbcProjectileLevelups projectileLevelups(){return projectileLevelups;}
    public LbcBadApple badApple(){return badApple;}
    public LbcBridgeBuilder bridgeBuilder(){return bridgeBuilder;}
    public LbcImbaAxe imbaAxe(){return imbaAxe;}
    public LbcMellstroy mellstroy(){return mellstroy;}
    public LbcMellstroyCrafting mellstroyCrafting(){return mellstroyCrafting;}
    public LbcCunny cunny(){return cunny;}
    public LbcCunnyTerrain cunnyTerrain(){return cunnyTerrain;}
    public LbcImbaTerrainUtilities imbaTerrainUtilities(){return imbaTerrainUtilities;}
    public LbcWhiteArrows whiteArrows(){return whiteArrows;}
    public LbcImbaShovel imbaShovel(){return imbaShovel;}
    public LbcImbaHoe imbaHoe(){return imbaHoe;}
    public LbcImbaPickaxe imbaPickaxe(){return imbaPickaxe;}
    public LbcDiamondifier diamondifier(){return diamondifier;}
    public LbcRailroad railroad(){return railroad;}
    public LbcMysticalTree mysticalTree(){return mysticalTree;}
    public LbcFunnyTnt funnyTnt(){return funnyTnt;}
    public LbcDeltaTnt deltaTnt(){return deltaTnt;}
    public LbcHomingArrows homingArrows(){return homingArrows;}
    public LbcKapusta kapusta(){return kapusta;}
    public LbcPumpkinator pumpkinator(){return pumpkinator;}
    public LbcThrownUtilities thrownUtilities(){return thrownUtilities;}
    public boolean useCunny(ServerPlayer p,InteractionHand hand){
        if(LbcCunnyItems.slab(p.getItemInHand(hand)))return cunny.use(p,hand);
        return !actionsBlocked(p)&&!magic.suppressed(p)&&!magic.suppressedAt(p.level(),p.getEyePosition())&&cunnyTerrain.castJungle(p,hand);
    }
    public boolean useMellstroy(ServerPlayer player,InteractionHand hand){return mellstroy.use(player,hand);}
    public LbcAbsoluteCinema cinema(){return cinema;}
    public LbcPhoenixSkill phoenix(){return phoenix;}
    public LbcCosmetics cosmetics(){return cosmetics;}
    /** Shared admitted terrain write for the existing native paint/cosmetic producers. */
    public boolean writeOwnedTerrain(ServerLevel level,net.minecraft.core.BlockPos pos,net.minecraft.world.level.block.state.BlockState wanted,LbcIndirectKills.Owner cause){
        return writeOwnedTerrain(level,pos,wanted,cause,false);
    }
    /** Strict source fills also suppress native on-place side effects such as powered TNT ignition. */
    public boolean writeOwnedTerrain(ServerLevel level,net.minecraft.core.BlockPos pos,net.minecraft.world.level.block.state.BlockState wanted,LbcIndirectKills.Owner cause,boolean strict){
        if(!level.hasChunkAt(pos)||!level.isInValidBounds(pos)||!LbcBedwarsRoleGuards.publication(level))return false;
        var arena=LbcBedwarsArena.at(level);if(arena!=null&&!arena.allowsType(level,pos,wanted))return false;
        indirectKills.capturedWorldChanges(level,cause,()->{
            if(level==game.maps().level())game.maps().recordBlockChange(pos);
            indirectKills.supportRemoved(level,cause,pos);
            level.setBlock(pos,wanted,net.minecraft.world.level.block.Block.UPDATE_CLIENTS|net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE|net.minecraft.world.level.block.Block.UPDATE_SUPPRESS_DROPS|net.minecraft.world.level.block.Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS|(strict?net.minecraft.world.level.block.Block.UPDATE_SKIP_ON_PLACE:0));
        });
        return level.getBlockState(pos)==wanted;
    }
    public LbcTrinketArrows trinketArrows() { return trinketArrows; }
    public LbcShulkerBow shulkerBow(){return shulkerBow;}
    public LbcMadokaBow madokaBow(){return madokaBow;}
    public LbcFrost frost() { return frost; }
    public LbcMagic magic() { return magic; }
    public LbcRadarDisplays radar(){return radar;}
    public LbcMana mana() { return mana; }
    public LbcWands wands() { return wands; }
    public LbcMusicStaff musicStaff() { return musicStaff; }
    public me.skywars2.game.match.events.LbcNewYearEvent newYear(){return newYear;}
    public me.skywars2.game.items.gadgets.LbcSantaContract santaContract(){return santaContract;}
    public me.skywars2.game.entities.mobs.summons.LbcChristmasDonkey christmasDonkey(){return christmasDonkey;}
    public me.skywars2.game.entities.mobs.summons.LbcChristmasSnowman christmasSnowman(){return christmasSnowman;}
    public me.skywars2.game.genie.GenieService genie() { return genie; }
    public LbcTmtRuntime tmt() { return tmt; }
    public LbcStonekivi stonekivi() { return stonekivi; }
    public LbcTanner tanner() { return tanner; }
    public LbcKiuas kiuas() { return kiuas; }
    public LbcBlaze blaze() { return blaze; }
    public LbcPsycho psycho() { return psycho; }
    public LbcSummons summons() { return summons; }
    public LbcSyringe syringe() { return syringe; }
    public LbcCommunism communism() { return communism; }
    public LbcSpecialTools specialTools() { return specialTools; }
    public LbcTotems totems() { return totems; }
    public LbcHoming homing() { return homing; }
    public LbcBolts bolts() { return bolts; }
    public LbcLightningAcquisition lightningAcquisition() { return lightningAcquisition; }
    public LbcTerra terra() { return terra; }
    public LbcShooters shooters() { return shooters; }
    public LbcLaserMinigun laserMinigun() { return laserMinigun; }
    public LbcAk47 ak47() { return ak47; }
    public LbcVexSword vexSword() { return vexSword; }
    public LbcMagnum magnum() { return magnum; }
    public LbcRifleZoom rifleZoom() { return rifleZoom; }
    public LbcGovnomet govnomet() { return govnomet; }
    public static net.minecraft.world.item.component.ItemAttributeModifiers minigunAttributes() {
        return LbcMinigunMovement.attributes();
    }
    public void refreshMinigunMovement(ServerPlayer player) { LbcMinigunMovement.refresh(player); }
    public LbcStand stand() { return stand; }
    public LbcTimeStop timeStop() { return timeStop; }
    public NuclearVisuals nuclearVisuals() { return nuclearVisuals; }
    public BlackHoleVisuals blackHoleVisuals() { return blackHoleVisuals; }
    /** Common role/team/source guard is also checked before accepting a deferred hit. */
    public boolean allowDamage(LivingEntity victim,DamageSource source) {
        if(me.skywars2.game.world.chess.Chessroom.protectedEntity(victim)
                ||me.skywars2.game.world.chess.Chessroom.protectedEntity(source.getEntity())
                ||me.skywars2.game.world.chess.Chessroom.protectedEntity(source.getDirectEntity()))return false;
        if(LbcDimensionItems.imprinted(victim.level()))
            return (!(source.getEntity() instanceof ServerPlayer attacker)||!game.isObserver(attacker))
                    && (!(victim instanceof ServerPlayer player)||game.allowDamage(player));
        return LbcDamage.allowDamage(victim,source)
                && (!(source.getEntity() instanceof ServerPlayer attacker) || !game.isObserver(attacker) || timeStop.replaying(source)
                    || babylonEffects.currentSource(source)
                    || (LbcTntDrops.managed(source.getDirectEntity()) || LbcCreeperDrops.managed(source.getDirectEntity())
                        || LbcIncomingArtifacts.managed(source.getDirectEntity()) || LbcEdibleSpells.managed(source.getDirectEntity()) || LbcNukeEvent.managed(source.getDirectEntity())
                        || spellSources.wild(source.getDirectEntity()) || LbcKapusta.wild(source.getDirectEntity()) || LbcChaosTrapActors.managed(source.getDirectEntity())
                        || LbcMoiseiBoots.managed(source.getDirectEntity()) || quiver.managedSecondary(source.getDirectEntity()) || babylonEffects.managedSecondary(source.getDirectEntity())
                        || source.getDirectEntity()!=null&&source.getDirectEntity().entityTags().contains("skywars2.quiver.fang")
                        || LbcCageDrops.managed(source.getDirectEntity()) || LbcPotionSpawnerDrops.managed(source.getDirectEntity())
                        || LbcTransformator.managed(source.getDirectEntity()) || LbcVexSword.managed(source.getDirectEntity())
                        || LbcDroneDrops.managed(source.getDirectEntity()) || LbcGodHedgehog.managed(source.getDirectEntity())
                        || LbcHedgehog.managed(source.getDirectEntity()) || SauvojenMeditation.managed(source.getDirectEntity()))
                        && currentEpoch(source.getDirectEntity()))
                && (!(victim instanceof ServerPlayer player) || game.allowDamage(player))
                && wands.allowDamage(victim,source) && kfcRewards.allowDamage(victim,source)
                && inventoryHazards.allowDamage(victim,source)
                && moiseiBoots.canAffect(source.getDirectEntity(),victim) && quiver.canAffect(source.getDirectEntity(),victim) && babylonEffects.canAffect(source.getDirectEntity(),victim)
                && helicopterEncounter.allowDamage(victim,source) && tntDrops.allowDamage(victim,source) && creeperDrops.allowDamage(victim,source) && zombieTntDrops.canAffect(source.getDirectEntity(),victim)
                && transformator.canAffect(source.getDirectEntity(),victim)
                && godHedgehog.canAffect(source.getDirectEntity(),victim)
                && stalin.canAffect(source.getDirectEntity(),victim)
                && luckyPigs.canAffect(source.getDirectEntity(),victim)
                && beeDrops.canAffect(source.getDirectEntity(),victim)
                && slabDrops.canAffect(source.getDirectEntity(),victim)
                && creatureDrops.canAffect(source.getDirectEntity(),victim)
                && potionSpawnerDrops.canAffect(source.getDirectEntity(),victim)
                && droneDrops.canAffect(source.getDirectEntity(),victim)
                && antDrops.canAffect(source.getDirectEntity(),victim)
                && chaosTrapActors.canAffect(source.getDirectEntity(),victim)
                && clouds.sourceAcidCanAffect(source.getDirectEntity(),victim);
    }
    public LbcKfcFood kfcFood() { return kfcFood; }
    public LbcKfcRewards kfcRewards() { return kfcRewards; }
    public LbcHelicopterEncounter helicopterEncounter() { return helicopterEncounter; }
    public LbcCrocodildo crocodildo(){return crocodildo;}
    public LbcSpecialDrops chestDrops() { return specialDrops; }
    public LbcSpecialDrops specialDrops() { return specialDrops; }
    public LbcFamilyDrops familyDrops() { return familyDrops; }
    public LbcTeleportGadgets teleportGadgets() { return teleportGadgets; }
    public LbcLuckyPigs luckyPigs() { return luckyPigs; }
    public LbcEnzanDrop enzanDrop() { return enzanDrop; }
    public LbcLibraryDrop libraryDrop() { return libraryDrop; }
    public LbcBeeDrop beeDrops() { return beeDrops; }
    public LbcOpAnvilDrop opAnvilDrops() { return opAnvilDrops; }
    public LbcSlabDrops slabDrops() { return slabDrops; }
    public LbcFeedbackDrops feedbackDrops() { return feedbackDrops; }
    public LbcCreatureDrops creatureDrops() { return creatureDrops; }
    public LbcPotionSpawnerDrops potionSpawnerDrops() { return potionSpawnerDrops; }
    public LbcIslandDrops islandDrops() { return islandDrops; }
    public LbcPortalDrops portalDrops() { return portalDrops; }
    public LbcLuckyRoomDrops luckyRoomDrops() { return luckyRoomDrops; }
    public LbcPisaDrops pisaDrops() { return pisaDrops; }
    public LbcAntigravity antigravity() { return antigravity; }
    public LbcUltraponos ultraponos() { return ultraponos; }
    public LbcReactive reactive() { return reactive; }
    public LbcTransformator transformator() { return transformator; }
    public LbcStalin stalin() { return stalin; }
    public LbcSkyHazards skyHazards() { return skyHazards; }
    public LbcDroneDrops droneDrops() { return droneDrops; }
    public LbcHohlopitek hohlopitek() { return hohlopitek; }
    public LbcAntDrops antDrops() { return antDrops; }
    public LbcTntDrops tntDrops() { return tntDrops; }
    public LbcCreeperDrops creeperDrops() { return creeperDrops; }
    public LbcCageDrops cageDrops() { return cageDrops; }
    public LbcHoleDrops holeDrops() { return holeDrops; }
    public LbcCorrosionDrops corrosionDrops() { return corrosionDrops; }
    public LbcZombieTntDrops zombieTntDrops() { return zombieTntDrops; }
    public LbcFallingNetheriteDrops fallingNetheriteDrops() { return fallingNetheriteDrops; }
    public LbcHomes homes() { return homes; }
    /** Запрет действий общий, но физика льда и электрического оглушения различается. */
    public boolean actionsBlocked(net.minecraft.world.entity.LivingEntity entity) {
        if(me.skywars2.game.world.chess.Chessroom.protectedEntity(entity))return true;
        return entity instanceof ServerPlayer player && game.vanity().blocked(player) || polymorph.active(entity) || frost.isFrozen(entity) || shooters.stunned(entity) || timeStop.frozen(entity)
                ||entity instanceof ServerPlayer player&&fpvDrone.controlling(player);
    }
    public LbcElectro electro() { return electro; }
    public ProjectileLifetimes lifetimes() { return lifetimes; }
    public LbcExasperato exasperato() { return exasperato; }
    public LbcExoperso exoperso() { return exoperso; }
    public LbcStone stone() { return stone; }
    public LbcBedrock bedrock() { return bedrock; }
    public LbcBlind blind() { return blind; }
    public LbcAir air() { return air; }
    public LbcTeleport teleport() { return teleport; }
    public LbcRuby ruby() { return ruby; }
    public LbcConsuming consuming() { return consuming; }
    public LbcPrism prism() { return prism; }
    public LbcAwakenedAcid awakenedAcid() { return awakenedAcid; }
    public LbcErecto erecto() { return erecto; }
    public LbcFartus fartus() { return fartus; }
    public LbcHalloweenWind halloweenWind() { return halloweenWind; }
    public LbcSoulhunter soulhunter() { return soulhunter; }
    public LbcSoulless soulless() { return soulless; }
    public LbcDanmaku danmaku() { return danmaku; }
    public LbcSauvojen sauvojen() { return sauvojen; }
    public LbcFevgaleaStar fevgaleaStar() { return fevgaleaStar; }
    public LbcChargedSwords chargedSwords() { return chargedSwords; }
    public LbcKaraSlabs karaSlabs() { return karaSlabs; }
    public LbcClassicMelee classicMelee() { return classicMelee; }
    public LbcDevilSword devilSword() { return devilSword; }
    public LbcPendingCombat pendingCombat() { return pendingCombat; }
    public LbcPendingSwords pendingSwords() { return pendingSwords; }
    public LbcIncomingArtifacts incomingArtifacts() { return incomingArtifacts; }
    public me.skywars2.game.items.wands.LbcTinyWandInteractions tinyWands(){return tinyWands;}
    public LbcReactiveArtifacts reactiveArtifacts() { return reactiveArtifacts; }
    public LbcJumpArtifacts jumpArtifacts() { return jumpArtifacts; }
    public LbcTraveller traveller() { return traveller; }
    public LbcPopit popit() { return popit; }
    public LbcOrdinaryAccessories ordinaryAccessories() { return ordinaryAccessories; }
    public LbcArmorSets armorSets() { return armorSets; }
    public LbcChaosTraps chaosTraps() { return chaosTraps; }
    public LbcSpellSource spellSources() { return spellSources; }
    public LbcApocalypseEvents apocalypseEvents(){return apocalypseEvents;}
    public LbcApocalypseActors apocalypseActors(){return apocalypseActors;}
    public LbcShishEncounter shishEncounter(){return shishEncounter;}
    public LbcWitchClaims witchClaims(){return witchClaims;}
    public LbcWitchLust witchLust(){return witchLust;}
    public LbcWitchPassives witchPassives(){return witchPassives;}
    public LbcWitchWrath witchWrath(){return witchWrath;}
    public LbcWitchGluttony witchGluttony(){return witchGluttony;}
    public LbcWitchIndolence witchIndolence(){return witchIndolence;}
    public LbcIndolenceFingers indolenceFingers(){return indolenceFingers;}
    public LbcFpvDrone fpvDrone(){return fpvDrone;}
    public LbcChaosTrapActors chaosTrapActors() { return chaosTrapActors; }
    public LbcSauvojenBoss sauvojenBoss() { return sauvojenBoss; }
    public LbcInfinity infinity() { return infinity; }
    public LbcAimbobRewards aimbobRewards() { return aimbobRewards; }
    public LbcMagicBean magicBean() { return magicBean; }
    public LbcAttributeFood attributeFood() { return attributeFood; }
    public LbcEdibleSpells edibleSpells() { return edibleSpells; }
    public LbcFoodStatuses foodStatuses() { return foodStatuses; }
    public LbcNukeEvent nukeEvent() { return nukeEvent; }
    public LbcNamedFoods namedFoods(){return namedFoods;}
    public LbcFoodLifecycle foodLifecycle(){return foodLifecycle;}
    public LbcOreshek oreshek(){return oreshek;}
    public LbcLegacyEffects legacyEffects(){return legacyEffects;}
    /** Attach raw food score writes to their existing consumers without adding another dose. */
    public void adoptRawFoodStatuses(ServerPlayer player){
        LbcParasite.reconcile(player);
        blaze.adoptRawFoodStatuses(player);awakenedAcid.adoptRawFoodStatuses(player);erecto.adoptRawFoodStatuses(player);
        psycho.adoptRawFoodStatuses(player);electro.adoptRawFoodStatuses(player);frost.adoptRawFoodStatuses(player);
        acidCorruption.adoptRawFoodStatuses(player);kfcFood.adoptRawFoodStatuses(player);blind.adoptRawFoodStatuses(player);
        babylonEffects.adoptRawFoodStatuses(player);quiver.adoptRawFoodStatuses(player);kiuas.adoptRawFoodStatuses(player);
        mana.loaded(player);homing.adoptRawFoodStatuses(player);legacyEffects.adoptRawFoodStatuses(player);
        int skill=mana.hudValue(player,"skill_issue");if(skill>0&&!magic.rejectCustomDebuff(player))
            turnCurses.computeIfAbsent(player.getUUID(),p->new TurnCurse(player)).remaining=skill;
    }
    public OwnedEffectLayers ownedEffects() { return ownedEffects; }
    public LbcShulkerArmor shulkerArmor() { return shulkerArmor; }
    public LbcInventoryHazards inventoryHazards() { return inventoryHazards; }
    public LbcEternalWealth eternalWealth() { return eternalWealth; }
    public LbcNexusWires nexusWires(){return nexusWires;}
    public LbcNexusCompass nexusCompass(){return nexusCompass;}
    public LbcNexusTools nexusTools(){return nexusTools;}
    public LbcNexusCombat nexusCombat(){return nexusCombat;}
    public LbcNexusAcquisition nexusAcquisition(){return nexusAcquisition;}
    public LbcSupernova supernova(){return supernova;}
    public LbcChargedBows chargedBows(){return chargedBows;}
    public LbcBalance balance(){return balance;}
    public LbcNovemberLightsabers lightsabers(){return lightsabers;}
    public LbcSeasonalEvents seasonal(){return seasonal;}
    public LbcPozdmanBot pozdmanBot(){return pozdmanBot;}
    public LbcCursedPumpkin cursedPumpkin(){return cursedPumpkin;}
    public LbcCannedFood cannedFood() { return cannedFood; }
    public LbcDeathCompass deathCompass() { return deathCompass; }
    public LbcMalevich malevich() { return malevich; }
    public LbcMetalPipe metalPipe() { return metalPipe; }
    public LbcMoiseiBoots moiseiBoots() { return moiseiBoots; }
    public LbcRegenerationBelt regenerationBelt() { return regenerationBelt; }
    public LbcQuiver quiver() { return quiver; }
    public LbcPolymorph polymorph() { return polymorph; }
    public LbcSheep sheep() { return sheep; }
    public LbcHedgehog hedgehog() { return hedgehog; }
    public LbcGodHedgehog godHedgehog() { return godHedgehog; }
    public LbcHedgehogSpikes hedgehogSpikes() { return hedgehogSpikes; }
    public LbcHedgehogDimensions hedgehogDimensions() { return hedgehogDimensions; }
    public LbcWtf wtf() { return wtf; }
    public LbcBabylon babylon() { return babylon; }
    public LbcBabylonEffects babylonEffects() { return babylonEffects; }
    public LbcDefensiveArcanums defensiveArcanums() { return defensiveArcanums; }
    public LbcVoidArcanum voidArcanum() { return voidArcanum; }
    public void voidArcanumHandsSwapped(ServerPlayer player) { voidArcanum.handSwapped(player); }
    public LbcIceWand iceWand() { return iceWand; }
    public LbcSnowferz snowferz() { return snowferz; }
    LbcIceMaterials iceMaterials() { return iceMaterials; }
    public boolean iceCrystalHitbox(Entity target){return iceWand.clickable(target);}
    public net.minecraft.world.InteractionResult interactIceCrystal(ServerPlayer player,InteractionHand hand,Entity target,Vec3 hit){return iceWand.interact(player,hand,target,hit);}
    public boolean attackIceCrystal(ServerPlayer player,Entity target) { return iceWand.attack(player,target); }
    public LbcAcidCorruption acidCorruption() { return acidCorruption; }
    public LbcCorruptedGlyphs corruptedGlyphs() { return corruptedGlyphs; }
    public LbcGaycasterAcademy gaycasterAcademy() { return gaycasterAcademy; }
    public LbcAdvancedSnow advancedSnow() { return advancedSnow; }
    public LbcEnderWiki enderWiki() { return enderWiki; }
    public LbcLibraryRandom libraryRandom() { return libraryRandom; }
    public LbcNeutral neutral() { return neutral; }
    public LbcBloodConfuse bloodConfuse() { return bloodConfuse; }
    public LbcEvokerBass evokerBass() { return evokerBass; }
    public LbcLifestealer lifestealer() { return lifestealer; }
    public LbcMobgun mobgun() { return mobgun; }
    public LbcDuplicating duplicating() { return duplicating; }
    public LbcAcademy academy() { return academy; }
    public LbcIndirectKills indirectKills() { return indirectKills; }

    public static boolean isDynamite(ItemStack stack) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        return stack.is(Items.SNOWBALL) && data != null && data.matchedBy(DYNAMITE);
    }

    /** The vanilla spawn egg reads its entity type and marker tags directly from ENTITY_DATA. */
    public static boolean isNanobot(ItemStack stack) {
        TypedEntityData<?> data = stack.get(DataComponents.ENTITY_DATA);
        if (data == null || data.type() != EntityTypes.MARKER) return false;
        var tags = data.copyTagWithoutId().getListOrEmpty("Tags");
        for (int index = 0; index < tags.size(); index++) {
            if (tags.getStringOr(index, "").equals("nano_trapik")) return true;
        }
        return false;
    }

    /** Native snowball use retains consumption, statistics, throw sound and projectile velocity. */
    public void entityLoaded(Entity entity) {
        if(LbcDimensionItems.nexus(entity.level())){
            if(!(entity instanceof net.minecraft.world.entity.player.Player)&&entity.entityTags().add("dated")){
                entity.setNoGravity(true);entity.setSilent(true);
                if(entity instanceof net.minecraft.world.entity.Mob mob)mob.setNoAi(true);
            }
            nexusWires.loaded(entity);nexusAcquisition.loaded(entity);nexusTools.loaded(entity);
            if(entity instanceof ServerPlayer player){nexusCompass.inventoryChanged(player);nexusTools.inventoryChanged(player);}
            return;
        }
        genie.runtime().loaded(entity);
        legacyEffects.staticCharge().loaded(entity);
        if(game.bedwars()!=null)game.bedwars().auxiliaries().loaded(entity);
        communism.loaded(entity);
        trinketArrows.loaded(entity);shulkerBow.loaded(entity);madokaBow.loaded(entity);
        if(machinegunSkill.loaded(entity)&&entity.isRemoved())return;
        grimoireDungeon.capture(entity);uniwand.loaded(entity);
        spellSources.capture(entity);me.skywars2.game.combat.WeaponEnchantments.capture(entity);apocalypseEvents.inheritChild(entity);shishEncounter.inheritChild(entity);
        projectileLevelups.loaded(entity);
        railroad.loaded(entity);mysticalTree.loaded(entity);funnyTnt.loaded(entity);deltaTnt.loaded(entity);diamondifier.loaded(entity);homing.nativeLoaded(entity);homingArrows.loaded(entity);kapusta.loaded(entity);thrownUtilities.loaded(entity);
        if(entity instanceof Snowball ball&&ball.getOwner() instanceof ServerPlayer player&&!LbcApocalypseEvents.kinds(ball.getItem()).isEmpty()){
            if(apocalypseEvents.thrown(player,ball.getItem())&&LbcFartus.data(ball.getItem()).getIntOr("tmt_item",0)!=1){ball.discard();return;}
        }
        nukeEvent.inheritChild(entity);foodLifecycle.inheritChild(entity);oreshek.inheritChild(entity);
        if (entity instanceof net.minecraft.world.entity.monster.Silverfish && entity.level() instanceof ServerLevel level
                && godHedgehog.blocksSilverfish(level) && !godHedgehog.isBoss(entity)) { entity.discard(); return; }
        if (consuming.eraseLoaded(entity)) return;
        mobgun.claimChild(entity);
        frost.loaded(entity);
        pisaDrops.loaded(entity);
        antigravity.loaded(entity);
        if (entity.isRemoved()) return;
        if (hasStaleItemEpoch(entity)) {
            entity.discard();
            return;
        }
        LbcSpecialEggs.adoptFromSpawner(game, entity);
        steampunkRocket.loaded(entity);trollBox.loaded(entity);
        helicopterEncounter.loaded(entity);crocodildo.loaded(entity);
        transformator.loaded(entity);
        stalin.loaded(entity);
        indirectKills.supportEntityLoaded(entity);
        mellstroyCrafting.loaded(entity);if(entity instanceof ServerPlayer p)mellstroy.inventoryChanged(p);bridgeBuilder.loaded(entity);cosmetics.loaded(entity);badApple.loaded(entity);if(entity instanceof ItemEntity item&&!LbcBadApple.managed(item)&&LbcBadApple.recognized(item.getItem()))badApple.spawn(item);rainbowAura.loaded(entity);psychblindSkill.loaded(entity);reactiveTrinkets.loaded(entity);lightsabersLoaded(entity);pozdmanBot.loaded(entity);cursedPumpkin.loaded(entity);familyDrops.loaded(entity);specialDrops.loaded(entity);eternalWealth.loaded(entity);nexusWires.loaded(entity);nexusAcquisition.loaded(entity);supernova.loaded(entity);balance.loaded(entity);chargedBows.loaded(entity);nexusTools.loaded(entity);if(entity instanceof ServerPlayer p){nexusCompass.inventoryChanged(p);nexusTools.inventoryChanged(p);balance.inventoryChanged(p);touhouCollectibles.inventoryChanged(p);}looseRewards.loaded(entity);specialFireballs.loaded(entity);legacySlabs.loaded(entity);rasengan.loaded(entity);fallingHedgehogs.loaded(entity);
        spellSources.loaded(entity);apocalypseEvents.loaded(entity);apocalypseActors.loaded(entity);witchGluttony.loaded(entity);witchIndolence.loaded(entity);indolenceFingers.loaded(entity);witchLust.loaded(entity);shishEncounter.loaded(entity);
        chaosTrapActors.loaded(entity);
        sauvojenBoss.loaded(entity);grimoireRooms.loaded(entity);grimoireBoss.loaded(entity);
        magicBean.loaded(entity);fpvDrone.loaded(entity);
        polymorph.loaded(entity);
        edibleSpells.loaded(entity);
        nukeEvent.loaded(entity);foodLifecycle.loaded(entity);oreshek.loaded(entity);
        luckyPigs.loaded(entity);
        libraryDrop.loaded(entity);
        beeDrops.loaded(entity);
        opAnvilDrops.loaded(entity);
        slabDrops.loaded(entity);
        creatureDrops.loaded(entity);
        armorSets.loaded(entity);
        if(entity instanceof Projectile shot)armorSets.phantom().projectile(shot);
        potionSpawnerDrops.loaded(entity);
        droneDrops.loaded(entity);
        antDrops.loaded(entity);
        tntDrops.loaded(entity);
        inventoryHazards.loaded(entity);
        malevich.loaded(entity);
        metalPipe.loaded(entity);
        pendingCombat.loaded(entity);
        pendingSwords.loaded(entity);
        incomingArtifacts.loaded(entity);
        tinyWands.loaded(entity);
        moiseiBoots.loaded(entity);
        quiver.loaded(entity);
        reactiveArtifacts.loaded(entity);
        creeperDrops.loaded(entity);
        cageDrops.loaded(entity);
        zombieTntDrops.loaded(entity);
        fallingNetheriteDrops.loaded(entity);
        homes.loaded(entity);
        lightningAcquisition.loaded(entity);
        terra.loaded(entity);
        totems.loaded(entity);
        lifetimes.loaded(entity);
        exasperato.loaded(entity);
        exoperso.loaded(entity);
        stone.loaded(entity);
        blind.loaded(entity);
        air.loaded(entity);
        teleport.loaded(entity);
        ruby.loaded(entity);
        consuming.loaded(entity);
        prism.loaded(entity);
        iceWand.loaded(entity);
        snowferz.loaded(entity);
        voidArcanum.loaded(entity);
        babylon.loaded(entity);
        fartus.loaded(entity);
        halloweenWind.loaded(entity);seasonal.loaded(entity);
        soulless.loaded(entity);
        danmaku.loaded(entity);
        sauvojen.loaded(entity);
        chargedSwords.loaded(entity);
        musicStaff.loaded(entity);christmasDonkey.loaded(entity);
        karaSlabs.loaded(entity);
        sheep.loaded(entity);
        hedgehog.loaded(entity);
        godHedgehog.loaded(entity);
        hedgehogSpikes.loaded(entity);
        wtf.loaded(entity);
        babylonEffects.loaded(entity);
        acidCorruption.loaded(entity);
        corruptedGlyphs.loaded(entity);
        gaycasterAcademy.loaded(entity);
        kiuas.loaded(entity);
        advancedSnow.loaded(entity);
        neutral.loaded(entity);
        nyauwuCrafting.loaded(entity);
        evokerBass.loaded(entity);
        lifestealer.loaded(entity);
        govnomet.loaded(entity);bouncingPoop.loaded(entity);
        mobgun.loaded(entity);
        if (academy.loaded(entity)) return;
        if (vexSword.loaded(entity)) return;
        if (shooters.loaded(entity)) { markCurrentItemEpoch(entity); return; }
        if (magic.loaded(entity)) { markCurrentItemEpoch(entity); return; }
        if (clouds.loaded(entity)) { markCurrentItemEpoch(entity); return; }
        blaze.loaded(entity);
        psycho.loaded(entity);
        summons.loaded(entity);
        syringe.loaded(entity);
        homing.loaded(entity);
        bolts.loaded(entity);
        stand.loaded(entity);
        if (trinkets.loaded(entity)) { markCurrentItemEpoch(entity); return; }
        if (entity instanceof ItemEntity item && game.playing() && LbcDimensionItems.crafting(game,item.level()) && rocketIngredient(item.getItem())) {
            rocketCraftDrops.add(item);
        }
        if (entity instanceof Marker marker && marker.entityTags().contains("nano_trapik")) {
            if ((game.playing() || debugItemUseWindow()) && inArena(marker)) {
                markCurrentItemEpoch(marker);
                nanoTraps.add(marker);
            } else marker.discard();
            return;
        }
        if (entity instanceof PrimedTnt tnt && tnt.entityTags().contains(entityEpochTag)
                && !tnt.entityTags().contains(LbcHelicopterEncounter.ATTACK)&&!LbcSpecialFireballs.managed(tnt)) {
            if (inArena(tnt)) dynamites.add(tnt);
            else tnt.discard();
            return;
        }
        if (!(entity instanceof Snowball snowball) || !isDynamite(snowball.getItem())) return;
        if (snowball.getOwner() instanceof ServerPlayer owner && active(owner) && inArena(snowball)) {
            markCurrentItemEpoch(snowball);
            pendingThrows.add(snowball);
        } else snowball.discard();
    }

    /** Массовые заклинания затрагивают и лёгкие снаряды, у которых нет отдельной native entity. */
    public void transformSpellOrigins(ServerLevel level,java.util.function.UnaryOperator<Vec3> transform) {
        kapusta.transformOrigins(level,transform);pumpkinator.transformOrigins(level,transform);
        danmaku.transformOrigins(level,transform);consuming.transformOrigins(level,transform);
        wands.transformOrigins(level,transform);
        sauvojen.transformOrigins(level,transform);
        electro.transformOrigins(level,transform);
        bolts.transformOrigins(level,transform);
        blaze.transformOrigins(level,transform);
        blind.transformOrigins(level,transform);
        steampunkHook.transformOrigins(level,transform);
        homing.transformOrigins(level,transform);
        duplicating.transformOrigins(level,transform);
        stand.transformOrigins(level,transform);
    }
    public void entityUnloaded(Entity entity) {
        me.skywars2.game.combat.WeaponEnchantments.unloaded(entity);
        genie.runtime().unloaded(entity);
        legacyEffects.staticCharge().unloaded(entity);
        steampunkRocket.unloaded(entity);trollBox.removed(entity);
        railroad.unloaded(entity);mysticalTree.unloaded(entity);funnyTnt.unloaded(entity);deltaTnt.unloaded(entity);diamondifier.unloaded(entity);homingArrows.unloaded(entity);kapusta.unloaded(entity);thrownUtilities.unloaded(entity);
        if(game.bedwars()!=null)game.bedwars().auxiliaries().unloaded(entity);
        fallingHedgehogs.unloaded(entity);
        looseRewards.unloaded(entity);specialFireballs.unloaded(entity);legacySlabs.unloaded(entity);legacySlabs.removed(entity);rasengan.unloaded(entity);
        if(entity instanceof ServerPlayer player)armorSets.phantom().forget(player);
        if(entity instanceof ServerPlayer player){supernova.leaving(player);balance.forget(player);}
        if(entity instanceof LivingEntity living)ownedEffects.forget(living);
        mellstroyCrafting.unloaded(entity);familyDrops.unloaded(entity);specialDrops.unloaded(entity);eternalWealth.unloaded(entity);nexusWires.unloaded(entity);nexusAcquisition.unloaded(entity);pozdmanBot.unloaded(entity);cursedPumpkin.unloaded(entity);supernova.unloaded(entity);balance.unloaded(entity);chargedBows.unloaded(entity);nexusTools.unloaded(entity);
        spellSources.unloaded(entity);apocalypseEvents.unloaded(entity);apocalypseActors.unloaded(entity);witchGluttony.unloaded(entity);witchIndolence.unloaded(entity);indolenceFingers.unloaded(entity);witchLust.unloaded(entity);shishEncounter.unloaded(entity);
        chaosTrapActors.unloaded(entity);
        sauvojenBoss.unloaded(entity);grimoireRooms.unloaded(entity);grimoireBoss.unloaded(entity);uniwand.unloaded(entity);
        magicBean.unloaded(entity);fpvDrone.unloaded(entity);
        polymorph.unloaded(entity);
        edibleSpells.unloaded(entity);
        nukeEvent.unloaded(entity);foodLifecycle.unloaded(entity);oreshek.unloaded(entity);
        pisaDrops.unloaded(entity);
        antigravity.unloaded(entity);
        portalDrops.unloaded(entity);
        luckyPigs.unloaded(entity);
        libraryDrop.unloaded(entity);
        beeDrops.unloaded(entity);
        opAnvilDrops.unloaded(entity);
        slabDrops.unloaded(entity);
        creatureDrops.unloaded(entity);
        potionSpawnerDrops.unloaded(entity);
        droneDrops.unloaded(entity);
        antDrops.unloaded(entity);
        tntDrops.unloaded(entity);
        creeperDrops.unloaded(entity);
        cageDrops.unloaded(entity);
        zombieTntDrops.unloaded(entity);
        fallingNetheriteDrops.unloaded(entity);
        homes.unloaded(entity);
        lightningAcquisition.unloaded(entity);
        govnomet.unloaded(entity);bouncingPoop.unloaded(entity);
        academy.unloaded(entity);
        totems.unloaded(entity);
        lifetimes.unloaded(entity);
        exasperato.unloaded(entity);
        exoperso.unloaded(entity);
        stone.unloaded(entity);
        blind.unloaded(entity);
        air.unloaded(entity);
        teleport.unloaded(entity);
        ruby.unloaded(entity);
        consuming.unloaded(entity);
        prism.unloaded(entity);
        iceWand.unloaded(entity);
        voidArcanum.unloaded(entity);
        babylon.unloaded(entity);
        fartus.unloaded(entity);
        halloweenWind.unloaded(entity);seasonal.unloaded(entity);
        soulless.unloaded(entity);
        danmaku.unloaded(entity);
        sauvojen.unloaded(entity);
        chargedSwords.unloaded(entity);
        musicStaff.unloaded(entity);christmasDonkey.unloaded(entity);
        karaSlabs.unloaded(entity);
        sheep.unloaded(entity);
        hedgehog.unloaded(entity);
        godHedgehog.unloaded(entity);
        hedgehogSpikes.unloaded(entity);
        wtf.unloaded(entity);
        babylonEffects.unloaded(entity);
        acidCorruption.unloaded(entity);
        corruptedGlyphs.unloaded(entity);
        gaycasterAcademy.unloaded(entity);
        kiuas.unloaded(entity);
        advancedSnow.unloaded(entity);
        armorSets.unloaded(entity);
        neutral.unloaded(entity);
        nyauwuCrafting.unloaded(entity);
        evokerBass.unloaded(entity);
        lifestealer.unloaded(entity);
        mobgun.unloaded(entity);
        terra.unloaded(entity);
        shooters.unloaded(entity);
        vexSword.unloaded(entity);
        stand.unloaded(entity);
        helicopterEncounter.entityUnloaded(entity);crocodildo.unloaded(entity);
        transformator.unloaded(entity);
        stalin.unloaded(entity);
        kfcRewards.entityUnloaded(entity);
        inventoryHazards.unloaded(entity);
        malevich.unloaded(entity);
        metalPipe.unloaded(entity);
        pendingCombat.unloaded(entity);
        pendingSwords.unloaded(entity);
        incomingArtifacts.unloaded(entity);
        tinyWands.unloaded(entity);
        moiseiBoots.unloaded(entity);
        quiver.unloaded(entity);
        reactiveArtifacts.unloaded(entity);
        magic.unloaded(entity);
        frost.unloaded(entity);
        clouds.unloaded(entity);
        bridgeBuilder.unloaded(entity);bridgeBuilder.removed(entity);cosmetics.unloaded(entity);badApple.unloaded(entity);badApple.removed(entity);rainbowAura.unloaded(entity);psychblindSkill.unloaded(entity);reactiveTrinkets.unloaded(entity);trinkets.unloaded(entity);trinketArrows.unloaded(entity);shulkerBow.unloaded(entity);madokaBow.unloaded(entity);
        blaze.unloaded(entity);
        psycho.unloaded(entity);
        syringe.unloaded(entity);
        communism.removed(entity);
        summons.unloaded(entity);
        homing.unloaded(entity);
        bolts.unloaded(entity);
        rocketCraftDrops.remove(entity);
        pendingThrows.remove(entity);
        dynamites.remove(entity);
        if (entity instanceof Marker marker) nanoTraps.remove(marker);
    }

    /** Only tracked item projectiles are visited; native TNT handles physics, explosion and damage. */
    private void tickDynamites() {
        // Урон может завершить матч и очистить общий буфер прямо внутри взрыва.
        for (var tnt : List.copyOf(dynamites)) {
            if (tnt.isRemoved()) { dynamites.remove(tnt); continue; }
            boolean explode=tnt.onGround() && tnt.entityTags().remove("groundbam");
            Vec3 motion = tnt.getDeltaMovement();
            // Это исходное условие по ЛЮБОЙ оси, а не проверка полной остановки вектора.
            if (tnt.entityTags().contains("dynamite") && (Mth.floor(motion.x * 100000) == 0
                    || Mth.floor(motion.y * 100000) == 0 || Mth.floor(motion.z * 100000) == 0)) {
                explode=true;
            }
            if(explode) {
                // Летящий TNT остаётся настоящей сущностью до контакта, короткий запал заменён прямым взрывом.
                dynamites.remove(tnt); tnt.discard();
                game.items().exasperato().protectedBlast(tnt.getOwner(),(ServerLevel)tnt.level(),tnt.position(),4,null);
            }
        }
        entityBatch.clear();
        // Не меняем entity manager из ENTITY_LOAD: преобразование выполняется в обычном игровом тике.
        entityBatch.addAll(pendingThrows); pendingThrows.clear();
        for (Entity entity : entityBatch) {
            var snowball = (Snowball) entity;
            if (snowball.isRemoved()) continue;
            Vec3 position = snowball.position().add(Vec3.directionFromRotation(snowball.getXRot() - 90, snowball.getYRot()));
            Vec3 motion = snowball.getDeltaMovement();
            var owner = snowball.getOwner() instanceof LivingEntity living ? living : null;
            var tnt = new PrimedTnt(snowball.level(), position.x, position.y, position.z, owner);
            tnt.setFuse(1000);
            tnt.setDeltaMovement(Mth.floor(motion.x * 10000) * 0.0001,
                    Mth.floor(motion.y * 10000) * 0.0001, Mth.floor(motion.z * 10000) * 0.0001);
            tnt.entityTags().addAll(List.of("can_deleted", "groundbam", "dynamite", entityEpochTag));
            if (snowball.level().addFreshEntity(tnt)) dynamites.add(tnt);
            snowball.discard();
        }
        entityBatch.clear();
    }

    public int dynamiteCount() { return dynamites.size(); }
    public int pendingThrowCount() { return pendingThrows.size(); }

    /** Cast-тринкет использует тот же native TNT и трекер, что уже перенесённый динамит. */
    public void castWandDynamite(ServerPlayer player) {
        // Высота тринкета не зависит от origin конкретного жезла или наклона взгляда.
        Vec3 position=player.getEyePosition().add(0,.5,0), direction=player.getLookAngle();
        var tnt=new PrimedTnt(player.level(),position.x,position.y,position.z,player);
        tnt.setFuse(1000);
        double[] motion={direction.x,direction.y,direction.z};
        for(int i=0;i<3;i++) {
            double coarse=Mth.floor(motion[i]*10000)*.0002;
            motion[i]=(Mth.floor(coarse*10000)+player.getRandom().nextInt(201)-100)*.0001;
        }
        tnt.setDeltaMovement(motion[0],motion[1],motion[2]);
        tnt.entityTags().addAll(List.of("can_deleted","meowmurnya","dynamite","groundbam",entityEpochTag));
        if(player.level().addFreshEntity(tnt)) dynamites.add(tnt);
    }
    public int trapCount() { return nanoTraps.size(); }

    private boolean inArena(Entity entity) {
        var arena = game.maps().level();
        return arena != null && entity.level().dimension().equals(arena.dimension());
    }

    private static String newEntityEpochTag() { return "skywars2.items." + UUID.randomUUID(); }

    public boolean hasStaleItemEpoch(Entity entity) {
        if(LbcNexusTools.persistentCell(entity)||LbcNexusWires.persistentDrop(entity))return false;
        for (String tag : entity.entityTags()) {
            if (tag.startsWith("skywars2.items.") && !tag.equals(entityEpochTag)) return true;
        }
        return false;
    }

    public void markCurrentItemEpoch(Entity entity) {
        entity.entityTags().add(entityEpochTag);
        spellSources.capture(entity);me.skywars2.game.combat.WeaponEnchantments.capture(entity);
    }

    private void tickNanoTraps() {
        if (nanoTraps.isEmpty()) return;
        if (!game.playing()) {
            markerBatch.addAll(nanoTraps);
            for (Marker marker : markerBatch) {
                if (marker.isRemoved() || !currentEpoch(marker)) {
                    nanoTraps.remove(marker);
                    if (!marker.isRemoved()) marker.discard();
                }
            }
            markerBatch.clear();
            return;
        }
        // Legacy chance0_5: one faint turquoise dust particle, independently at each dormant mine.
        for(var marker:nanoTraps)if(!marker.isRemoved()&&currentEpoch(marker)&&inArena(marker)
                &&marker.level() instanceof ServerLevel level&&!timeStop.stopped(level)
                &&level.getRandom().nextFloat()<.005f)
            level.sendParticles(new DustParticleOptions(net.minecraft.util.ARGB.colorFromFloat(1,.357f,.937f,.98f)&0xffffff,.6f),marker.getX(),marker.getY()+1,marker.getZ(),1,0,1,0,0);
        // Поиск зависит от числа живых игроков, а не от количества разложенных неактивных мин.
        // Несколько игроков могут найти одну мину: срабатывание остаётся единым для всех её целей.
        for (ServerPlayer player : game.alivePlayers()) {
            var area = new AABB(player.position(), player.position()).inflate(1.000001);
            nearbyTraps.addAll(player.level().getEntitiesOfClass(Marker.class, area, marker ->
                    nanoTraps.contains(marker) && player.distanceToSqr(marker) <= 1.0));
        }
        markerBatch.addAll(nearbyTraps); nearbyTraps.clear();
        for (Marker marker : markerBatch) {
            if (!nanoTraps.contains(marker)) continue;
            if (marker.isRemoved() || !inArena(marker)) {
                nanoTraps.remove(marker);
                if (!marker.isRemoved()) marker.discard();
                continue;
            }
            if (!(marker.level() instanceof ServerLevel level)) continue;

            // Broad phase includes the exact distance=1 boundary; the predicate uses the source radius.
            var nearby = new AABB(marker.position(), marker.position()).inflate(1.000001);
            List<ServerPlayer> targets = level.getEntitiesOfClass(ServerPlayer.class, nearby, player ->
                    player.level() == marker.level() && player.distanceToSqr(marker) <= 1.0
                            && game.allowDamage(player) && !game.isObserver(player));
            if (targets.isEmpty()) continue;

            // Source executes `as @a[distance=..1]`: every overlapping active player is debuffed once.
            for (ServerPlayer target : targets) applyNanoPenalty(target);
            level.sendParticles(new DustParticleOptions(
                            net.minecraft.util.ARGB.colorFromFloat(1.0F, 0.357F, 0.937F, 0.98F), 1.0F),
                    marker.getX(), marker.getY() + 1, marker.getZ(), 30, 0, 1, 0, 0);
            playNanoSound(marker);
            nanoTraps.remove(marker);
            marker.discard();
        }
        markerBatch.clear();
    }

    private void applyNanoPenalty(ServerPlayer player) {
        var maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        var armor = player.getAttribute(Attributes.ARMOR);
        var toughness = player.getAttribute(Attributes.ARMOR_TOUGHNESS);
        if (maxHealth == null || armor == null || toughness == null) return;
        originalNanoAttributes.computeIfAbsent(player.getUUID(), ignored ->
                new NanoAttributes(maxHealth.getBaseValue(), armor.getBaseValue(), toughness.getBaseValue()));
        // `attribute base get` truncates toward zero; `data get Motion` uses floor instead.
        maxHealth.setBaseValue((int) maxHealth.getBaseValue() - 2);
        armor.setBaseValue((int) armor.getBaseValue() - 2);
        // (user) Исправляем source-ошибку: третий штраф меняет toughness, а не armor повторно.
        toughness.setBaseValue((int) toughness.getBaseValue() - 2);
    }

    /** Restore source attributes before lobby, leave, or respawn resets. */
    public void resetAttributes(ServerPlayer player) {
        NanoAttributes original = originalNanoAttributes.remove(player.getUUID());
        if (original == null) return;
        var maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        var armor = player.getAttribute(Attributes.ARMOR);
        var toughness = player.getAttribute(Attributes.ARMOR_TOUGHNESS);
        if (maxHealth != null) maxHealth.setBaseValue(original.maxHealth());
        if (armor != null) armor.setBaseValue(original.armor());
        if (toughness != null) toughness.setBaseValue(original.toughness());
    }

    private void discardNanoTraps() {
        markerBatch.addAll(nanoTraps);
        nanoTraps.clear();
        for (Marker marker : markerBatch) if (!marker.isRemoved()) marker.discard();
        markerBatch.clear();
    }

    private void playNanoSound(Marker marker) {
        // Source sends the positional sound to @a; clients apply normal distance attenuation.
        for (ServerPlayer viewer : game.server().getPlayerList().getPlayers()) {
            viewer.connection.send(new ClientboundSoundPacket(net.minecraft.core.Holder.direct(SoundEvents.SNIFFER_SNIFFING),
                    SoundSource.MASTER, marker.getX(), marker.getY(), marker.getZ(), 0.6F, 2.0F,
                    viewer.getRandom().nextLong()));
        }
    }

    private boolean active(ServerPlayer player) {
        String dimension = player.level().dimension().identifier().toString();
        return game.canUseGameplayItems(player) && !game.awaitingRespawn(player.getUUID())
                && !dimension.equals("minecraft:nexus") && !dimension.equals("minecraft:imprinted");
    }

    /** Same point as the source effects_changed advancement; includes splash/cloud/commands. */
    public void effectsChanged(ServerPlayer player) {
        LbcParasite.beforeEffects(player);
        containedSkills.beforeEffects(player);
        mana.effectsChanged(player);
        clownKit.effectsChanged(player);
        govnomancer.effectsChanged(player);
        // Очищающее зелье снимает эффекты и проклятие предмета; выбор перков и бонусы атрибутов сохраняются.
        var effect = player.getEffect(MobEffects.RAID_OMEN);
        if (effect == null || effect.getAmplifier() != 43 || !active(player)) return;
        clearEffects(player);
    }

    /** Общая полная очистка для зелья и артефакта: новые кастомные статусы подключаются здесь. */
    public void clearEffects(ServerPlayer player) {
        indirectKills.clearHunger(player);
        // Сначала снимаем источник повторного наложения и привязку ко льду, затем нативные эффекты.
        // Экипировка, выбранные перки, заряды способностей и постоянные атрибуты не являются статусами.
        clear(player);
        player.entityTags().remove("lightningist");
        player.entityTags().remove("greed_cursed");
        if (!player.getActiveEffects().isEmpty()) player.removeAllEffects();
    }

    /** Native used_totem runs before vanilla death-protection effects clear all potions. */
    public void usedTotem(ServerPlayer player, ItemStack used) {
        if(LbcTmtTotems.used(game,player,used))return;
        totems.used(player,used);
        var data = used.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.matchedBy(BROKEN_TOTEM) || !active(player)) return;
        screamer(player,null);
        addTurnCurse(player,100);
    }

    /** Один исходный скример для сломанного тотема и психических жезлов; проклятие тотема отдельно. */
    public void screamer(LivingEntity target, ServerPlayer owner) {
        screamer(target,owner,false);
    }

    /** The dropped legacy variant keeps its separate sound volume, smoke and duration. */
    public void screamer(LivingEntity target, ServerPlayer owner, boolean old) {
        int duration=old ? 200 : 120;
        if (!(target instanceof ServerPlayer player)) {
            target.addEffect(ItemEffectLevels.create(MobEffects.BLINDNESS,duration,1,false,false),owner);
            return;
        }
        float volume=old ? 100000 : 1; // Explicitly retained by the author for the old trap.
        for (int repeat = 0; repeat < 3; repeat++) {
            sound(player, SoundEvents.GHAST_HURT, 0,volume);
            sound(player, SoundEvents.GHAST_HURT, 1,volume);
            sound(player, SoundEvents.AMBIENT_CAVE.value(), 0,volume);
            sound(player, SoundEvents.AMBIENT_CAVE.value(), 1,volume);
            sound(player, SoundEvents.AMBIENT_CAVE.value(), 2,volume);
        }
        if (!old) sound(player, SoundEvents.WITHER_SPAWN, 0);
        player.level().sendParticles(player, old ? ParticleTypes.CAMPFIRE_SIGNAL_SMOKE : ParticleTypes.CAMPFIRE_COSY_SMOKE, old, false,
                player.getX(), player.getY() + 1.62, player.getZ(), 5000, 0.5, 0.3, 0.5, 0.05);
        player.addEffect(ItemEffectLevels.create(MobEffects.BLINDNESS, duration, 1, false, false),owner);
    }

    private static void sound(ServerPlayer player, net.minecraft.sounds.SoundEvent sound, float pitch) {
        sound(player,sound,pitch,1);
    }

    private static void sound(ServerPlayer player, net.minecraft.sounds.SoundEvent sound, float pitch, float volume) {
        player.connection.send(new ClientboundSoundPacket(net.minecraft.core.Holder.direct(sound), SoundSource.MASTER,
                player.getX(), player.getY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
    }

    private boolean acceptsMouseAction(ServerPlayer player) {
        if(!game.server().isSameThread()) throw new IllegalStateException("Mouse actions require the server thread");
        return game.canUseGameplayItems(player)&&player.isAlive()&&!game.isObserver(player)
                &&!frost.isFrozen(player)&&!player.entityTags().contains("time_stopped")
                &&!wands.timeStopped()&&!player.isUsingItem();
    }

    public void twitchItemAction(ServerPlayer player,InteractionHand hand) {
        if(!acceptsMouseAction(player))return;
        var stack=player.getItemInHand(hand);
        if(!stack.isItemEnabled(player.level().enabledFeatures()))return;
        mouseSwing(player,hand,stack,LbcUseInteractions.forceItem(player,hand));
        player.containerMenu.broadcastChanges();
    }

    /** Simulate one ordinary click through native interactions without injecting a dummy sequence number. */
    public void mouseAction(ServerPlayer player, boolean attack) {
        if(!acceptsMouseAction(player))return;
        var level=player.level();
        var held=player.getMainHandItem();
        if(attack && held.has(DataComponents.PIERCING_WEAPON)) {
            if(held.isItemEnabled(level.enabledFeatures()) && !player.cannotAttackWithItem(held,5))
                held.get(DataComponents.PIERCING_WEAPON).attack(player,EquipmentSlot.MAINHAND);
            player.connection.handlePunch(net.minecraft.network.protocol.game.ServerboundPunchPacket.INSTANCE);
            return;
        }
        double entityRange=attack ? (player.isCreative()
                ? player.getAttackRangeWith(held).maxCreativeReach() : player.getAttackRangeWith(held).maxReach())
                : player.entityInteractionRange();
        double blockRange=player.blockInteractionRange(),range=Math.max(entityRange,blockRange);
        if (!Double.isFinite(range) || range<=0) return;
        Vec3 from=player.getEyePosition(),to=from.add(player.getLookAngle().scale(range));
        // OUTLINE как у клиентского прицела; граница выгруженного чанка прерывает поиск без его загрузки.
        var wall=net.minecraft.world.level.BlockGetter.traverseBlocks(from,to,level,(world,pos)-> {
            if(!world.hasChunkAt(pos)) return net.minecraft.world.phys.shapes.Shapes.block().clip(from,to,pos);
            return world.getBlockState(pos).getShape(world,pos,
                    net.minecraft.world.phys.shapes.CollisionContext.of(player)).clip(from,to,pos);
        },world->null);
        Vec3 end=wall==null ? to : wall.getLocation();
        var entity=net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player,from,end,
                new AABB(from,end).inflate(1),candidate->candidate!=player && candidate.isPickable()
                        && !candidate.isSpectator(),Math.min(entityRange*entityRange,from.distanceToSqr(end)));
        player.resetLastActionTime();
        if(attack) {
            if(entity!=null) {
                var target=entity.getEntity();
                if(!(target instanceof ItemEntity) && !(target instanceof net.minecraft.world.entity.ExperienceOrb)
                        && !(target instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow arrow && !arrow.isAttackable())
                        && level.getWorldBorder().isWithinBounds(target.blockPosition())
                        && player.isWithinAttackRange(held,target.getBoundingBox(),0)
                        && held.isItemEnabled(level.enabledFeatures()) && !player.cannotAttackWithItem(held,5))
                    player.attack(target);
            } else if(wall!=null && from.distanceToSqr(wall.getLocation())<=blockRange*blockRange
                    && level.hasChunkAt(wall.getBlockPos()) && level.mayInteract(player,wall.getBlockPos())
                    && level.getWorldBorder().isWithinBounds(wall.getBlockPos())) {
                // Один клик, без удерживания кнопки и без обхода твёрдости блока.
                player.gameMode.handleBlockBreakAction(wall.getBlockPos(),
                        net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                        wall.getDirection(),level.getMaxY(),0);
                player.gameMode.handleBlockBreakAction(wall.getBlockPos(),
                        net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
                        wall.getDirection(),level.getMaxY(),0);
            }
            player.connection.handlePunch(net.minecraft.network.protocol.game.ServerboundPunchPacket.INSTANCE);
        } else for(var hand:InteractionHand.values()) {
            var stack=player.getItemInHand(hand);
            if(!stack.isItemEnabled(level.enabledFeatures())) break;
            net.minecraft.world.InteractionResult result=net.minecraft.world.InteractionResult.PASS;
            if(entity!=null && player.isWithinEntityInteractionRange(entity.getEntity(),0)
                    && level.getWorldBorder().isWithinBounds(entity.getEntity().blockPosition())) {
                // UseEntityCallback находится в packet handler; у прямого interactOn его нет.
                result=net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker()
                        .interact(player,level,hand,entity.getEntity(),entity);
                if(result!=net.minecraft.world.InteractionResult.PASS) break;
                if(result==net.minecraft.world.InteractionResult.PASS)
                    result=player.interactOn(entity.getEntity(),hand,entity.getLocation().subtract(entity.getEntity().position()));
            } else if(wall!=null && from.distanceToSqr(wall.getLocation())<=blockRange*blockRange
                    && level.hasChunkAt(wall.getBlockPos()) && level.mayInteract(player,wall.getBlockPos())
                    && level.getWorldBorder().isWithinBounds(wall.getBlockPos())
                    && wall.getBlockPos().getY()>=level.getMinY() && wall.getBlockPos().getY()<=level.getMaxY()) {
                if(game.server().isUnderSpawnProtection(level,wall.getBlockPos(),player)) break;
                result=player.gameMode.useItemOn(player,level,stack,hand,wall);
                if(result.consumesAction()) net.minecraft.advancements.triggers.CriteriaTriggers.ANY_BLOCK_USE.trigger(player,wall.getBlockPos(),stack);
                if(result instanceof net.minecraft.world.InteractionResult.Fail) break;
            }
            mouseSwing(player,hand,stack,result);
            if(result.consumesAction()) break;
            if(!stack.isEmpty()) result=player.gameMode.useItem(player,level,stack,hand);
            mouseSwing(player,hand,stack,result);
            if(result.consumesAction()) break;
        }
        player.containerMenu.broadcastChanges();
    }

    private static void mouseSwing(ServerPlayer player,InteractionHand hand,ItemStack stack,net.minecraft.world.InteractionResult result) {
        if(result instanceof net.minecraft.world.InteractionResult.Success success && success.shouldSwing())
            player.swingAndResetAttackStrength(hand,stack.getInteractAnimation(),true);
    }

    /** Only cursed owners are visited. Local stopper queries run only while a curse is active. */
    public void tick() {
        genie.tick();
        musicStaff.tick();newYear.tick();santaContract.tick();christmasDonkey.tick();
        LbcTmtTriggers.tick(game);
        // Keep accepted ability graphs visible until the real lobby transition retires them.
        if(game.stage()==GameController.Stage.ENDING){
            iceWand.tickCosmetics();
            blaze.tickTrialFlights();
            radar.stop();
            rifleZoom.tick();
            reactiveArtifacts.tickEnding();
            blackHoleVisuals.tick();
            return;
        }
        radar.begin();
        hedgehogDimensions.tickReturns();
        steampunkRocket.tick();trollBox.tick();
        reactiveTrinkets.tick();rainbowAura.tick(game.matchTicks(),Math.floorMod(game.matchTicks(),100));psychblindSkill.tick();projectileLevelups.tick();badApple.tick();bridgeBuilder.tick();cinema.tick();mellstroy.tick();mellstroyCrafting.tick();cunny.tick();
        for(var player:game.server().getPlayerList().getPlayers())LbcParasite.beforeEffects(player);
        containedSkills.tick();fallingHedgehogs.tick();godClaw.tick();stoneGolemSkill.tick();expansionSkill.tick();hakureiSkill.tick();touhouCollectibles.tick();
        combatRewards.tick();machinegunSkill.tick();zeusSkill.tick();symbioteSkill.tick();cloneSkills.tick();
        reactiveSkills.tick();
        timeStop.tick();creatureDrops.nativeMobSecond();polymorph.tick();fpvDrone.tick();witchClaims.tick();witchPassives.tick();witchWrath.tick();witchGluttony.tick();witchIndolence.tick();indolenceFingers.tick();witchLust.tick();apocalypseEvents.tick();apocalypseActors.tick();shishEncounter.tick();
        grimoireRooms.tick();grimoireBoss.tick();uniwand.tick();
        steampunkHook.tick();familyDrops.tick();teleportGadgets.tick();whiteArrows.tick();diamondifier.tick();kapusta.tick();pumpkinator.tick();thrownUtilities.tick();
        nukeEvent.tick();foodLifecycle.tick();oreshek.tick();legacyEffects.tick();rasengan.tick();imbaRunes.tick();
        skyHazards.tick();
        lightningAcquisition.tick();
        nuclearVisuals.tick();
        rifleZoom.tick();
        // These services own effects in multiple worlds; a stopped arena must not stop Nexus.
        nexusWires.tick();nexusCompass.tick();nexusTools.tick();nexusCombat.tick();nexusAcquisition.tick();supernova.tick();chargedBows.tick();balance.tick();cursedPumpkin.tick();pozdmanBot.tick();if(game.server().getTickCount()%20==0)lightsabers.second();
        if(game.maps().level()!=null && timeStop.stopped(game.maps().level())) {
            mana.pauseRegeneration();
            armorSets.techno().pausedMaintenance();
            armorSets.chaos().pausedMaintenance();
            exasperato.tickSearchesWhileMapStopped();exasperato.blastTick();
            // These queues also contain projectiles in other dimensions.
            wands.tick();stonekivi.tick();
            // Исключения Stand: кулаки двигаются, ножи лишь выпускаются и ждут native thaw.
            blackHoleVisuals.tick();reactiveArtifacts.tick();
            stand.tick(); shooters.tickPhantomBursts();
            return;
        }
        academy.tick();
        indirectKills.tick();
        magic.flushCleansing();
        for(var player:game.server().getPlayerList().getPlayers())iceMaterials.tickPlayer(player);
        mana.tick();
        magic.tick();
        frost.tick();
        clouds.tick();
        electro.tick();
        corruptedGlyphs.tick();
        iceWand.tick();
        snowferz.tick();
        voidArcanum.tick();
        defensiveArcanums.tick();
        LbcGreed.tick(game);
        babylonEffects.tick();
        babylon.tick();
        fartus.tick();
        halloweenWind.tick();seasonal.tick();
        soulhunter.tick();
        soulless.tick();
        danmaku.tick();
        sauvojen.tick();
        chargedSwords.tick();
        karaSlabs.tick();
        sheep.tick();
        hedgehog.tick();
        godHedgehog.tick();
        hedgehogSpikes.tick();
        wtf.tick();
        acidCorruption.tick();
        erecto.tick();
        wands.tick();
        terra.tick();
        exasperato.tick();
        exoperso.tick();
        stone.tick();
        bedrock.tick();
        magicBean.tick();
        edibleSpells.tick();
        foodStatuses.tick();
        stonekivi.tick();railroad.tick();mysticalTree.tick();funnyTnt.tick();deltaTnt.tick();
        tanner.tick();
        kiuas.tick();
        blaze.tick();
        psycho.tick();
        summons.tick();
        syringe.tick();
        homing.tick();trinketArrows.tick();shulkerBow.tick();madokaBow.tick();
        libraryRandom.tick();
        bolts.tick();
        blind.tick();
        air.tick();
        teleport.tick();
        ruby.tick();
        consuming.tick();
        traveller.tick();
        ordinaryAccessories.tick();
        armorSets.tick();
        spellSources.tick();
        chaosTrapActors.tick();
        sauvojenBoss.tick();
        infinity.tick();
        shulkerArmor.tick();
        classicMelee.tick();
        pendingCombat.tick();
        pendingSwords.tick();
        incomingArtifacts.tick();
        tinyWands.tick();
        reactiveArtifacts.tick();
        moiseiBoots.tick();
        steampunkGlove.tick();
        regenerationBelt.tick();
        quiver.tick();
        inventoryHazards.tick();
        eternalWealth.tick();
        deathCompass.tick();
        malevich.tick();
        metalPipe.tick();
        enderWiki.tick();
        prism.tick();
        awakenedAcid.tick();
        gaycasterAcademy.tick();
        advancedSnow.tick();
        neutral.tick();
        nyauwuCrafting.tick();
        evokerBass.tick();
        lifestealer.tick();
        mobgun.tick();
        duplicating.tick();
        blackHoleVisuals.tick();
        lifetimes.tick();
        shooters.tick();
        vexSword.tick();
        specialTools.tick();
        totems.tick();
        laserMinigun.tick();
        magnum.tick();
        govnomet.tick();bouncingPoop.tick();deus.tick();
        stand.tick();
        kfcFood.tick();
        helicopterEncounter.tick();crocodildo.tick();
        antigravity.tick();
        ultraponos.tick();
        reactive.tick();
        hohlopitek.tick();
        transformator.tick();
        stalin.tick();
        specialDrops.tick();looseRewards.tick();specialFireballs.tick();legacySlabs.tick();
        portalDrops.tick();
        luckyPigs.tick();
        libraryDrop.tick();
        beeDrops.tick();
        opAnvilDrops.tick();
        slabDrops.tick();
        creatureDrops.tick();
        potionSpawnerDrops.tick();
        droneDrops.tick();
        antDrops.tick();
        tntDrops.tick();
        creeperDrops.tick();
        cageDrops.tick();
        zombieTntDrops.tick();
        fallingNetheriteDrops.tick();
        homes.tick();
        kfcRewards.tick();
        tickDynamites();
        tickNanoTraps();
        tickRockets();
        tickRocketCrafts();
        for(var player:game.server().getPlayerList().getPlayers()) { aimbobRewards.tickPlayer(player);trollBox.playerTick(player);refreshHud(player); }
        planetoidSkill.tick();
        radar.end();
        if (turnCurses.isEmpty()) return;
        // Reuse a bounded snapshot: damage can synchronously remove an owner through AFTER_DEATH.
        tickBatch.addAll(turnCurses.values());
        for (TurnCurse curse : tickBatch) {
            if(curse.retainedOffline)continue;
            ServerPlayer owner = curse.owner;
            UUID id = owner.getUUID();
            if (turnCurses.get(id) != curse || polymorph.masked(owner)) continue;
            if (!active(owner) || !owner.isAlive() || owner.isRemoved()) { clear(owner); continue; }
            if (magic.rejectCustomEffect(owner)) { clearEffects(owner); continue; }
            if (LbcParasite.active(owner)) { clearTurnCurse(owner); continue; }
            // Author: this psychic disorder is unaffected by either jammer.
            Rotation current = new Rotation(Mth.floor(owner.getYRot()), Mth.floor(owner.getXRot()));
            Rotation previous = rotations.getOrDefault(id, ZERO_ROTATION);
            int yaw = current.yaw - previous.yaw, pitch = current.pitch - previous.pitch;
            // Original commands exclude yaw jumps >=180; pitch has no such exclusion.
            if (Math.abs((long) yaw) > 7 && Math.abs((long) yaw) < 180) punish(owner);
            if (Math.abs((long) pitch) > 7) punish(owner);
            rotations.put(id, current);
            if (game.players().get(id).lbcUnlocks.add("lbc:true_advancements/potions/effect_skill_issue")) game.players().save();
            if (--curse.remaining <= 0) turnCurses.remove(id, curse);
            mana.score(owner,"skill_issue").set(Math.max(0,curse.remaining));
        }
        tickBatch.clear();
    }

    private static void punish(ServerPlayer player) {
        player.hurtServer(player.level(), player.damageSources().generic(), 1);
    }

    /** Shared additive psychic disorder owner. Jammers never remove an accepted curse. */
    public void addTurnCurse(ServerPlayer player,int ticks) {
        if(ticks<=0||magic.rejectCustomDebuff(player))return;
        var curse=turnCurses.computeIfAbsent(player.getUUID(),ignored->new TurnCurse(player));
        long previous=Math.max(curse.remaining,mana.score(player,"skill_issue").get());
        curse.remaining=(int)Math.min(Integer.MAX_VALUE,previous+ticks);
        mana.score(player,"skill_issue").set(curse.remaining);
    }

    /** Only gameplay counts/deadlines; published HUD caches and tick clocks are never incremented. */
    public void addPlayerCounters(ServerPlayer player) {
        addTurnCurse(player,1);
        var rocket=rockets.get(player.getUUID());
        if(rocket!=null) {
            if (rocket.jumps < Integer.MAX_VALUE) rocket.jumps++;
            if(rocket.nextCharge!=0) rocket.nextCharge++;
            syncRocketGlider(player.getItemBySlot(EquipmentSlot.FEET),rocket.jumps>0);
            rocketHud(rocket);
        }
    }

    /** Pop-It removes only the turn curse; rotation history retains its existing match lifetime. */
    public void clearTurnCurse(ServerPlayer player) {
        turnCurses.remove(player.getUUID());
        mana.score(player,"skill_issue").set(0);
    }
    public int curseTicks(ServerPlayer player) {
        var curse = turnCurses.get(player.getUUID());
        return curse == null ? 0 : curse.remaining;
    }

    public void clear(ServerPlayer player) { clear(player,true); }
    // A connection unload is not source purify: keep authoritative Nanobots scoreboard state.
    private void clear(ServerPlayer player,boolean resetNanobots) { genie.cancel(player); steampunkHook.clear(player);steampunkGlove.clear(player);legacyEffects.clear(player); if(resetNanobots){armorSets.nanobots().reset(player);armorSets.techno().purify(player);} moiseiBoots.clear(player); quiver.clear(player); pendingCombat.clearEffects(player); reactiveArtifacts.clearEffects(player); chargedSwords.clear(player); fevgaleaStar.clear(player); specialTools.clear(player); totems.clear(player); halloweenWind.purify(player); soulhunter.purify(player); soulless.purify(player); fartus.purify(player); babylonEffects.clear(player); acidCorruption.clear(player); erecto.clearRay(player); awakenedAcid.clear(player); kiuas.clearCurse(player); hohlopitek.clear(player); vexSword.purify(player); reactive.clear(player); shooters.resetBossHelicopterCooldown(player); magnum.purify(player); clearTurnCurse(player); kfcFood.clear(player); foodStatuses.clear(player); frost.clear(player); shooters.clearStun(player); magic.colors().clearEffects(player); mana.clearEffects(player); electro.clearEffects(player); blaze.clearEffects(player); psycho.clearEffects(player); homing.clearEffects(player); bolts.clearEffects(player); }
    public void forget(ServerPlayer player) {
        radar.forget(player);
        genie.cancel(player);
        musicStaff.forget(player);santaContract.forget(player);
        tmt.forget(player);
        rainbowAura.clear(player);psychblindSkill.leaveOrDeath(player);projectileLevelups.clear(player.getUUID());
        cunny.forget(player);mellstroy.forget(player);cursedPumpkin.forget(player);pozdmanBot.forget(player);
        nexusCompass.forget(player);
        machinegunSkill.clear(player);zeusSkill.clear(player);symbioteSkill.clear(player);
        containedSkills.clear(player);godClaw.clear(player);stoneGolemSkill.clear(player);championSkill.clear(player);expansionSkill.clear(player);hakureiSkill.forget(player);touhouCollectibles.forget(player);reactiveTrinkets.forget(player);
        steampunkHook.reset(player);steampunkGlove.reset(player);teleportGadgets.forget(player);
        indolenceFingers.forget(player);witchLust.forget(player);
        polymorph.forget(player);
        oreshek.resetBoundary(player);
        corruptedGlyphs.forget(player);
        iceWand.forget(player);
        snowferz.forget(player);
        voidArcanum.forget(player);
        babylon.forget(player);
        fartus.forget(player);
        halloweenWind.forget(player);
        soulhunter.forget(player);
        soulless.forget(player);
        danmaku.forget(player);
        sauvojen.forget(player);
        fevgaleaStar.forget(player);
        chargedSwords.forget(player);
        karaSlabs.forget(player);
        sheep.forget(player.getUUID());
        hedgehog.forget(player);
        hedgehogSpikes.forget(player);
        wtf.forget(player);
        babylonEffects.forget(player);
        defensiveArcanums.forget(player);
        acidCorruption.forget(player);
        erecto.forget(player);
        awakenedAcid.clear(player);
        hohlopitek.forget(player);
        blind.forget(player);
        psycho.forget(player);
        syringe.forget(player);
        summons.forget(player);
        homing.forget(player);
        libraryRandom.forget(player);
        bolts.forget(player);
        consuming.forget(player);
        prism.forget(player);
        gaycasterAcademy.forget(player);
        kiuas.clearCurse(player);
        advancedSnow.forget(player);
        neutral.forget(player);
        evokerBass.forget(player);
        lifestealer.forget(player);
        mobgun.forget(player);
        duplicating.forget(player);
        blackHoleVisuals.forget(player);
        teleport.forget(player);
        electro.forget(player);
        shooters.forget(player);
        laserMinigun.forget(player);
        ak47.forget(player);
        vexSword.forget(player);
        totems.clear(player);
        magnum.forget(player);
        rifleZoom.forget(player);
        govnomet.forget(player);bouncingPoop.forget(player);deus.forget(player);
        LbcMinigunMovement.clear(player);
        stand.forget(player);
        timeStop.forget(player);
        blaze.forget(player);
        kfcFood.forget(player);
        kfcRewards.clear(player);
        inventoryHazards.forget(player);
        malevich.forget(player);
        metalPipe.forget(player);
        pendingCombat.forget(player);
        pendingSwords.forget(player);
        incomingArtifacts.forget(player);
        shulkerArmor.forget(player);
        armorSets.forget(player);
        witchPassives.forget(player);fpvDrone.forget(player);spellSources.forget(player);apocalypseEvents.forget(player);apocalypseActors.forget(player);shishEncounter.forget(player);
        sauvojenBoss.forget(player);
        infinity.forget(player);
        aimbobRewards.forget(player);
        edibleSpells.forget(player);
        nukeEvent.forget(player);foodLifecycle.forget(player);legacyEffects.forget(player);rasengan.forget(player);
        foodStatuses.forget(player);
        ownedEffects.forget(player);
        moiseiBoots.forget(player);
        regenerationBelt.forget(player);
        quiver.forget(player);
        reactiveArtifacts.forget(player);
        indirectKills.clear(player);
        mana.forget(player);
        magic.clear(player);
        resetRocket(player);
        clear(player,false); rotations.remove(player.getUUID()); resetAttributes(player);
        if(hudStates.remove(player.getUUID())!=null) player.connection.send(new ClientboundSetActionBarTextPacket(Component.empty()));
    }
    private void lightsabersLoaded(Entity entity){if(entity instanceof ServerPlayer p)lightsabers.sourceScoreChanged(p);}
    void beginCelebration(){
        genie.cancelAll();
        trollBox.stopMusic();
        exoperso.rituals.stopSound();
        timeStop.stop();
        polymorph.finishPlayers();
        // Service graphs stay alive during fireworks, but their paused clocks must not
        // leave a player frozen, stunned or attached to a remote camera until the lobby.
        for(var player:game.server().getPlayerList().getPlayers()){
            frost.clear(player);shooters.clearStun(player);fpvDrone.release(player);
        }
        rifleZoom.stop();
        cosmetics.beginCelebration();
    }

    public void stop() {
        genie.stop();
        musicStaff.stop();newYear.stop();santaContract.stop();christmasDonkey.stop();
        game.itemQueue().roundEnded();
        radar.stop();
        steampunkRocket.stop();trollBox.stop();tmt.stop();
        railroad.stop();mysticalTree.stop();funnyTnt.stop();deltaTnt.stop();diamondifier.stop();homingArrows.stop();imbaHoe.stop();kapusta.stop();pumpkinator.stop();thrownUtilities.stop();cunny.stop();cunnyTerrain.stop();imbaTerrainUtilities.stop();whiteArrows.stop();mellstroy.stop();mellstroyCrafting.stop();bridgeBuilder.stop();imbaAxe.stop();cinema.stop();phoenix.stop();cosmetics.stop();badApple.stop();rainbowAura.stop();psychblindSkill.stop();projectileLevelups.stop();
        lightsabers.clear();seasonal.stop();pozdmanBot.stop();cursedPumpkin.clear();
        combatRewards.clear();machinegunSkill.clear();zeusSkill.stop();symbioteSkill.stop();cloneSkills.stop();
        containedSkills.stop();fallingHedgehogs.stop();godClaw.stop();stoneGolemSkill.stop();championSkill.stop();expansionSkill.stop();hakureiSkill.stop();touhouCollectibles.stop();
        grimoireRooms.stop();grimoireBoss.stop();uniwand.stop();
        steampunkHook.stop();steampunkGlove.stop();teleportGadgets.stop();
        looseRewards.stop();specialFireballs.stop();legacySlabs.stop();rasengan.stop();imbaRunes.stop();
        polymorph.stop();
        SignedEnvironmentalEffects.clear();
        timeStop.stop();
        academy.stop();
        indirectKills.stop();
        magic.stop();
        mana.stop();
        frost.stop();
        clouds.stop();
        corruptedGlyphs.stop();
        iceWand.stop();
        snowferz.stop();
        voidArcanum.stop();
        babylon.stop();
        fartus.stop();
        halloweenWind.stop();
        soulhunter.stop();
        soulless.stop();
        danmaku.stop();
        sauvojen.stop();
        fevgaleaStar.stop();
        chargedSwords.stop();
        karaSlabs.stop();
        sheep.stop();
        hedgehog.stop();
        godHedgehog.stop();
        hedgehogSpikes.stop();
        wtf.stop();
        babylonEffects.stop();
        defensiveArcanums.stop();
        acidCorruption.stop();
        erecto.stop();
        wands.stop();
        terra.stop();
        exasperato.stop();
        exoperso.stop();
        stone.stop();
        bedrock.stop();
        stonekivi.stop();
        tanner.stop();
        kiuas.stop();
        blaze.stop();
        traveller.stop();
        ordinaryAccessories.stop();
        armorSets.stop();
        ownedEffects.stop();
        shulkerArmor.stop();
        classicMelee.stop();
        pendingCombat.stop();
        pendingSwords.stop();
        incomingArtifacts.stop();
        tinyWands.stop();
        moiseiBoots.stop();
        regenerationBelt.stop();
        quiver.stop();
        reactiveArtifacts.stop();
        inventoryHazards.stop();
        deathCompass.stop();
        malevich.stop();
        metalPipe.stop();
        psycho.stop();
        syringe.stop();
        communism.stop();
        specialTools.stop();
        totems.stop();
        summons.stop();
        homing.stop();
        libraryRandom.stop();
        bolts.stop();
        lightningAcquisition.stop();
        blind.stop();
        air.stop();
        teleport.stop();
        ruby.stop();
        consuming.stop();
        prism.stop();
        awakenedAcid.stop();
        gaycasterAcademy.stop();
        advancedSnow.stop();
        neutral.stop();
        nyauwuCrafting.stop();
        evokerBass.stop();
        lifestealer.stop();
        mobgun.stop();
        duplicating.stop();
        blackHoleVisuals.stop();
        lifetimes.stop();
        shooters.stop();
        laserMinigun.stop();
        ak47.stop();
        vexSword.stop();
        magnum.stop();
        rifleZoom.stop();
        govnomet.stop();bouncingPoop.stop();deus.stop();
        for(var player:game.server().getPlayerList().getPlayers()) LbcMinigunMovement.clear(player);
        stand.stop();
        kfcFood.stop();
        helicopterEncounter.stop();crocodildo.stop();
        familyDrops.stop();specialDrops.stop();eternalWealth.stop();nexusWires.roundEnded();nexusCompass.stop();nexusTools.roundEnded();nexusCombat.stop();nexusAcquisition.stop();supernova.stop();chargedBows.stop();balance.stop();
        chaosTrapActors.stop();
        sauvojenBoss.stop();
        infinity.stop();
        aimbobRewards.stop();
        magicBean.stop();
        edibleSpells.stop();
        nukeEvent.stop();foodLifecycle.stop();oreshek.stop();legacyEffects.stop();
        foodStatuses.stop();
        witchClaims.stop();witchPassives.stop();witchWrath.stop();witchGluttony.stop();witchIndolence.stop();indolenceFingers.stop();witchLust.stop();fpvDrone.stop();apocalypseEvents.stop();apocalypseActors.stop();shishEncounter.stop();spellSources.stop();me.skywars2.game.combat.WeaponEnchantments.stopSpellActors();
        pisaDrops.stop();
        antigravity.stop();
        ultraponos.stop();
        reactive.stop();
        hohlopitek.stop();
        transformator.stop();
        stalin.stop();
        skyHazards.stop();
        portalDrops.stop();
        luckyPigs.stop();
        libraryDrop.stop();
        beeDrops.stop();
        opAnvilDrops.stop();
        slabDrops.stop();
        creatureDrops.stop();
        potionSpawnerDrops.stop();
        droneDrops.stop();
        antDrops.stop();
        corrosionDrops.stop();
        tntDrops.stop();
        creeperDrops.stop();
        cageDrops.stop();
        zombieTntDrops.stop();
        fallingNetheriteDrops.stop();
        homes.stop();
        kfcRewards.stop();
        electro.stop();
        reactiveTrinkets.stop();trinkets.stop();trinketArrows.stop();shulkerBow.stop();madokaBow.clear();
        for (RocketState state : List.copyOf(rockets.values())) resetRocket(state.owner);
        rockets.clear(); rechargingRockets.clear(); rocketCraftDrops.clear();
        for(var player:game.server().getPlayerList().getPlayers())
            if(hudStates.remove(player.getUUID())!=null) player.connection.send(new ClientboundSetActionBarTextPacket(Component.empty()));
        turnCurses.clear(); rotations.clear();
        // Удаление вызывает ENTITY_UNLOAD; очищаем коллекции до discard, чтобы обход был устойчивым.
        entityBatch.addAll(pendingThrows); entityBatch.addAll(dynamites);
        pendingThrows.clear(); dynamites.clear();
        for (Entity entity : entityBatch) entity.discard();
        entityBatch.clear();
        discardNanoTraps();
        for (UUID id : List.copyOf(originalNanoAttributes.keySet())) {
            ServerPlayer player = game.server().getPlayerList().getPlayer(id);
            if (player != null) resetAttributes(player);
            else originalNanoAttributes.remove(id);
        }
        LbcMatchReset.all(game);
        entityEpochTag = newEntityEpochTag();
    }

    /** Private resident state only; native attributes, inventory and scores remain canonical. */
    public ResidentCheckpoint residentCheckpoint(MatchSpellCheckpoint.Links links){return new ResidentCheckpoint(links);}
    public void prepareResidentFrozen(){
        genie.prepareResidentFrozen();
        turnCurses.clear();rotations.clear();rockets.clear();rechargingRockets.clear();nanoTraps.clear();originalNanoAttributes.clear();rocketCraftDrops.clear();
        tickBatch.clear();rocketBatch.clear();markerBatch.clear();nearbyTraps.clear();hudStates.clear();
    }
    public void publishResidentFrozen(){
        int now=game.server().getTickCount();
        for(var state:rockets.values())if(!state.retainedOffline&&state.restoredChargeDelay>=0){
            state.nextCharge=now+state.restoredChargeDelay;state.restoredChargeDelay=-1;
        }
        for(var player:game.server().getPlayerList().getPlayers())invalidateHud(player);
    }
    public final class ResidentCheckpoint {
        private final me.skywars2.game.genie.GenieRuntime.Snapshot genieState=genie.runtime().snapshot();
        private record CurseImage(MatchDamageSources.Ref owner,int remaining){}
        private record RocketImage(MatchDamageSources.Ref owner,int jumps,boolean charging,long delay,boolean initialCharging){}
        private final List<CurseImage> curses;
        private final List<RocketImage> boosts;
        private final List<MatchDamageSources.Ref> traps,crafts;
        private final Map<UUID,Rotation> angles=new HashMap<>(rotations);
        private final Map<UUID,NanoAttributes> attributes=new HashMap<>(originalNanoAttributes);
        ResidentCheckpoint(MatchSpellCheckpoint.Links links){
            curses=turnCurses.values().stream().map(c->new CurseImage(links.key(c.owner),c.remaining)).toList();
            int now=game.server().getTickCount();
            boosts=rockets.values().stream().map(r->new RocketImage(links.key(r.owner),r.jumps,rechargingRockets.contains(r),
                    r.restoredChargeDelay>=0?r.restoredChargeDelay:Math.max(0,r.nextCharge-now),r.initialCharging)).toList();
            traps=nanoTraps.stream().filter(e->!e.isRemoved()).map(links::key).toList();
            crafts=rocketCraftDrops.stream().filter(e->!e.isRemoved()).map(links::key).toList();
        }
        public Runnable prepare(MatchSpellCheckpoint.Links links){
            var nextCurses=new HashMap<UUID,TurnCurse>();var nextRockets=new HashMap<UUID,RocketState>();var charging=new LinkedHashSet<RocketState>();
            for(var saved:curses){var player=(ServerPlayer)links.get(saved.owner);var value=new TurnCurse(player);value.remaining=saved.remaining;
                value.retainedOffline=MatchOfflinePlayers.retained(player);nextCurses.put(player.getUUID(),value);}
            for(var saved:boosts){var player=(ServerPlayer)links.get(saved.owner);var value=new RocketState(player);value.jumps=saved.jumps;
                value.retainedOffline=MatchOfflinePlayers.retained(player);value.restoredChargeDelay=saved.charging?saved.delay:-1;
                value.initialCharging=saved.initialCharging;
                nextRockets.put(player.getUUID(),value);if(saved.charging)charging.add(value);}
            var nextTraps=new LinkedHashSet<Marker>();for(var ref:traps)nextTraps.add((Marker)links.get(ref));
            var nextCrafts=new LinkedHashSet<ItemEntity>();for(var ref:crafts)nextCrafts.add((ItemEntity)links.get(ref));
            return ()->{genieState.restore(genie.runtime());turnCurses.clear();turnCurses.putAll(nextCurses);rotations.clear();rotations.putAll(angles);
                rockets.clear();rockets.putAll(nextRockets);rechargingRockets.clear();rechargingRockets.addAll(charging);
                nanoTraps.clear();nanoTraps.addAll(nextTraps);rocketCraftDrops.clear();rocketCraftDrops.addAll(nextCrafts);
                originalNanoAttributes.clear();originalNanoAttributes.putAll(attributes);};
        }
    }

}
