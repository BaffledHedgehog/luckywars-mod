// Telegram source timing in milliseconds. One shared 3 by 3 sprite.
vec2 igorOffset(float gameTime) {
    float t = mod(gameTime * 1200000.0, 4610.0);
    int pose =
        t < 400.0 ? 0 :
        t < 600.0 ? 1 :
        t < 730.0 ? 2 :
        t < 800.0 ? 3 :
        t < 1600.0 ? 0 :
        t < 1730.0 ? 1 :
        t < 1800.0 ? 2 :
        t < 1930.0 ? 0 :
        t < 2000.0 ? 1 :
        t < 2130.0 ? 2 :
        t < 2200.0 ? 3 :
        t < 2730.0 ? 0 :
        t < 2800.0 ? 1 :
        t < 2930.0 ? 2 :
        t < 3000.0 ? 4 :
        t < 3400.0 ? 5 :
        t < 3530.0 ? 6 :
        t < 3600.0 ? 7 :
        t < 3730.0 ? 4 :
        t < 3800.0 ? 5 :
        t < 3930.0 ? 7 :
        t < 4000.0 ? 4 :
        t < 4400.0 ? 5 :
        t < 4530.0 ? 6 :
        t < 4600.0 ? 7 :
        8;
    return vec2(pose % 3, pose / 3) * 80.0;
}
