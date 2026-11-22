package com.fongmi.android.tv.setting;

import android.content.Intent;
import android.provider.Settings;

import com.fongmi.android.tv.App;
import com.github.catvod.utils.Prefers;

public class PlayerSetting {

    public static final int EXO = 0;
    public static final int IJK = 1;
    public static final int MPV = 2;
    public static final int RENDER_SURFACE = 0;
    public static final int RENDER_TEXTURE = 1;
    public static final int AUDIO_BACKGROUND_ARTWORK = 0;
    public static final int AUDIO_BACKGROUND_DARK_NEON = 1;
    public static final int AUDIO_BACKGROUND_BLACK_GOLD = 2;
    public static final int AUDIO_BACKGROUND_SUNSET = 3;
    public static final int AUDIO_BACKGROUND_MINT = 4;
    public static final int AUDIO_BACKGROUND_CANDY = 5;
    public static final int AUDIO_BACKGROUND_SKY = 6;
    public static final int AUDIO_BACKGROUND_ROSE = 7;
    public static final int AUDIO_BACKGROUND_CYBER = 8;
    public static final int AUDIO_BACKGROUND_FOREST = 9;
    public static final int AUDIO_BACKGROUND_LEMON = 10;
    public static final int AUDIO_BACKGROUND_DUSK = 11;
    public static final int AUDIO_BACKGROUND_RANDOM = 12;
    public static final int PAD_LIVE_FULLSCREEN = 0;
    public static final int PAD_LIVE_STANDARD = 1;
    private static final int DEFAULT_PLAY_CACHE_OPTION = 0;

    public static int getPlayer() {
        int player = Prefers.getInt("player", EXO);
        if (isPlayer(player)) return player;
        putPlayer(EXO);
        return EXO;
    }

    public static void putPlayer(int player) {
        Prefers.put("player", sanitizePlayer(player));
    }

    public static boolean isImmersiveAudioMode() {
        return Prefers.getBoolean("immersive_audio_mode", false);
    }

    public static void putImmersiveAudioMode(boolean enabled) {
        Prefers.put("immersive_audio_mode", enabled);
    }

    public static int getAudioBackground() {
        return Math.min(Math.max(Prefers.getInt("audio_background", AUDIO_BACKGROUND_ARTWORK), AUDIO_BACKGROUND_ARTWORK), AUDIO_BACKGROUND_RANDOM);
    }

    public static void putAudioBackground(int background) {
        Prefers.put("audio_background", Math.min(Math.max(background, AUDIO_BACKGROUND_ARTWORK), AUDIO_BACKGROUND_RANDOM));
    }

    public static int getAudioBackgroundSeed() {
        return Prefers.getInt("audio_background_seed", 0x5A17B3);
    }

    public static void putAudioBackgroundSeed(int seed) {
        Prefers.put("audio_background_seed", seed);
    }

    public static int getAudioBackgroundDecorationSeed() {
        return Prefers.getInt("audio_background_decoration_seed", getAudioBackgroundSeed());
    }

    public static void putAudioBackgroundDecorationSeed(int seed) {
        Prefers.put("audio_background_decoration_seed", seed);
    }

    public static boolean isAudioBackgroundDecorated() {
        return Prefers.getBoolean("audio_background_decorated", true);
    }

    public static void putAudioBackgroundDecorated(boolean decorated) {
        Prefers.put("audio_background_decorated", decorated);
    }

    public static boolean isAudioBackgroundLightEffect() {
        return Prefers.getBoolean("audio_background_light_effect", false);
    }

    public static void putAudioBackgroundLightEffect(boolean enabled) {
        Prefers.put("audio_background_light_effect", enabled);
    }

    public static boolean isPlayer(int player) {
        return player == EXO;
    }

    public static int sanitizePlayer(int player) {
        return EXO;
    }

    public static int nextPlayer(int player) {
        return EXO;
    }

    public static int kernelIndex(int player) {
        return 0;
    }

    public static int kernelAt(int index) {
        return EXO;
    }

    public static int getRender() {
        return Math.min(Math.max(Prefers.getInt("render", RENDER_SURFACE), RENDER_SURFACE), RENDER_TEXTURE);
    }

    public static void putRender(int render) {
        int value = Math.min(Math.max(render, RENDER_SURFACE), RENDER_TEXTURE);
        Prefers.put("render", value);
        if (isTunnel() && value == RENDER_TEXTURE) Prefers.put("tunnel", false);
        if (isExoEnhanced() && value == RENDER_TEXTURE) Prefers.put("exo_4k_compat", false);
    }

