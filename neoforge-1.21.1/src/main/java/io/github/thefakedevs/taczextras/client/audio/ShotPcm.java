package io.github.thefakedevs.taczextras.client.audio;

import net.minecraft.client.sounds.AudioStream;

import javax.sound.sampled.AudioFormat;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class ShotPcm {
    private final AudioFormat inputFormat;
    private final AudioFormat outputFormat;
    private final ChannelFilter[] filters;
    private final int reflectionTail;

    public ShotPcm(AudioFormat format, ShotAcoustics.Tone tone, boolean mono) {
        inputFormat = format;
        if (!AudioFormat.Encoding.PCM_SIGNED.equals(format.getEncoding()) || format.getSampleSizeInBits() != 16
                || format.getChannels() < 1 || format.getChannels() > 2
                || !Float.isFinite(format.getSampleRate()) || format.getSampleRate() <= 0) {
            outputFormat = format;
            filters = null;
            reflectionTail = 0;
            return;
        }
        int channels = mono ? 1 : format.getChannels();
        outputFormat = channels == format.getChannels() ? format
                : new AudioFormat(format.getSampleRate(), 16, channels, true, format.isBigEndian());
        filters = new ChannelFilter[channels];
        reflectionTail = tone.dry() ? 0 : Math.round(format.getSampleRate() * .54f);
        if (!tone.dry()) {
            for (int channel = 0; channel < channels; channel++) {
                filters[channel] = new ChannelFilter(format.getSampleRate(), tone.amount());
            }
        }
    }

    public AudioFormat format() {
        return outputFormat;
    }

    public ByteBuffer complete(ByteBuffer pcm) {
        return pcm.hasRemaining() ? process(pcm, reflectionTail) : pcm;
    }

    private ByteBuffer process(ByteBuffer pcm, int tail) {
        if (filters == null || (inputFormat == outputFormat && filters[0] == null)) {
            return pcm;
        }
        int frames = pcm.remaining() / inputFormat.getFrameSize();
        ByteOrder order = inputFormat.isBigEndian() ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
        ByteBuffer input = pcm.duplicate().order(order);
        ByteBuffer output = ByteBuffer.allocateDirect((frames + tail) * outputFormat.getFrameSize()).order(order);
        boolean downmix = inputFormat.getChannels() != outputFormat.getChannels();
        for (int frame = 0; frame < frames + tail; frame++) {
            for (ChannelFilter filter : filters) {
                double sample = 0;
                if (frame < frames) {
                    sample = input.getShort();
                    if (downmix) {
                        sample = (sample + input.getShort()) * 0.5;
                    }
                }
                if (filter != null) {
                    sample = filter.apply(sample);
                    // Round only transients that would clip after mixing the reflections.
                    if (Math.abs(sample) > 28500) {
                        sample = Math.copySign(28500 + 4267 * Math.tanh((Math.abs(sample) - 28500) / 4267), sample);
                    }
                }
                output.putShort((short) Math.clamp(Math.round(sample), Short.MIN_VALUE, Short.MAX_VALUE));
            }
        }
        return output.flip();
    }

    public static AudioStream wrap(AudioStream original, RemoteShotAudio.BufferVariant variant) {
        ShotPcm pcm = new ShotPcm(original.getFormat(), variant.tone(), variant.mono());
        return new AudioStream() {
            private boolean ended;
            private int tail;

            @Override
            public AudioFormat getFormat() {
                return pcm.format();
            }

            @Override
            public ByteBuffer read(int size) throws IOException {
                int frames = size / getFormat().getFrameSize();
                if (frames <= 0) return ByteBuffer.allocateDirect(0);
                if (!ended) {
                    ByteBuffer input = original.read(frames * original.getFormat().getFrameSize());
                    if (input.hasRemaining()) {
                        tail = pcm.reflectionTail;
                        return pcm.process(input, 0);
                    }
                    ended = true;
                }
                if (tail == 0) return ByteBuffer.allocateDirect(0);
                int chunk = Math.min(tail, frames);
                tail -= chunk;
                return pcm.process(ByteBuffer.allocate(0), chunk);
            }

            @Override
            public void close() throws IOException {
                original.close();
            }
        };
    }

    // Derive the attack, early reflections and low diffuse tail from the same gun sample.
    // The delay times stay fixed between shots so movement cannot change the cadence.
    private static final class ChannelFilter {
        private final LowPass direct, body;
        private final Delay early, middle, late, scatter, spread;
        private final double attackGain, roomGain;

        private ChannelFilter(float rate, double amount) {
            direct = new LowPass(rate, 13500 * Math.pow(850.0 / 13500, Math.pow(amount, .66)));
            body = new LowPass(rate, 1120 - 710 * amount);
            early = new Delay(rate, 27);
            middle = new Delay(rate, 49);
            late = new Delay(rate, 79);
            scatter = new Delay(rate, 7);
            spread = new Delay(rate, 11);
            attackGain = 1 - .74 * Math.pow(amount, 1.52);
            roomGain = .55 * amount + .28 * amount * amount;
        }

        private double apply(double input) {
            double attack = direct.apply(input);
            double low = body.apply(attack);
            double reflections = .56 * (early.echo(low, .55) + middle.echo(low, -.52)
                    + late.echo(low, .51));
            return attackGain * attack + roomGain * spread.diffuse(scatter.diffuse(reflections));
        }
    }

    private static final class Delay {
        private final double[] buffer;
        private int index;

        Delay(float rate, int milliseconds) {
            buffer = new double[Math.max(1, Math.round(rate * milliseconds / 1000))];
        }

        double echo(double input, double feedback) {
            double delayed = buffer[index];
            buffer[index] = input + delayed * feedback;
            if (++index == buffer.length) index = 0;
            return delayed;
        }

        // All-pass diffuser breaks up distinct repeats without emphasizing another frequency band.
        double diffuse(double input) {
            double output = buffer[index] - .61 * input;
            buffer[index] = input + .61 * output;
            if (++index == buffer.length) index = 0;
            return output;
        }
    }

    private static final class LowPass {
        private final double b0, b1, b2, a1, a2;
        private double x1, x2, y1, y2;

        private LowPass(float rate, double cutoff) {
            double k = Math.tan(Math.PI * Math.min(cutoff, rate * 0.45) / rate);
            double normal = 1.0 / (1.0 + Math.sqrt(2.0) * k + k * k);
            b0 = k * k * normal;
            b1 = 2.0 * b0;
            b2 = b0;
            a1 = 2.0 * (k * k - 1.0) * normal;
            a2 = (1.0 - Math.sqrt(2.0) * k + k * k) * normal;
        }

        private double apply(double input) {
            double output = b0 * input + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1;
            x1 = input;
            y2 = y1;
            y1 = output;
            return output;
        }
    }
}
