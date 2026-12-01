package com.example.einkmatome;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.graphics.fonts.FontFamily;
import android.graphics.fonts.FontStyle;
import android.os.Build;

import java.io.File;

/**
 * 画面の色とフォント。色は E-ink カレンダー（app.halfmonth.calendar の Palette.kt）と同じ値にする。
 * カラーはカレンダーのカラー版（明るい灰色の地・薄紫の丸ボタン・青の強調色）、E-ink は白黒。
 */
final class Look {
    final boolean eink;
    final int bg;       // 設定画面の地の色
    final int card;     // 一覧・記事・下の帯・枠の中の地の色
    final int text;
    final int sub;      // 日時・サイト名・書き込みの見出し・小見出しなどの控えめな文字
    final int rule;     // 枠の中の区切り線、一覧の行の間の線
    final int border;   // 枠の外枠、下の帯の上の線
    final int accent;   // 選んでいる印、強調するボタン、リンク
    final int onAccent;
    final int tonal;    // 丸いボタンと小さいボタンの地の色
    final int onTonal;
    final int selBg;    // 開いている・選んでいる行の地の色
    final int onSel;
    final int buttonLineDp; // ボタンの外枠の太さ（カラーは枠なし）
    final int radiusDp;     // 枠の角の丸み

    private Look(boolean eink, int bg, int card, int text, int sub, int rule, int border, int accent, int onAccent,
                 int tonal, int onTonal, int selBg, int onSel, int buttonLineDp, int radiusDp) {
        this.eink = eink;
        this.bg = bg;
        this.card = card;
        this.text = text;
        this.sub = sub;
        this.rule = rule;
        this.border = border;
        this.accent = accent;
        this.onAccent = onAccent;
        this.tonal = tonal;
        this.onTonal = onTonal;
        this.selBg = selBg;
        this.onSel = onSel;
        this.buttonLineDp = buttonLineDp;
        this.radiusDp = radiusDp;
    }

    static final Look COLOR = new Look(false,
            0xFFF4F5F7, Color.WHITE, 0xFF1C1F24, 0xFF5F6670, 0xFFE6E9ED, 0xFFCDD3DB,
            0xFF1F6FEB, Color.WHITE, 0xFFE8DEF8, 0xFF1D192B, 0xFFE3EDFF, 0xFF1C1F24, 0, 12);

    static final Look EINK = new Look(true,
            Color.WHITE, Color.WHITE, Color.BLACK, 0xFF555555, Color.BLACK, Color.BLACK,
            Color.BLACK, Color.WHITE, Color.WHITE, Color.BLACK, Color.BLACK, Color.WHITE, 1, 8);

    // ---------- フォント ----------

    /**
     * 「シンプル」のフォント。E-ink カレンダーで表示されるのと同じ、Android 本来のフォント
     * （英数字は Roboto、日本語は Noto Sans CJK）をファイルから直接読み込む。
     * この端末は sans-serif（標準のフォント）が MiSans に置き換えられているため、名前では指定できない。
     * 読み込めないときは null を返し、標準のフォントを使う。
     */
    static Typeface simpleFont(int weight) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null;
        try {
            File roboto = new File("/system/fonts/Roboto-Regular.ttf");
            File cjk = new File("/system/fonts/NotoSansCJK-Regular.ttc");
            if (!roboto.exists() || !cjk.exists()) return null;
            FontFamily latin = new FontFamily.Builder(font(roboto, 400, -1))
                    .addFont(font(roboto, 700, -1)).build();
            FontFamily ja = new FontFamily.Builder(font(cjk, 400, 0))
                    .addFont(font(cjk, 700, 0)).build();
            return new Typeface.CustomFallbackBuilder(latin)
                    .addCustomFallback(ja)
                    .setStyle(new FontStyle(weight, FontStyle.FONT_SLANT_UPRIGHT))
                    .build();
        } catch (Exception e) {
            return null;
        }
    }

    /** 太さを変えられるフォントのファイルから、指定した太さのフォントを作る。ttcIndex は .ttc の何番目か（-1 は指定しない） */
    private static Font font(File file, int weight, int ttcIndex) throws java.io.IOException {
        Font.Builder b = new Font.Builder(file)
                .setWeight(weight)
                .setFontVariationSettings("'wght' " + weight);
        if (ttcIndex >= 0) b.setTtcIndex(ttcIndex);
        return b.build();
    }
}