    public static int getPadLiveMode() {
        return Prefers.getInt("pad_live_mode", PAD_LIVE_FULLSCREEN) == PAD_LIVE_STANDARD ? PAD_LIVE_STANDARD : PAD_LIVE_FULLSCREEN;
    }

    public static void putPadLiveMode(int mode) {
        Prefers.put("pad_live_mode", mode == PAD_LIVE_STANDARD ? PAD_LIVE_STANDARD : PAD_LIVE_FULLSCREEN);
    }

    public static boolean isPadLiveFullscreen() {
        return getPadLiveMode() == PAD_LIVE_FULLSCREEN;
    }

    public static final int PLAY_READY_OFF = 0;
    public static final int PLAY_READY_TOP = 1;
    public static final int PLAY_READY_BOTTOM = 2;

    /** 「准备播放」提示：关闭/顶部/底部三档白名单，异常存值回落顶部（不挡字幕，P-44）。 */
    public static int getPlayReady() {
        int mode = Prefers.getInt("play_ready", PLAY_READY_TOP);
        return mode == PLAY_READY_OFF || mode == PLAY_READY_BOTTOM ? mode : PLAY_READY_TOP;
    }

    public static void putPlayReady(int mode) {
        Prefers.put("play_ready", mode == PLAY_READY_OFF || mode == PLAY_READY_BOTTOM ? mode : PLAY_READY_TOP);
    }

    public static int getSize() {
        return Prefers.getInt("size", 2);
    }

    public static void putSize(int size) {
        Prefers.put("size", size);
    }

    /** 宫格内部间距（dp）：只允许 4/8/16 三个白名单值，任何异常存值一律回落标准 8——用户改不出非法几何（P-43）。 */
    public static int getGridGap() {
        int gap = Prefers.getInt("grid_gap", 8);
        return gap == 4 || gap == 16 ? gap : 8;
    }

    public static void putGridGap(int gap) {
        Prefers.put("grid_gap", gap == 4 || gap == 16 ? gap : 8);
    }

    /** 宫格显示重置：模式/间距/圆角/文字/图片尺寸全部回默认。 */
    public static void resetGridDisplay() {
        Prefers.put("grid_gap", 8);
        Prefers.put("grid_mode", 1);
        Prefers.put("grid_corner", 0);
        Prefers.put("grid_text", GRID_TEXT_NORMAL);
        putSize(2);
    }

    /** 首页宫格模式（接口未自带样式时的默认形态）：1 三列竖版 / 2 二列竖版 / 3 一列横版 / 4 横版列表 / 5 文字列表，白名单外回落 1（P-46）。 */
    public static int getGridMode() {
        int mode = Prefers.getInt("grid_mode", 1);
        return mode >= 2 && mode <= 5 ? mode : 1;
    }

    public static void putGridMode(int mode) {
        Prefers.put("grid_mode", mode >= 2 && mode <= 5 ? mode : 1);
    }

    public static final int GRID_CORNER_SMALL = 0;
    public static final int GRID_CORNER_LARGE = 1;
    public static final int GRID_CORNER_SQUARE = 2;

    /** 宫格卡片圆角：0 小（8dp，现状）/ 1 大（16dp）/ 2 方形（0），白名单外回落小（P-46）。 */
    public static int getGridCorner() {
        int corner = Prefers.getInt("grid_corner", GRID_CORNER_SMALL);
        return corner == GRID_CORNER_LARGE || corner == GRID_CORNER_SQUARE ? corner : GRID_CORNER_SMALL;
    }

    public static void putGridCorner(int corner) {
        Prefers.put("grid_corner", corner == GRID_CORNER_LARGE || corner == GRID_CORNER_SQUARE ? corner : GRID_CORNER_SMALL);
    }

    public static final int GRID_TEXT_SMALL = 0;
    public static final int GRID_TEXT_NORMAL = 1;
    public static final int GRID_TEXT_LARGE = 2;
    public static final int GRID_TEXT_XLARGE = 3;

    /** 宫格卡片文字大小：0 较小 / 1 正常（默认）/ 2 大（本设置引入前的现状）/ 3 较大，白名单外回落正常（P-55，用户定：以现状为「大」档、默认「正常」，一档关联卡片三处文字及其容器）。 */
    public static int getGridText() {
        int text = Prefers.getInt("grid_text", GRID_TEXT_NORMAL);
        return text == GRID_TEXT_SMALL || text == GRID_TEXT_LARGE || text == GRID_TEXT_XLARGE ? text : GRID_TEXT_NORMAL;
    }

