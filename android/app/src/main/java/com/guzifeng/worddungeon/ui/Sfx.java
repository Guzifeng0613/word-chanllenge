package com.guzifeng.worddungeon.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 本地短音效。预热常用击打声，输出设备和 PCM 缓存只由音频工作线程访问。 */
public final class Sfx {

    // 音效种类
    public static final int HIT = 0;      // 答对：短促上行双音
    public static final int CRIT = 1;     // 暴击/复仇：三音上行
    public static final int HURT = 2;     // 受击：低沉下行
    public static final int KILL = 3;     // 击杀：胜利琶音
    public static final int LEVEL = 4;    // 升级：长琶音 + 高八度
    public static final int FLIP = 5;     // 翻牌：快速下滑
    public static final int EPIC = 6;     // 史诗揭晓：明亮琶音
    public static final int WIN = 7;      // 结算胜利：琶音延音
    public static final int FAIL = 8;     // 结算失败：双下行音
    public static final int TICK = 9;     // 倒计时滴答：短促高频

    private static final int SR = 22050;                 // 采样率
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor(r ->
            new Thread(() -> {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
                r.run();
            }, "wd-audio"));
    private static final AudioTrack[] TRACKS = new AudioTrack[10];
    private static final int[] IMPACTS = {HIT, HURT, CRIT, KILL, TICK};
    private static volatile boolean active;
    private static final byte[][] CACHE = new byte[10][]; // 预生成 PCM 缓存

    private Sfx() {}

    private static float volume(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("wd_ui", Context.MODE_PRIVATE);
        if (!prefs.getBoolean("sfx", true)) return 0;
        return Math.min(1f, prefs.getInt("vol_sfx", 85) / 100f);
    }

    /** Warm these while the first question loads, without delaying the transition. */
    public static void prepare(Context context) {
        if (volume(context) <= 0) return;
        active = true;
        for (int kind : IMPACTS) POOL.execute(() -> output(kind));
    }

    /** Separate static tracks allow a hit to interrupt a tick without waiting for it to finish. */
    public static void play(Context context, int kind) {
        if (context == null || kind < 0 || kind >= TRACKS.length) return;
        float volume = volume(context);
        if (volume <= 0) return;
        active = true;
        POOL.execute(() -> {
            AudioTrack track = output(kind);
            if (track == null) return;
            try {
                if (track.getPlayState() != AudioTrack.PLAYSTATE_STOPPED) track.stop();
                track.setPlaybackHeadPosition(0);
                track.setVolume(volume);
                track.play();
            } catch (RuntimeException unavailable) {
                releaseTrack(kind);
            }
        });
    }

    private static AudioTrack output(int kind) {
        if (TRACKS[kind] != null) return TRACKS[kind];
        byte[] data = CACHE[kind];
        if (data == null) CACHE[kind] = data = render(kind);
        try {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            AudioFormat format = new AudioFormat.Builder()
                    .setSampleRate(SR)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build();
            AudioTrack track = new AudioTrack(attrs, format, data.length,
                    AudioTrack.MODE_STATIC, android.media.AudioManager.AUDIO_SESSION_ID_GENERATE);
            TRACKS[kind] = track;
            if (track.write(data, 0, data.length) == data.length) return track;
        } catch (RuntimeException unavailable) {
            // A device without an available output can still run a round.
        }
        releaseTrack(kind);
        return null;
    }

    private static void releaseTrack(int kind) {
        AudioTrack track = TRACKS[kind];
        TRACKS[kind] = null;
        if (track != null) track.release();
    }

    public static void release() {
        if (!active) return;
        active = false;
        POOL.execute(() -> {
            for (int i = 0; i < TRACKS.length; i++) releaseTrack(i);
        });
    }

