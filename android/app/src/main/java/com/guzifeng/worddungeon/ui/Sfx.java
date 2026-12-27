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
    public static final int HIT = 0;      // 答对：短促的硬质敲击
    public static final int CRIT = 1;     // 暴击/复仇：重击叠加金属裂响
    public static final int HURT = 2;     // 受击/断连：低沉下坠和两段折断声
    public static final int KILL = 3;     // 击杀：低频重击加明亮碎响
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
    private static volatile int session;
    private static final byte[][] CACHE = new byte[10][]; // 预生成 PCM 缓存

    private Sfx() {}

    private static float volume(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("wd_ui", Context.MODE_PRIVATE);
        if (!prefs.getBoolean("sfx", true)) return 0;
        return Math.min(1f, prefs.getInt("vol_sfx", 85) / 100f);
    }

    /** 首页空闲时分批生成采样，实际播放仍等用户开始。缓存只在音频线程读写。 */
    public static void cacheImpacts(Context context) {
        if (volume(context) > 0) POOL.execute(() -> cacheNext(0));
    }

    private static void cacheNext(int index) {
        if (active) return;
        int kind = index == 0 ? FLIP : IMPACTS[index - 1];
        if (CACHE[kind] == null) CACHE[kind] = render(kind);
        if (index < IMPACTS.length) POOL.execute(() -> cacheNext(index + 1));
    }

    /** 分次预热，播放请求最多只需要等正在准备的那一个音效。 */
    public static void prepare(Context context) {
        if (context == null || volume(context) <= 0) return;
        active = true;
        int id = session;
        POOL.execute(() -> warm(id, 0));
    }

    private static void warm(int id, int index) {
        if (!active || id != session) return;
        output(IMPACTS[index]);
        if (index + 1 < IMPACTS.length) POOL.execute(() -> warm(id, index + 1));
    }

    /** Separate static tracks allow a hit to interrupt a tick without waiting for it to finish. */
    public static void play(Context context, int kind) {
        play(context, kind, false);
    }

    /** Keep both system service calls off the touch path. Vibration also works when muted. */
    static void playImpact(Context context, int kind) {
        play(context, kind, true);
    }

    private static void play(Context context, int kind, boolean withTouch) {
        if (context == null || kind < 0 || kind >= TRACKS.length) return;
        float volume = volume(context);
        if (volume <= 0 && !withTouch) return;
        Context app = withTouch ? context.getApplicationContext() : null;
        active = true;
        int id = session;
        POOL.execute(() -> {
            if (!active || id != session) return;
            if (withTouch) {
                try {
                    Ui.impact(app, kind);
                } catch (RuntimeException unavailable) {
                    // A missing vibrator must not suppress the sound or interrupt the round.
                }
            }
            if (volume <= 0 || !active || id != session) return;
            AudioTrack track = output(kind);
            if (track == null || !active || id != session) return;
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
        session++;
        POOL.execute(() -> {
            for (int i = 0; i < TRACKS.length; i++) releaseTrack(i);
        });
    }

    /** 合成指定音效的 16bit 单声道 PCM。 */
    private static byte[] render(int kind) {
        if (kind >= HIT && kind <= KILL) return impactPcm(kind);
        short[] mix;
        switch (kind) {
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
        byte[] out = new byte[mix.length * 2];
        for (int i = 0; i < mix.length; i++) {
            out[i * 2] = (byte) (mix[i] & 0xFF);
            out[i * 2 + 1] = (byte) ((mix[i] >> 8) & 0xFF);
        }
        return out;
    }

    /**
     * 前几毫秒的高频噪声标出接触点，快速下降的共振表现重量。
     * 加入中频谐波，让小扬声器也能区分重击和断连。只在音频线程首次使用时合成。
     */
    private static byte[] impactPcm(int kind) {
        boolean hurt = kind == HURT;
        boolean lethal = kind == KILL;
        boolean heavy = lethal || kind == CRIT;
        int ms = lethal ? 210 : heavy ? 168 : hurt ? 158 : 105;
        int n = SR * ms / 1000;
        byte[] pcm = new byte[n * 2];
        double tau = 2 * Math.PI;
        double floor = hurt ? 81 : heavy ? 107 : 164;
        double bend = hurt ? 220 : heavy ? 475 : 330;
        double decay = hurt ? 20 : heavy ? 27 : 48;
        double phase = 0, low = 0;
        int seed = 735 + kind * 97;
        for (int i = 0; i < n; i++) {
            double t = i / (double) SR;
            seed = 1664525 * seed + 1013904223;
            double noise = seed / 2147483648d;
            low += .29 * (noise - low);
            double edge = noise - low;
            phase += tau * (floor + bend * Math.exp(-(hurt ? 30 : 114) * t)) / SR;
            double body = Math.sin(phase) + .38 * Math.sin(2 * phase) + .16 * Math.sin(3 * phase);
            double sample = body * Math.exp(-decay * t) * (heavy ? .85 : .64);

            if (hurt) {
                // 短而干的两段断裂和向下滑落的粗糙尾音。
                sample += (.46 * edge + .28 * Math.sin(phase * 3.74)) * Math.exp(-143 * t);
                sample += .51 * low * Math.exp(-24 * t);
                if (t > .039) {
                    double u = t - .039;
                    sample += (.43 * edge + .39 * Math.sin(tau * 276 * u)) * Math.exp(-95 * u);
                }
            } else if (heavy) {
                // 金属冲击的两个非整数倍共振。击杀多一层稍晚出现的碎响。
                sample += .76 * edge * Math.exp(-175 * t);
                sample += (.30 * Math.sin(tau * 1423 * t) + .18 * Math.sin(tau * 2459 * t))
                        * Math.exp(-38 * t);
                if (t > .024) {
                    double u = t - .024;
                    sample += .44 * edge * Math.exp(-172 * u)
                            + .29 * Math.sin(tau * 1841 * u) * Math.exp(-41 * u);
                }
                if (lethal && t > .061) {
                    double u = t - .061;
                    sample += .36 * edge * Math.exp(-75 * u)
                            + .28 * Math.sin(tau * (912 + 3200 * u) * u) * Math.exp(-21 * u);
                }
            } else {
                sample += .51 * edge * Math.exp(-260 * t)
                        + .28 * Math.sin(tau * 986 * t) * Math.exp(-65 * t);
            }
            // 首尾的小斜坡消除拼接杂音，软限幅给叠加的奖励音效留余量。
            double envelope = Math.min(1, i / 9d) * Math.min(1, (n - i - 1) / 176d);
            int value = (int) Math.round(29100 * Math.tanh(sample * 1.32) * envelope);
            pcm[2 * i] = (byte) value;
            pcm[2 * i + 1] = (byte) (value >> 8);
        }
        return pcm;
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
