package io.github.thefakedevs.taczextras.client;

import io.github.thefakedevs.taczextras.gameplay.Underbarrel.Launcher;
import net.minecraft.util.Mth;

/** Rifle motion in model units and degrees. The camera has a much smaller, delayed motion. */
record UnderbarrelReload(float tick, float x, float y, float z, float pitch, float yaw, float roll,
                         float cameraRoll, float cameraPitch) {
    // At 20 ticks/s. The hand animates relative to the moving muzzle, not the camera.
    private static final UnderbarrelReload[] GP25 = {
            // Release the handguard and lift the rifle.
            new UnderbarrelReload( 0,    0,    0,    0,    0,    0,    0,    0,    0),
            new UnderbarrelReload( 2, -.08f, .29f, .16f,  .6f,  .4f, -2.0f, .06f, .10f),
            new UnderbarrelReload( 4, -.04f, .32f, .63f, -7.5f, -3,  -13, -.09f, .23f),
            new UnderbarrelReload( 6,  .32f, .12f, 1.4f, -16, -7.5f, -26, -.44f,-.12f),
            new UnderbarrelReload( 9,  .18f,-.66f, 2.1f, -20, -10, -34, -.90f,-.43f),
            new UnderbarrelReload(12, -.18f,-.52f, 2.5f, -19, -12, -38, -.85f,-.28f),
            // Bring the mouth of the launcher to the approaching hand.
            new UnderbarrelReload(16, -.68f,-.13f, 3.2f, -22, -16, -42, -.63f,-.20f),
            new UnderbarrelReload(20,-1.34f, .24f, 3.9f, -24, -20, -47, -.94f,-.40f),
            new UnderbarrelReload(24,-1.64f, .54f, 4.5f, -22, -23, -51,-1.23f,-.18f),
            new UnderbarrelReload(27,-1.68f, .64f, 4.6f, -20, -23, -49,-1.04f, .12f),
            new UnderbarrelReload(29,-1.58f, .70f, 4.5f, -19, -22, -47, -.95f, .19f),
            // Press the round home, then let the weapon rebound.
            new UnderbarrelReload(31,-1.35f, .58f, 4.3f, -21,-21.5f,-46, -.85f, .08f),
            new UnderbarrelReload(33,-1.62f,1.04f, 5.1f, -17, -23, -44, -.72f, .25f),
            new UnderbarrelReload(35,-1.40f, .72f, 4.5f, -20, -22, -46, -.62f, .42f),
            new UnderbarrelReload(37,-1.25f, .64f, 4.1f, -19, -20, -43, -.73f, .17f),
            // Regrip, dip through the return, seat the stock.
            new UnderbarrelReload(40, -.51f,1.23f, 3.3f, -12, -14, -32, -.46f, .43f),
            new UnderbarrelReload(43,  .23f,1.15f, 1.9f, -3,   -6, -13,  .24f, .62f),
            new UnderbarrelReload(46,  .13f, .33f, .39f, 1.4f, -.8f,  .6f, .36f, .16f),
            new UnderbarrelReload(48, -.04f,-.09f,-.08f,-.4f,  .3f,  .8f, .07f,-.07f),
            new UnderbarrelReload(50,    0,    0,    0,    0,    0,    0,    0,    0)
    };

    private static final UnderbarrelReload[] M203 = {
            // Grip the sleeve, push it forward and let the rifle settle against the stop.
            new UnderbarrelReload( 0,     0,    0,    0,   0,    0,    0,    0,    0),
            new UnderbarrelReload( 3,  .02f, .43f, .41f,  -1,   -2,   -6, .08f, .12f),
            new UnderbarrelReload( 6,  .28f, .04f, 1.3f,  -9,   -8,  -24,-.24f,-.15f),
            new UnderbarrelReload(10, -.04f,-.68f, 2.3f, -13,  -15,  -42,-.71f,-.39f),
            new UnderbarrelReload(12, -.45f,-.79f, 2.8f, -16,  -19,  -48,-.95f,-.21f),
            // Present the open breech to the left hand.
            new UnderbarrelReload(16,  -.9f,-.96f, 3.2f, -14,  -24,  -54,-.74f,-.11f),
            new UnderbarrelReload(21, -1.4f,-1.2f, 3.6f, -17,  -28,  -59,-.84f,-.26f),
            new UnderbarrelReload(25, -1.6f,-1.3f, 3.9f, -16,  -29,  -61,-.94f,-.09f),
            new UnderbarrelReload(28, -1.4f,-1.1f, 3.6f, -15,  -27,  -59,-.86f, .08f),
            new UnderbarrelReload(30, -1.6f,-.96f, 3.3f, -17,  -29,  -61,-.96f,-.13f),
            new UnderbarrelReload(34,  -.9f,-.56f, 3.2f, -15,  -24,  -52,-.72f,-.14f),
            // Pull the sleeve back, lock and shoulder the rifle.
            new UnderbarrelReload(37,  -.3f,-.16f, 3.4f, -12,  -18,  -40,-.48f, .15f),
            new UnderbarrelReload(41,   .2f, .73f, 2.6f,  -7,  -11,  -27,-.32f, .45f),
            new UnderbarrelReload(43,  .27f, .95f, 2.1f,  -5,   -8,  -18, .06f, .37f),
            new UnderbarrelReload(45,  .19f, .44f,  .7f,  -2,   -4,   -7, .14f, .14f),
            new UnderbarrelReload(48, -.04f,-.09f,-.08f, .4f, .3f,  .9f, .06f,-.07f),
            new UnderbarrelReload(50,     0,    0,    0,   0,    0,    0,    0,    0)
    };

    static UnderbarrelReload sample(Launcher launcher, float tick) {
        var keys = launcher == Launcher.M203 ? M203 : GP25;
        if (tick <= 0) return keys[0];
        int last = keys.length - 1;
        if (tick >= keys[last].tick) return keys[last];
        int i = 0;
        while (tick > keys[i + 1].tick) i++;
        var a = keys[Math.max(i - 1, 0)];
        var b = keys[i];
        var c = keys[i + 1];
        var d = keys[Math.min(i + 2, last)];
        float u = (tick - b.tick) / (c.tick - b.tick);
        return new UnderbarrelReload(tick,
                Mth.catmullrom(u, a.x, b.x, c.x, d.x),
                Mth.catmullrom(u, a.y, b.y, c.y, d.y),
                Mth.catmullrom(u, a.z, b.z, c.z, d.z),
                Mth.catmullrom(u, a.pitch, b.pitch, c.pitch, d.pitch),
                Mth.catmullrom(u, a.yaw, b.yaw, c.yaw, d.yaw),
                Mth.catmullrom(u, a.roll, b.roll, c.roll, d.roll),
                Mth.catmullrom(u, a.cameraRoll, b.cameraRoll, c.cameraRoll, d.cameraRoll),
                Mth.catmullrom(u, a.cameraPitch, b.cameraPitch, c.cameraPitch, d.cameraPitch));
    }
}