    public static void putGridText(int text) {
        Prefers.put("grid_text", text == GRID_TEXT_SMALL || text == GRID_TEXT_LARGE || text == GRID_TEXT_XLARGE ? text : GRID_TEXT_NORMAL);
    }

    /** 首页胶囊线条图层开关（P-75，用户定版：胶囊与线条只是一个可开关的图层）：默认开启；关闭后首页回到原版形态（顶部普通工具栏、无发丝线、底栏通栏贴底不悬浮，底栏高仍 36dp）。 */
    public static boolean isHomeChrome() {
        return Prefers.getBoolean("home_chrome", true);
    }

    public static void putHomeChrome(boolean on) {
        Prefers.put("home_chrome", on);
    }

    /** 卡片文字缩放倍数（以「大」=现状 1.0 为基准）：档差克制——较小档字号仍清晰，较大档不抢占海报。 */
    public static float getGridTextScale() {
        return switch (getGridText()) {
            case GRID_TEXT_SMALL -> 0.85f;
            case GRID_TEXT_LARGE -> 1.0f;
            case GRID_TEXT_XLARGE -> 1.10f;
            default -> 0.92f;
        };
    }

    public static int getScale() {
        return Prefers.getInt("scale");
    }

    public static void putScale(int scale) {
        Prefers.put("scale", scale);
    }

    public static int getEpisodeColumn() {
        return Math.min(Math.max(Prefers.getInt("episode_column", 2), 1), 2);
    }

    public static void putEpisodeColumn(int column) {
        Prefers.put("episode_column", column == 1 ? 1 : 2);
    }

    public static int getBuffer() {
        return getBuffer(getPlayer());
    }

    public static int getBuffer(int kernel) {
        return KernelPerformanceSetting.getBuffer(sanitizePlayer(kernel));
    }

    public static void putBuffer(int buffer) {
        KernelPerformanceSetting.putBuffer(getPlayer(), buffer);
    }

    public static int getBufferBytesOption() {
        return KernelPerformanceSetting.getBufferBytesOption(getPlayer());
    }

    public static void putBufferBytesOption(int option) {
        KernelPerformanceSetting.putBufferBytesOption(getPlayer(), option);
    }

    public static int getBufferBytes() {
        return getBufferBytes(getPlayer());
    }

    public static int getBufferBytes(int kernel) {
        return switch (KernelPerformanceSetting.getBufferBytesOption(sanitizePlayer(kernel))) {
            case 1 -> 64 * 1024 * 1024;
            case 2 -> 128 * 1024 * 1024;
            case 3 -> 256 * 1024 * 1024;
            default -> 0;
        };
    }

    public static int getBackBufferOption() {
        return getBackBufferOption(getPlayer());
    }

    public static int getBackBufferOption(int kernel) {
        return KernelPerformanceSetting.getBackBufferOption(sanitizePlayer(kernel));
    }

    public static void putBackBufferOption(int option) {
        KernelPerformanceSetting.putBackBufferOption(getPlayer(), option);
    }

    public static int getBackBufferMs() {
        return getBackBufferMs(getPlayer());
    }

    public static int getBackBufferMs(int kernel) {
        return switch (KernelPerformanceSetting.getBackBufferOption(sanitizePlayer(kernel))) {
            case 1 -> 15_000;
            case 2 -> 30_000;
            case 3 -> 60_000;
            default -> 0;
        };
    }

    public static int getPlayCacheOption() {
        return KernelPerformanceSetting.getPlayCacheOption(getPlayer());
    }

    public static void putPlayCacheOption(int option) {
        KernelPerformanceSetting.putPlayCacheOption(getPlayer(), option);
    }

    public static long getPlayCacheSize() {
        return getPlayCacheSize(getPlayer());
    }

    public static long getPlayCacheSize(int kernel) {
        return switch (KernelPerformanceSetting.getPlayCacheOption(sanitizePlayer(kernel))) {
            case 1 -> 256L * 1024 * 1024;
            case 2 -> 512L * 1024 * 1024;
            case 3 -> 1024L * 1024 * 1024;
            case 4 -> 2L * 1024 * 1024 * 1024;
            default -> 128L * 1024 * 1024;
        };
    }

    public static boolean isAutoChange() {
        return Prefers.getBoolean("player_auto_change", true);
    }

    public static void putAutoChange(boolean autoChange) {
        Prefers.put("player_auto_change", autoChange);
    }

