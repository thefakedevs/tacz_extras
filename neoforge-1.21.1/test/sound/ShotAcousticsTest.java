import io.github.thefakedevs.taczextras.client.audio.RemoteShotAudio;
import io.github.thefakedevs.taczextras.client.audio.ShotAcoustics;
import io.github.thefakedevs.taczextras.client.audio.ShotPcm;
import net.minecraft.client.sounds.AudioStream;

import javax.sound.sampled.AudioFormat;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashSet;

public final class ShotAcousticsTest {
    private static final int RATE = 48000;
    private static final AudioFormat MONO = new AudioFormat(RATE, 16, 1, true, false);
    private static final ShotAcoustics NEAR = ShotAcoustics.at(10, 0);
    private static final ShotAcoustics WALL = ShotAcoustics.at(10, ShotAcoustics.obstruction(1));
    private static final ShotAcoustics FAR = ShotAcoustics.at(150, 0);

    public static void main(String[] args) throws IOException {
        curves();
        bursts();
        pcm();
        streaming();
        System.out.println("ShotAcousticsTest PASS distance, cover, bursts, reflections, stereo, stream and cache bounds");
    }

    private static void curves() {
        check(NEAR.tone().dry() && NEAR.gain() == 1, "preserve a nearby clear shot");
        check(WALL.gain() > .78 && WALL.gain() < .83, "one full wall adds about 2 dB");
        var thick = ShotAcoustics.at(10, ShotAcoustics.obstruction(4));
        check(thick.gain() < WALL.gain() && thick.tone().step() > WALL.tone().step(), "stacked walls");
        var sounds = new HashSet<ShotAcoustics.Tone>();
        for (double cover : new double[]{0, .1, .25, .6, 1}) {
            ShotAcoustics prev = ShotAcoustics.at(0, cover);
            for (int i = 0; i <= 5120; i++) {
                ShotAcoustics a = ShotAcoustics.at(i * .1, cover);
                check(a.gain() > 0 && a.gain() <= prev.gain() && prev.gain() - a.gain() < .002,
                        "continuous distance gain");
                check(a.tone().step() >= prev.tone().step() && a.tone().step() - prev.tone().step() <= 1,
                        "no timbre jumps");
                sounds.add(a.tone());
                prev = a;
            }
        }
        check(sounds.size() == ShotAcoustics.Tone.STEPS + 1, "bounded acoustic cache");
        check(ShotAcoustics.at(47.99, 0).tone().equals(ShotAcoustics.at(48.01, 0).tone()),
                "no hard switch at 48 blocks");
        check(ShotAcoustics.at(100, 0).gain() > .35 && ShotAcoustics.at(100, 0).gain() < .4,
                "preserve medium range loudness");
    }

    private static void bursts() {
        var a = new ShotAcoustics.Burst();
        var b = new ShotAcoustics.Burst();
        check(a.update(0, 0) == 0 && b.update(.9, 0) == .9, "first shot uses current cover");
        double partial = a.update(.9, 95_000_000L);
        check(partial > 0 && partial < .9, "wall entry is gradual");
        check(b.update(.9, 95_000_000L) == .9, "separate shooters");
        check(a.update(0, 190_000_000L) < partial && a.update(0, 230_000_000L) > 0, "wall exit is gradual");
        check(a.update(0, 800_000_000L) == 0, "old cover expires between bursts");
    }

    private static void pcm() {
        var stereo = new AudioFormat(RATE, 16, 2, true, false);
        var input = ByteBuffer.allocateDirect(8).order(ByteOrder.LITTLE_ENDIAN);
        input.putShort((short) 16000).putShort((short) 8000);
        input.putShort((short) -16000).putShort((short) -8000).flip();
        var mix = new ShotPcm(stereo, NEAR.tone(), true);
        var centered = mix.complete(input).order(ByteOrder.LITTLE_ENDIAN);
        check(mix.format().getChannels() == 1 && centered.remaining() == 4, "convert stereo frames to mono");
        check(centered.getShort() == 12000 && centered.getShort() == -12000, "average both stereo channels");
        check(new ShotPcm(stereo, NEAR.tone(), false).complete(input) == input, "nearby original sample");

        var tone = ByteBuffer.allocateDirect(RATE * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int frame = 0; frame < RATE; frame++) {
            tone.putShort((short) (12000 * Math.sin(2 * Math.PI * frame / 6)));
        }
        tone.flip();
        var wall = new ShotPcm(MONO, WALL.tone(), false).complete(tone);
        var distant = new ShotPcm(MONO, FAR.tone(), false).complete(tone);
        double high = energy(tone, RATE / 2, RATE);
        double behindWall = energy(wall, RATE / 2, RATE);
        check(behindWall > high * .035 && behindWall < high * .7, "wall keeps some high end");
        check(energy(distant, RATE / 2, RATE) < behindWall * .10, "distance softens the transient");
        var impulse = ByteBuffer.allocateDirect(2).order(ByteOrder.LITTLE_ENDIAN).putShort((short) 20000).flip();
        var close = new ShotPcm(MONO, WALL.tone(), false).complete(impulse);
        var far = new ShotPcm(MONO, FAR.tone(), false).complete(impulse);
        check(energy(far, 0, 50) > 0, "no delay before the attack");
        check(energy(far, RATE / 20, RATE / 4) > 3 * energy(close, RATE / 20, RATE / 4), "diffuse far tail");
        check(energy(far, RATE / 3, RATE / 2) < energy(far, RATE / 20, RATE / 4) * .1, "tail decays");
    }

    private static void streaming() throws IOException {
        for (int rate : new int[]{22100, 44100, RATE}) {
            var stereo = new AudioFormat(rate, 16, 2, true, true);
            var input = ByteBuffer.allocateDirect(4096);
            input.putShort((short) 16000).putShort((short) 8000);
            input.putShort(input.limit() - 2, (short) 24000).rewind();
            var expected = new ShotPcm(stereo, FAR.tone(), true).complete(input);
            var stream = new AudioStream() {
                public AudioFormat getFormat() { return stereo; }
                public ByteBuffer read(int size) {
                    var bytes = input.slice().limit(Math.min(size, input.remaining()));
                    input.position(input.position() + bytes.remaining());
                    return bytes;
                }
                public void close() {}
            };
            var variant = new RemoteShotAudio.BufferVariant(FAR.tone(), true);
            try (var wrapped = ShotPcm.wrap(stream, variant)) {
                check(wrapped.getFormat().getChannels() == 1, "mono stream");
                var actual = ByteBuffer.allocate(expected.remaining());
                for (ByteBuffer b = wrapped.read(970); b.hasRemaining(); b = wrapped.read(970)) {
                    check(b.remaining() <= 970, "stream obeys output chunk size");
                    actual.put(b);
                }
                check(actual.flip().equals(expected), "same sound and tail across stream chunks");
                check(!wrapped.read(970).hasRemaining(), "single end-of-stream tail");
            }
        }
    }

    private static double energy(ByteBuffer pcm, int from, int to) {
        var samples = pcm.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        double result = 0;
        for (int frame = from; frame < to; frame++) {
            double value = samples.getShort(frame * 2);
            result += value * value;
        }
        return result;
    }

    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }
}
