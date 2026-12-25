package me.skywars2.game.gui.loadouts;

/** Value-only selection compatibility; safe during profile loading before item registration. */
public final class VanillaKitSelections {
    public static final int CHRISTMAS_DONKEY = 26;
    public static final int MAX = CHRISTMAS_DONKEY;
    // Retired skill identity must never be reassigned to another reward.
    public static final int LEGACY_DONKEY_SKILL = 37;
    private VanillaKitSelections() {}

    public static int migratedKit(int kit,int lbcSkill) {
        return kit==0&&lbcSkill==LEGACY_DONKEY_SKILL?CHRISTMAS_DONKEY:kit;
    }
    public static int migratedSkill(int lbcSkill) {
        return lbcSkill==LEGACY_DONKEY_SKILL?0:lbcSkill;
    }
}
