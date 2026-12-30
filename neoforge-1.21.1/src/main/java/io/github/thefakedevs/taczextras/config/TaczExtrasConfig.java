package io.github.thefakedevs.taczextras.config;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;

public final class TaczExtrasConfig {
    public static final Common COMMON;
    public static final Client CLIENT;
    public static final ModConfigSpec COMMON_SPEC;
    public static final ModConfigSpec CLIENT_SPEC;
    public static final ModConfigSpec SERVER_SPEC;
    public static final ModConfigSpec.BooleanValue PRONE_BODY;
    public static final ModConfigSpec.BooleanValue STANDING_BODY;
    public static final ModConfigSpec.BooleanValue CROUCHING_BODY;

    static {
        ModConfigSpec.Builder serverBuilder = new ModConfigSpec.Builder();
        serverBuilder.push("crawl");
        PRONE_BODY = serverBuilder
                .comment("Bullet hit zones for prone and downed players. Does not affect movement or turning.")
                .define("prone_body", true);
        serverBuilder.pop();
        serverBuilder.push("hitboxes");
        STANDING_BODY = serverBuilder
                .comment("Bullet hit zones for standing players. Does not affect melee or entity picking.")
                .define("standing_body", true);
        CROUCHING_BODY = serverBuilder
                .comment("Bullet hit zones for crouching players. Keeps vanilla clearance, eye height and movement.")
                .define("crouching_body", true);
        serverBuilder.pop();
        SERVER_SPEC = serverBuilder.build();

        ModConfigSpec.Builder commonBuilder = new ModConfigSpec.Builder();
        COMMON = new Common(commonBuilder);
        COMMON_SPEC = commonBuilder.build();

        ModConfigSpec.Builder clientBuilder = new ModConfigSpec.Builder();
        CLIENT = new Client(clientBuilder);
        CLIENT_SPEC = clientBuilder.build();
    }

    private TaczExtrasConfig() {
    }