    public static boolean isAutoPlay() {
        return Prefers.getBoolean("player_auto_play", true);
    }

    public static void putAutoPlay(boolean autoPlay) {
        Prefers.put("player_auto_play", autoPlay);
    }

    /** Whether MPV should enter the HDMV Blu-ray menu instead of the main title. */
    public static int getBackground() {
        int stored = Prefers.getInt("background", BackgroundPlaybackPolicy.ON);
        int normalized = BackgroundPlaybackPolicy.normalize(stored);
        if (stored != normalized) Prefers.put("background", normalized);
        return normalized;
    }

    public static void putBackground(int background) {
        Prefers.put("background", BackgroundPlaybackPolicy.normalize(background));
    }

    public static boolean isBackgroundOff() {
        return !isBackgroundOn();
    }

    public static boolean isBackgroundOn() {
        return BackgroundPlaybackPolicy.isEnabled(getBackground());
    }

    public static float getSpeed() {
        return Math.min(Math.max(Prefers.getFloat("speed", 3), 2), 5);
    }

    public static void putSpeed(float speed) {
        Prefers.put("speed", speed);
    }

    public static float getDefaultSpeed() {
        return Math.min(Math.max(Prefers.getFloat("play_speed", 1), 0.5f), 5);
    }

    public static void putDefaultSpeed(float speed) {
        Prefers.put("play_speed", Math.min(Math.max(speed, 0.5f), 5));
    }

    public static float getBrightness() {
        return Math.min(Math.max(Prefers.getFloat("player_brightness", -1), -1), 1);
    }

    public static void putBrightness(float brightness) {
        Prefers.put("player_brightness", Math.min(Math.max(brightness, 0), 1));
    }

    public static boolean isCaption() {
        return Prefers.getBoolean("caption");
    }

    public static void putCaption(boolean caption) {
        Prefers.put("caption", caption);
    }

    public static boolean hasCaption() {
        return new Intent(Settings.ACTION_CAPTIONING_SETTINGS).resolveActivity(App.get().getPackageManager()) != null;
    }

    public static boolean isTunnel() {
        return Prefers.getBoolean("tunnel");
    }

    public static void putTunnel(boolean tunnel) {
        Prefers.put("tunnel", tunnel);
        if (tunnel) Prefers.put("render", RENDER_SURFACE);
    }

    public static boolean isTunnelingEnabled() {
        return isTunnel() && getRender() == RENDER_SURFACE;
    }

    public static boolean isExo4KCompat() {
        return isExoEnhanced();
    }

    public static boolean isExoEnhanced() {
        return Prefers.getBoolean("exo_4k_compat");
    }

    public static void putExo4KCompat(boolean value) {
        putExoEnhanced(value);
    }

    public static void putExoEnhanced(boolean value) {
        Prefers.put("exo_4k_compat", value);
        if (value) Prefers.put("render", RENDER_SURFACE);
    }

    public static boolean isAudioPrefer() {
        return isAudioPrefer(getPlayer());
    }

    public static boolean isAudioPrefer(int kernel) {
        return KernelPerformanceSetting.isAudioPrefer(sanitizePlayer(kernel));
    }

    public static void putAudioPrefer(boolean audioPrefer) {
        KernelPerformanceSetting.putAudioPrefer(getPlayer(), audioPrefer);
    }

    public static boolean isAudioPassThrough() {
        return isAudioPassThrough(getPlayer());
    }

    public static boolean isAudioPassThrough(int kernel) {
        return KernelPerformanceSetting.isAudioPassThrough(sanitizePlayer(kernel));
    }

    public static void putAudioPassThrough(boolean audioPassThrough) {
        KernelPerformanceSetting.putAudioPassThrough(getPlayer(), audioPassThrough);
    }

    public static boolean isVideoPrefer() {
        return isVideoPrefer(getPlayer());
    }

    public static boolean isVideoPrefer(int kernel) {
        return KernelPerformanceSetting.isVideoPrefer(sanitizePlayer(kernel));
    }

    public static void putVideoPrefer(boolean videoPrefer) {
        KernelPerformanceSetting.putVideoPrefer(getPlayer(), videoPrefer);
    }

    public static boolean isPreferAAC() {
        return isPreferAAC(getPlayer());
    }

    public static boolean isPreferAAC(int kernel) {
        return KernelPerformanceSetting.isPreferAac(sanitizePlayer(kernel));
    }

    public static void putPreferAAC(boolean preferAAC) {
        KernelPerformanceSetting.putPreferAac(getPlayer(), preferAAC);
    }