    /** 合成指定音效的 16bit 单声道 PCM。 */
    private static byte[] render(int kind) {
        short[] mix = new short[0];
        switch (kind) {
            case HIT:   mix = join(tone(660, 660, 55, 0.9), tone(880, 880, 70, 0.85)); break;
            case CRIT:  mix = join(tone(880, 880, 50, 0.9), tone(1100, 1100, 50, 0.85), tone(1320, 1320, 80, 0.8)); break;
            case HURT:  mix = tone(220, 140, 150, 0.85); break;
            case KILL:  mix = join(tone(523, 523, 65, 0.8), tone(659, 659, 65, 0.8),
                    tone(784, 784, 65, 0.8), tone(1046, 1046, 110, 0.8)); break;
            case LEVEL: mix = join(tone(523, 523, 80, 0.8), tone(659, 659, 80, 0.8),
                    tone(784, 784, 80, 0.8), tone(1046, 1046, 90, 0.85), tone(1318, 1318, 130, 0.85)); break;
            case FLIP:  mix = tone(900, 320, 95, 0.75); break;
            case EPIC:  mix = join(tone(1046, 1046, 70, 0.85), tone(1318, 1318, 70, 0.85),
                    tone(1568, 1568, 70, 0.85), tone(2093, 2093, 140, 0.85)); break;
            case WIN:   mix = join(tone(523, 523, 90, 0.8), tone(659, 659, 90, 0.8),
                    tone(784, 784, 90, 0.8), tone(1046, 1046, 140, 0.85),
                    tone(784, 784, 90, 0.75), tone(1046, 1046, 200, 0.8)); break;
            case FAIL:  mix = join(tone(330, 330, 110, 0.8), tone(262, 262, 110, 0.8), tone(196, 196, 160, 0.8)); break;
            case TICK:  mix = tone(1200, 1200, 28, 0.55); break;
            default: return new byte[0];
        }
        if (kind >= HIT && kind <= KILL) addImpact(mix, kind);
        byte[] out = new byte[mix.length * 2];
        for (int i = 0; i < mix.length; i++) {
            out[i * 2] = (byte) (mix[i] & 0xFF);
            out[i * 2 + 1] = (byte) ((mix[i] >> 8) & 0xFF);
        }
        return out;
    }

    /** 瞬态敲击和快速下落的低频主体。保留原有尾音，暴击的冲击稍重。 */
    private static void addImpact(short[] samples, int kind) {
        boolean heavy = kind == CRIT || kind == KILL;
        double phase = 0;
        int noise = 735;
        for (int i = 0; i < samples.length; i++) {
            double t = i / (double) SR;
            phase += ((kind == HURT ? 78 : 108) + 260 * Math.exp(-130 * t)) / SR;
            noise = 1664525 * noise + 1013904223;
            double edge = noise / 2147483648d * Math.exp(-155 * t);
            double body = Math.sin(2 * Math.PI * phase) * Math.exp(-(heavy ? 24 : 40) * t);
            double mixed = samples[i] * .40 + (edge * .28 + body * (heavy ? .68 : .53)) * 32767;
            samples[i] = (short) Math.max(-32767, Math.min(32767, mixed));
        }
    }

    /** 正弦（可滑音）+ 指数衰减包络。 */
    private static short[] tone(double f0, double f1, int ms, double amp) {
        int n = SR * ms / 1000;
        short[] s = new short[n];
        double phase = 0;
        for (int i = 0; i < n; i++) {
            double f = f0 + (f1 - f0) * i / n;
            double env = Math.exp(-3.2 * i / n);
            s[i] = (short) (amp * env * Math.sin(2 * Math.PI * phase) * 32767);
            phase += f / SR;
        }
        return s;
    }

    private static short[] join(short[]... parts) {
        int total = 0;
        for (short[] p : parts) total += p.length;
        short[] out = new short[total];
        int off = 0;
        for (short[] p : parts) {
            System.arraycopy(p, 0, out, off, p.length);
            off += p.length;
        }
        return out;
    }
}
