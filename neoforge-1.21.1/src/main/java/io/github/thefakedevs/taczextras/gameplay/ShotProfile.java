package io.github.thefakedevs.taczextras.gameplay;

/** TaCZ gun-pack multipliers, optionally replaced by the SvoCraft profiles. */
public record ShotProfile(float fire, float silence) {
    public static ShotProfile resolve(String id, boolean bundled, float gunFire, float gunSilence) {
        if (bundled) {
            switch (id) {
                case "tacz:ai_awp":       return new ShotProfile(1.5f, 1.3f);
                case "tacz:glock_17":
                case "tacz:m1911":        return new ShotProfile(0.5f, 0.3f);
                case "tacz:sks_tactical": return new ShotProfile(1.2f, 0.8f);
                case "tacz:ump45":        return new ShotProfile(0.7f, 0.5f);
            }
        }
        return new ShotProfile(gunFire, gunSilence);
    }

    public float volume(boolean suppressed) {
        return suppressed ? 0.6f * silence : 0.8f * fire;
    }

    // TaCZ already scaled the local radius by the gun-pack multiplier.
    // Rebuild it from the unscaled base so that we apply exactly one multiplier.
    public int localDistance(boolean suppressed, int override, int nativeBase) {
        int base = !suppressed && override > 0 ? override : nativeBase;
        return Math.max(0, (int) (base * (suppressed ? silence : fire)));
    }

    // Keep the server's attachment and script calculation for suppressed shots.
    public int remoteDistance(boolean suppressed, int override, int original) {
        return suppressed || override <= 0 ? original : Math.max(0, (int) (override * fire));
    }
}