    public static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, SERVER_SPEC, "tacz_extras-server.toml");
        container.registerConfig(ModConfig.Type.COMMON, COMMON_SPEC, "tacz_extras-common.toml");
        container.registerConfig(ModConfig.Type.CLIENT, CLIENT_SPEC, "tacz_extras-client.toml");
    }

    public static final class Common {
        public final ModConfigSpec.BooleanValue enableBulletImpactPatch;
        public final ModConfigSpec.BooleanValue enableBulletHitSounds;
        public final ModConfigSpec.BooleanValue enableBulletHitParticles;
        public final ModConfigSpec.BooleanValue enableWaterImpactEffects;
        public final ModConfigSpec.DoubleValue bulletHitSoundVolume;
        public final ModConfigSpec.IntValue bulletHitParticleCount;
        public final ModConfigSpec.BooleanValue glassPenetration;
        public final ModConfigSpec.DoubleValue glassDamageLoss;
        public final ModConfigSpec.BooleanValue sendShooterTracers;
        public final ModConfigSpec.BooleanValue sendObserverTracers;

        public final ModConfigSpec.BooleanValue enableGunSoundPatch;
        public final ModConfigSpec.BooleanValue useBundledGunSoundProfiles;
        public final ModConfigSpec.IntValue fireSoundDistanceOverride;

        public final ModConfigSpec.BooleanValue enableTargetSoundPatch;
        public final ModConfigSpec.DoubleValue targetSoundDistanceDivisor;

        public final ModConfigSpec.BooleanValue enableCrawlPatch;
        public final ModConfigSpec.IntValue crawlCooldownTicks;
        public final ModConfigSpec.DoubleValue crawlFallDistance;

        public final ModConfigSpec.BooleanValue enableEnhancedBolting;
        public final ModConfigSpec.BooleanValue preserveBoltOnGunSwap;

        private Common(ModConfigSpec.Builder builder) {
            builder.push("bullet_impacts");
            enableBulletImpactPatch = builder
                    .comment("Apply the configurable bullet impact sound and particle patch.")
                    .define("enabled", true);
            enableBulletHitSounds = builder
                    .comment("Play material-aware sounds when TACZ bullets hit blocks.")
                    .define("sounds", true);
            enableBulletHitParticles = builder
                    .comment("Spawn block fragments when TACZ bullets hit blocks.")
                    .define("particles", true);
            enableWaterImpactEffects = builder
                    .comment("Use splash particles and water impact sounds for water hits.")
                    .define("water_effects", true);
            bulletHitSoundVolume = builder
                    .comment("Volume multiplier for the addon impact sounds.")
                    .defineInRange("sound_volume", 1.0, 0.0, 4.0);
            bulletHitParticleCount = builder
                    .comment("Base impact particle count. Metal hits spawn twice this many sparks.")
                    .defineInRange("particle_count", 4, 0, 64);
            builder.pop();

            builder.push("tracers");
            sendShooterTracers = builder
                    .comment("Send confirmed tracer segments to their shooter when their client supports them.")
                    .define("send_shooter_tracers", true);
            sendObserverTracers = builder
                    .comment("Send confirmed tracer segments to nearby observers when their client supports them.")
                    .define("send_observer_tracers", true);
            builder.pop();

            builder.push("glass_penetration");
            glassPenetration = builder
                    .comment("Continue non-explosive rounds only through glass actually broken by TaCZ.")
                    .define("enabled", true);
            glassDamageLoss = builder
                    .comment("Fraction of remaining damage lost for each shattered glass block or pane.")
                    .defineInRange("damage_loss", 0.10, 0.0, 1.0);
            builder.pop();

            builder.push("gun_sounds");
            enableGunSoundPatch = builder
                    .comment("Apply fire/silencer multipliers to volume and use the optional distance override.")
                    .define("enabled", true);
            useBundledGunSoundProfiles = builder
                    .comment("Apply the historical AWP, Glock 17, M1911, SKS Tactical and UMP45 profiles without replacing TACZ gun JSON files.")
                    .define("bundled_profiles", true);
            fireSoundDistanceOverride = builder
                    .comment("Base unsuppressed gunshot distance. Set to 0 to use TACZ's own common config value.")
                    .defineInRange("fire_distance_override", 512, 0, 8192);
            builder.pop();

            builder.push("target_block");
            enableTargetSoundPatch = builder
                    .comment("Reduce the volume of target hits.")
                    .define("quiet_hit_sound", true);
            targetSoundDistanceDivisor = builder
                    .comment("TACZ target sound distance is divided by this value before being used as volume.")
                    .defineInRange("sound_distance_divisor", 64.0, 1.0, 1024.0);
            builder.pop();

            builder.push("crawl");
            enableCrawlPatch = builder
                    .comment("Adjust only crawl cooldown and tolerance for small drops. Use EnableCrawlWithoutGun in TaCZ for unarmed crawling.")
                    .define("enabled", true);
            crawlCooldownTicks = builder
                    .comment("Cooldown between crawl state changes.")
                    .defineInRange("cooldown_ticks", 4, 0, 40);
            crawlFallDistance = builder
                    .comment("Cancel crawling after falling farther than this many blocks.")
                    .defineInRange("fall_distance", 0.75, 0.0, 16.0);
            builder.pop();

            builder.push("bolting");
            enableEnhancedBolting = builder
                    .comment("Retry failed client bolt synchronization and keep manual-action state stable.")
                    .define("enabled", true);
            preserveBoltOnGunSwap = builder
                    .comment("Continue the active server-side bolt operation using the original ItemStack after a weapon swap.")
                    .define("preserve_on_gun_swap", true);
            builder.pop();
        }
    }

    public static final class Client {
        public final ModConfigSpec.BooleanValue reloadCancelsAim;
        public final ModConfigSpec.BooleanValue muteConfirmations;
        public final ModConfigSpec.BooleanValue hideHitMarkers;
        public final ModConfigSpec.BooleanValue hideKillAmount;
        public final ModConfigSpec.BooleanValue showShooterTracers;
        public final ModConfigSpec.BooleanValue showObserverTracers;
        public final ModConfigSpec.BooleanValue showDistantImpacts;
        public final ModConfigSpec.BooleanValue spatialGunSounds;

        private Client(ModConfigSpec.Builder builder) {
            builder.push("gun_sounds");
            spatialGunSounds = builder
                    .comment("Apply distance falloff, wall occlusion and positional mono to remote TaCZ shots.")
                    .define("spatial_processing", true);
            builder.pop();

            builder.push("ballistics");
            showShooterTracers = builder
                    .comment("Use confirmed server segments for your own tracer ammunition when available.")
                    .define("show_shooter_tracers", true);
            showObserverTracers = builder
                    .comment("Use confirmed server segments for other shooters' tracer ammunition when available.")
                    .define("show_observer_tracers", true);
            showDistantImpacts = builder
                    .comment("Show a short dust or spark burst for confirmed dry block hits from 64 to 384 blocks.")
                    .define("show_distant_impacts", true);
            builder.pop();

            builder.push("controls");
            reloadCancelsAim = builder
                    .comment("Force ADS exit for all guns on reload. When disabled, respect each gun’s own setting.")
                    .define("reload_cancels_aim", false);
            builder.pop();

            builder.push("feedback");
            muteConfirmations = builder
                    .comment("Silence shooter-only hit, headshot and kill cues. Keep world impacts and gunshots.")
                    .define("mute_confirmations", true);
            hideHitMarkers = builder
                    .comment("Hide hit, headshot and kill markers without changing the aiming reticle.")
                    .define("hide_hit_markers", true);
            hideKillAmount = builder
                    .comment("Hide the temporary kill counter above the hotbar.")
                    .define("hide_kill_amount", true);
            builder.pop();
        }
    }
}