    public static float getSubtitleTextSize() {
        return Prefers.getFloat("subtitle_text_size");
    }

    public static void putSubtitleTextSize(float value) {
        Prefers.put("subtitle_text_size", value);
    }

    public static float getSubtitlePosition() {
        return Prefers.getFloat("subtitle_position");
    }

    public static void putSubtitlePosition(float value) {
        Prefers.put("subtitle_position", value);
    }

    public static long getLyricsTimeOffsetMs() {
        return Math.min(Math.max(Prefers.getLong("lyrics_time_offset", 0L), -5000L), 5000L);
    }

    public static void putLyricsTimeOffsetMs(long value) {
        Prefers.put("lyrics_time_offset", Math.min(Math.max(value, -5000L), 5000L));
    }

    public static int getLyricsRows() {
        return Math.min(Math.max(Prefers.getInt("lyrics_rows", 5), 1), 5);
    }

    public static void putLyricsRows(int value) {
        Prefers.put("lyrics_rows", Math.min(Math.max(value, 1), 5));
    }

    public static int getLyricsTextSizeOption() {
        return Math.min(Math.max(Prefers.getInt("lyrics_text_size", 1), 0), 3);
    }

    public static void putLyricsTextSizeOption(int value) {
        Prefers.put("lyrics_text_size", Math.min(Math.max(value, 0), 3));
    }

    public static float getLyricsTextSizeScale() {
        return switch (getLyricsTextSizeOption()) {
            case 0 -> 0.85f;
            case 2 -> 1.15f;
            case 3 -> 1.3f;
            default -> 1f;
        };
    }

    public static boolean isOsdTitle() {
        return Prefers.getBoolean("player_osd_title");
    }

    public static void putOsdTitle(boolean value) {
        Prefers.put("player_osd_title", value);
    }

    public static boolean isOsdResolution() {
        String key = "player_osd_resolution";
        return Prefers.getPrefers().contains(key) ? Prefers.getBoolean(key) : isOsdTitle();
    }

    public static void putOsdResolution(boolean value) {
        Prefers.put("player_osd_resolution", value);
    }

    public static boolean isOsdTime() {
        return Prefers.getBoolean("player_osd_time");
    }

    public static void putOsdTime(boolean value) {
        Prefers.put("player_osd_time", value);
    }

    public static boolean isOsdProgress() {
        return Prefers.getBoolean("player_osd_progress");
    }

    public static void putOsdProgress(boolean value) {
        Prefers.put("player_osd_progress", value);
    }

    public static boolean isOsdTraffic() {
        return Prefers.getBoolean("player_osd_traffic");
    }

    public static void putOsdTraffic(boolean value) {
        Prefers.put("player_osd_traffic", value);
    }

    public static boolean isOsdMini() {
        return Prefers.getBoolean("player_osd_mini");
    }

    public static void putOsdMini(boolean value) {
        Prefers.put("player_osd_mini", value);
    }

    public static boolean isOsdDiagnostics() {
        return Prefers.getBoolean("player_osd_diagnostics");
    }

    public static void putOsdDiagnostics(boolean value) {
        Prefers.put("player_osd_diagnostics", value);
    }

    public static boolean isOsdEnabled() {
        return isOsdTitle() || isOsdResolution() || isOsdTime() || isOsdProgress() || isOsdTraffic() || isOsdMini() || isOsdDiagnostics();
    }
    private static final String KEY_REMEMBER_BRIGHTNESS = "player_remember_brightness";

    public static boolean isAudioBookNotification() {
        return Prefers.getBoolean("audio_book_notification", true);
    }

    public static void putAudioBookNotification(boolean notification) {
        Prefers.put("audio_book_notification", notification);
    }

    public static boolean isBlurayMenu() {
        return Prefers.getBoolean("playback_bluray_menu", false);
    }

    public static void putBlurayMenu(boolean enabled) {
        Prefers.put("playback_bluray_menu", enabled);
    }

    public static boolean isMusicNotification() {
        return Prefers.getBoolean("audio_music_notification", true);
    }

    public static void putMusicNotification(boolean notification) {
        Prefers.put("audio_music_notification", notification);
    }

    public static boolean isRememberBrightness() {
        return Prefers.getBoolean(KEY_REMEMBER_BRIGHTNESS, false);
    }

    public static void putRememberBrightness(boolean remember) {
        Prefers.put(KEY_REMEMBER_BRIGHTNESS, remember);
        Prefers.remove("player_brightness");
    }

}
