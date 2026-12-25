/*
 * KitsuTube (GPL-3.0). The mini game's own chiptune: square waves made on the spot.
 */
package cat.kitsune.tube;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

final class GameMusic {

    static final int WALK = 0, FIGHT = 1, BOSS = 2;
    private static final int RATE = 22050;
    // notes in halftones from A3, -99 is a rest
    private static final int[][] TUNE = {
            {3, 7, 10, 7, 5, 8, 12, 8, 3, 7, 10, 15, 14, 10, 7, -99},
            {12, 12, 15, 12, 17, 12, 15, 12, 10, 10, 13, 10, 15, 17, 19, 15},
            {0, 12, 0, 13, 0, 15, 13, 12, 3, 15, 3, 16, 3, 19, 18, 15}};
    private static final int[][] BASS = {{-9, -7, -9, -2}, {0, 0, -4, -2}, {-12, -12, -13, -9}};
    private static final int[] STEP = {RATE / 4, RATE / 7, RATE / 9};

    private AudioTrack track;
    private int playing = -1;

    void play(int tune) {
        if (tune == playing) return;
        stop();
        try {
            int step = STEP[tune], length = step * TUNE[tune].length;
            short[] wave = new short[length];
            for (int i = 0; i < length; i++) {
                int note = TUNE[tune][i / step], low = BASS[tune][i / (step * 4)];
                double fade = 1.0 - 0.6 * (i % step) / step;
                double value = note == -99 ? 0 : square(i, note) * 1800 * fade;
                wave[i] = (short) (value + square(i, low - 12) * 1100);
            }
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(length * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();
            track.write(wave, 0, length);
            track.setLoopPoints(0, length, -1);
            track.play();
            playing = tune;
        } catch (RuntimeException noSound) {
            android.util.Log.w("KitsuTube", "game music: " + noSound);
        }
    }

    void stop() {
        playing = -1;
        if (track == null) return;
        track.release();
        track = null;
    }

    private static double square(int at, int note) {
        double frequency = 220 * Math.pow(2, note / 12.0);
        return (at * frequency / RATE) % 1 < 0.5 ? 1 : -1;
    }
}
