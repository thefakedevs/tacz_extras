import io.github.thefakedevs.taczextras.gameplay.ShotProfile;

public final class ShotProfileTest {
    private static int checks;

    private static void check(boolean condition, String reason) {
        checks++;
        if (!condition) throw new AssertionError(reason);
    }

    private static void gun(String id, float normal, float suppressed, int radius, int quietRadius) {
        ShotProfile p = ShotProfile.resolve(id, true, 2.0f, 1.8f);
        check(Math.abs(p.volume(false) - normal) < 1e-6f, id + " volume");
        check(Math.abs(p.volume(true) - suppressed) < 1e-6f, id + " suppressed volume");
        check(p.localDistance(false, 512, 96) == radius, id + " local");
        check(p.remoteDistance(false, 512, 96) == radius, id + " remote");
        check(p.localDistance(true, 512, 80) == quietRadius, id + " suppressed local");
        check(p.remoteDistance(true, 512, 23) == 23, id + " server suppressor");
        check(p.remoteDistance(false, 0, 137) == 137, id + " server override=0");
    }

    public static void main(String[] args) {
        gun("tacz:ai_awp", 1.20f, 0.78f, 768, 104);
        gun("tacz:glock_17", 0.40f, 0.18f, 256, 24);
        gun("tacz:m1911", 0.40f, 0.18f, 256, 24);
        gun("tacz:sks_tactical", 0.96f, 0.48f, 614, 64);
        gun("tacz:ump45", 0.56f, 0.30f, 358, 40);
        ShotProfile custom = ShotProfile.resolve("other:ai_awp", true, 1.25f, 0.25f);
        check(custom.localDistance(false, 0, 100) == 125, "native base x gun-pack multiplier once");
        check(custom.localDistance(true, 0, 100) == 25, "custom silenced distance");
        check(custom.equals(ShotProfile.resolve("tacz:ai_awp", false, 1.25f, 0.25f)), "profiles disabled");
        check(custom.equals(ShotProfile.resolve("tacz:ak47", true, 1.25f, 0.25f)), "fallback");
        check(custom.remoteDistance(false, 128, 77) == 160, "custom override");
        System.out.println("ShotProfileTest: " + checks + " checks passed");
    }
}
