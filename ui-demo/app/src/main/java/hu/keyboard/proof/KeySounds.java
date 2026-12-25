// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/** Tiny generated key sounds, built on first use; no audio files. */
final class KeySounds {
  private static final int RATE = 22050;
  private static AudioTrack track;
  private static String loaded = "";

  static void play(String profile, float volume) {
    try {
      if (track == null || !loaded.equals(profile)) {
        if (track != null) track.release();
        short[] data = samples(profile);
        track =
            new AudioTrack.Builder()
                .setAudioAttributes(
                    new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                .setAudioFormat(
                    new AudioFormat.Builder()
                        .setSampleRate(RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(data.length * 2)
                .build();
        track.write(data, 0, data.length);
        loaded = profile;
      } else {
        track.stop();
        track.reloadStaticData();
      }
      track.setVolume(volume);
      track.play();
    } catch (RuntimeException unavailable) {
      if (track != null) track.release();
      track = null;
    }
  }

  private static short[] samples(String profile) {
    int length = RATE * (profile.equals("squeak") ? 110 : profile.equals("snap") ? 70
        : profile.equals("pop") ? 40 : 18) / 1000;
    short[] data = new short[length];
    java.util.Random noise = new java.util.Random(7);
    double phase = 0;
    for (int i = 0; i < length; i++) {
      double t = i / (double) length, value;
      if (profile.equals("squeak")) {
        // A squeezed toy: the pitch jumps up, wobbles and sags, with a reedy overtone and breath.
        double hz = 900 + 1100 * Math.sin(Math.PI * Math.pow(t, .6))
            + 90 * Math.sin(2 * Math.PI * 7 * t);
        phase += 2 * Math.PI * hz / RATE;
        value = (.62 * Math.sin(phase) + .25 * Math.sin(2 * phase) + .1 * Math.sin(3 * phase)
            + .05 * (noise.nextDouble() * 2 - 1)) * Math.min(1, t * 12) * Math.min(1, (1 - t) * 4);
      } else if (profile.equals("snap")) {
        phase += 2 * Math.PI * (210 - 90 * t) / RATE;
        value = .65 * Math.sin(phase) * Math.exp(-6 * t)
            + .6 * (noise.nextDouble() * 2 - 1) * Math.exp(-45 * t);
        value = Math.max(-1, Math.min(1, value));
      } else if (profile.equals("click")) value = (noise.nextDouble() * 2 - 1) * Math.exp(-9 * t);
      else {
        double hz = profile.equals("pop") ? 620 - 320 * t : 1150;
        phase += 2 * Math.PI * hz / RATE;
        value = Math.sin(phase) * Math.exp(-5 * t);
      }
      data[i] = (short) (value * 22000 * Math.min(1, i / 20.0));
    }
    return data;
  }
}
