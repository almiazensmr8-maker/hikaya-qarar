package com.hikaya.qarar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The whole game UI: one custom View, drawn on a Canvas, pure Android framework.
 * RTL Arabic, parchment & ink aesthetic, zero external libraries.
 */
final class GameView extends View {

    interface Host {
        void exitApp();
    }

    // Screen ids 0..4 are shared with GameState (persisted run screens)
    static final int SCREEN_TITLE = 0, SCREEN_INTRO = 1, SCREEN_DAY = 2, SCREEN_OUTCOME = 3,
            SCREEN_ENDING = 4, SCREEN_LOG = 5, SCREEN_HELP = 6;

    // ---- Palette ----
    static final int C_INK = 0xFF0E1822, C_INK2 = 0xFF17293A;
    static final int C_DARK_CARD = 0xFF162836, C_DARK_BORDER = 0xFF2A455B;
    static final int C_PARCH = 0xFFF4E8CE, C_PARCH_BTN = 0xFFEADCB9, C_PARCH_BTN_BORDER = 0xFFBFA678;
    static final int C_PARCH_DIV = 0xFFC8B486;
    static final int C_SEPIA = 0xFF2E2013, C_SEPIA_SOFT = 0xFF3D2C1B, C_SEPIA_MUTED = 0xFF7A6444;
    static final int C_GOLD = 0xFFE0B450, C_GOLD_SOFT = 0xFFC9A24A, C_GOLD_DARK = 0xFF8F6F22;
    static final int C_CREAM = 0xFFF1E8D3, C_MUTED = 0xFF9FB1BF, C_DIM = 0xFF6F8494;
    static final int C_DANGER = 0xFFD9694F, C_GOOD_ON_PARCH = 0xFF1F6B45, C_BAD_ON_PARCH = 0xFF9E3320;
    static final int[] METER_COLORS = {0xFFE3B959, 0xFF57B08A, 0xFF6FA9E6, 0xFFDB7057};
    static final int[] METER_INK = {0xFF8A6A16, 0xFF1F7A52, 0xFF1F5F96, 0xFFA6392A};

    private final GameState st;
    private final Host host;

    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);

    private final Typeface tfSans = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface tfSansB = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface tfSerif = Typeface.create("serif", Typeface.NORMAL);
    private final Typeface tfSerifB = Typeface.create("serif", Typeface.BOLD);

    private int W, H;
    private float u = 1f; // density unit: ~1dp
    private final int touchSlop;

    private final Map<String, StaticLayout> layoutCache = new HashMap<>();
    private final List<Hot> hots = new ArrayList<>();

    private static final class Hot {
        final RectF r;
        final Runnable action;

        Hot(RectF r, Runnable a) {
            this.r = r;
            this.action = a;
        }
    }

    private int cur = SCREEN_TITLE;
    private int logReturn = SCREEN_TITLE, helpReturn = SCREEN_TITLE;
    private long screenStart;
    private boolean confirmNew;

    // scrolling
    private float scrollY = 0f, maxScroll = 0f, downY, downScroll;
    private boolean dragging = false;

    // meter animation
    private final float[] shown = {50, 50, 50, 50};
    private final float[] animFrom = {50, 50, 50, 50};
    private long animStart = 0L;
    private static final long ANIM_MS = 750L;

    // ending badge
    private boolean endingWasNew = false;

    // background
    private LinearGradient bgGrad;
    private RadialGradient glowTitle;
    private float[] stars = new float[0];

    GameView(Context ctx, GameState st, Host host) {
        super(ctx);
        this.st = st;
        this.host = host;
        this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        snapShown();
        screenStart = SystemClock.uptimeMillis();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        W = w;
        H = h;
        u = w / 400f;
        layoutCache.clear();
        bgGrad = new LinearGradient(0, 0, 0, H, C_INK, C_INK2, Shader.TileMode.CLAMP);
        glowTitle = new RadialGradient(W / 2f, H * 0.17f, W * 0.8f, 0x30E0B450, 0x00000000, Shader.TileMode.CLAMP);
        Random rnd = new Random(11);
        int n = 54;
        stars = new float[n * 4];
        for (int i = 0; i < n; i++) {
            stars[i * 4] = rnd.nextFloat() * W;
            stars[i * 4 + 1] = rnd.nextFloat() * H * 0.8f;
            stars[i * 4 + 2] = (0.6f + rnd.nextFloat() * 1.3f) * u;
            stars[i * 4 + 3] = 0.08f + rnd.nextFloat() * 0.22f;
        }
        scrollY = 0f;
    }

    // ===================== Core helpers =====================

    private void openScreen(int s) {
        cur = s;
        scrollY = 0f;
        maxScroll = 0f;
        dragging = false;
        confirmNew = false;
        screenStart = SystemClock.uptimeMillis();
        hots.clear();
        snapShown();
        invalidate();
    }

    private void snapShown() {
        animStart = 0L;
        for (int i = 0; i < 4; i++) shown[i] = st.meter(i);
    }

    private void updateShown(long now) {
        if (animStart == 0L) return;
        if (now < animStart) {
            for (int i = 0; i < 4; i++) shown[i] = animFrom[i];
            postInvalidateOnAnimation();
            return;
        }
        float t = Math.min(1f, (now - animStart) / (float) ANIM_MS);
        float e = 1f - (1f - t) * (1f - t) * (1f - t);
        for (int i = 0; i < 4; i++) {
            shown[i] = animFrom[i] + (st.meter(i) - animFrom[i]) * e;
        }
        if (t >= 1f) {
            for (int i = 0; i < 4; i++) shown[i] = st.meter(i);
            animStart = 0L;
        } else {
            postInvalidateOnAnimation();
        }
    }

    private void text(Canvas c, String s, float sizeU, int color, boolean bold, boolean serif, float x, float y, Paint.Align align) {
        pText.setTextSize(sizeU * u);
        pText.setColor(color);
        pText.setTypeface(serif ? (bold ? tfSerifB : tfSerif) : (bold ? tfSansB : tfSans));
        pText.setTextAlign(align);
        c.drawText(s, x, y, pText);
    }

    private float centerBaseline(float cy, float sizeU, boolean bold, boolean serif) {
        pText.setTextSize(sizeU * u);
        pText.setTypeface(serif ? (bold ? tfSerifB : tfSerif) : (bold ? tfSansB : tfSans));
        Paint.FontMetrics fm = pText.getFontMetrics();
        return cy - (fm.top + fm.bottom) / 2f;
    }

    private StaticLayout layout(String text, float sizeU, int color, boolean bold, boolean serif, float widthPx, float lineMult, Layout.Alignment align) {
        int width = Math.max(1, Math.round(widthPx));
        String key = Math.round(sizeU * 10f) + "|" + color + "|" + (bold ? 1 : 0) + (serif ? 1 : 0) + "|" + width + "|" + lineMult + "|" + align.ordinal() + "|" + text;
        StaticLayout sl = layoutCache.get(key);
        if (sl != null) return sl;
        if (layoutCache.size() > 350) layoutCache.clear();
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        tp.setTextSize(sizeU * u);
        tp.setColor(color);
        tp.setTypeface(serif ? (bold ? tfSerifB : tfSerif) : (bold ? tfSansB : tfSans));
        sl = StaticLayout.Builder.obtain(text, 0, text.length(), tp, width)
                .setAlignment(align)
                .setTextDirection(TextDirectionHeuristics.RTL)
                .setLineSpacing(0f, lineMult)
                .setIncludePad(false)
                .build();
        layoutCache.put(key, sl);
        return sl;
    }

    private void drawLayout(Canvas c, StaticLayout sl, float x, float y) {
        c.save();
        c.translate(x, y);
        sl.draw(c);
        c.restore();
    }

    private void ornament(Canvas c, float cx, float cy, float halfW, int color) {
        pStroke.setColor(color);
        pStroke.setStrokeWidth(1.2f * u);
        pStroke.setStyle(Paint.Style.STROKE);
        c.drawLine(cx - halfW, cy, cx - 10f * u, cy, pStroke);
        c.drawLine(cx + 10f * u, cy, cx + halfW, cy, pStroke);
        pFill.setColor(color);
        pFill.setStyle(Paint.Style.FILL);
        Path p = new Path();
        p.moveTo(cx, cy - 4.6f * u);
        p.lineTo(cx + 4.6f * u, cy);
        p.lineTo(cx, cy + 4.6f * u);
        p.lineTo(cx - 4.6f * u, cy);
        p.close();
        c.drawPath(p, pFill);
    }

    private void drawBackground(Canvas c, boolean glow, boolean withStars) {
        pFill.setStyle(Paint.Style.FILL);
        pFill.setShader(bgGrad);
        c.drawRect(0, 0, W, H, pFill);
        pFill.setShader(null);
        if (withStars) {
            pFill.setColor(0xFFEDE3CC);
            for (int i = 0; i + 3 < stars.length; i += 4) {
                pFill.setAlpha((int) (stars[i + 3] * 255));
                c.drawCircle(stars[i], stars[i + 1], stars[i + 2], pFill);
            }
            pFill.setAlpha(255);
        }
        if (glow && glowTitle != null) {
            pFill.setShader(glowTitle);
            c.drawRect(0, 0, W, H, pFill);
            pFill.setShader(null);
        }
    }

    /** Gold filled primary button (sizeU default) */
    private void button(Canvas c, RectF r, String label, boolean primary, Runnable action) {
        button(c, r, label, primary ? 17f : 15.5f, primary, action);
    }

    private void button(Canvas c, RectF r, String label, float sizeU, boolean primary, Runnable action) {
        float rad = Math.min(r.height() / 2f, 16f * u);
        if (primary) {
            pFill.setColor(0x40000000);
            pFill.setStyle(Paint.Style.FILL);
            c.drawRoundRect(new RectF(r.left, r.top + 3.5f * u, r.right, r.bottom + 3.5f * u), rad, rad, pFill);
            pFill.setColor(C_GOLD);
            c.drawRoundRect(r, rad, rad, pFill);
            float base = centerBaseline(r.centerY(), sizeU, true, false);
            text(c, label, sizeU, C_INK, true, false, r.centerX(), base, Paint.Align.CENTER);
        } else {
            pFill.setColor(0x1AFFFFFF);
            pFill.setStyle(Paint.Style.FILL);
            c.drawRoundRect(r, rad, rad, pFill);
            pStroke.setColor(C_GOLD_SOFT);
            pStroke.setStrokeWidth(1.4f * u);
            pStroke.setStyle(Paint.Style.STROKE);
            c.drawRoundRect(r, rad, rad, pStroke);
            float base = centerBaseline(r.centerY(), sizeU, true, false);
            text(c, label, sizeU, C_GOLD, true, false, r.centerX(), base, Paint.Align.CENTER);
        }
        hots.add(new Hot(new RectF(r), action));
    }

    private static String ar(int n) {
        String s = Integer.toString(Math.abs(n));
        StringBuilder b = new StringBuilder();
        if (n < 0) b.append('−');
        for (int i = 0; i < s.length(); i++) b.append((char) ('٠' + (s.charAt(i) - '0')));
        return b.toString();
    }

    private static String signed(int d) {
        return (d > 0 ? "+" : "−") + ar(Math.abs(d));
    }

    private void drawScrollArrow(Canvas c, float cx, float y, int color, boolean up) {
        Path p = new Path();
        float w = 7.5f * u, h = 5f * u;
        if (!up) {
            p.moveTo(cx - w, y - h * 2f);
            p.lineTo(cx + w, y - h * 2f);
            p.lineTo(cx, y);
        } else {
            p.moveTo(cx - w, y);
            p.lineTo(cx + w, y);
            p.lineTo(cx, y - h * 2f);
        }
        p.close();
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(color);
        c.drawPath(p, pFill);
    }

    private void scrollHints(Canvas c, RectF card, float topY) {
        if (maxScroll > 0f && scrollY < maxScroll - 1f) {
            drawScrollArrow(c, card.centerX(), card.bottom - 9f * u, C_GOLD_DARK, false);
        }
        if (scrollY > 1f) {
            drawScrollArrow(c, card.centerX(), topY + 10f * u, C_GOLD_DARK, true);
        }
    }

    private void drawScrollbar(Canvas c, float x, float top, float bottom, int color) {
        if (maxScroll <= 0f) return;
        float trackH = bottom - top;
        float viewH = trackH; // approximate viewport = full track
        float barH = Math.max(26f * u, trackH * (trackH / (trackH + maxScroll)));
        float t = maxScroll > 0 ? scrollY / maxScroll : 0f;
        float y = top + t * (trackH - barH);
        pFill.setColor(color);
        pFill.setAlpha(150);
        pFill.setStyle(Paint.Style.FILL);
        c.drawRoundRect(new RectF(x - 2f * u, y, x + 2f * u, y + barH), 2f * u, 2f * u, pFill);
        pFill.setAlpha(255);
    }

    // ===================== Frame =====================

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        updateShown(now);
        hots.clear();
        switch (cur) {
            case SCREEN_INTRO: drawIntro(c, now); break;
            case SCREEN_DAY: drawDay(c, now); break;
            case SCREEN_OUTCOME: drawOutcome(c, now); break;
            case SCREEN_ENDING: drawEnding(c, now); break;
            case SCREEN_LOG: drawLog(c, now); break;
            case SCREEN_HELP: drawHelp(c, now); break;
            default: drawTitle(c, now); break;
        }
    }

    // ===================== Title =====================

    private String resumeCaption() {
        if (st.screen == SCREEN_DAY && st.day >= 0 && st.day < Story.DAY_ORDINALS.length) {
            return "توقّفتَ عند اليوم " + Story.DAY_ORDINALS[st.day];
        }
        if (st.screen == SCREEN_OUTCOME && st.day >= 0 && st.day < Story.DAY_ORDINALS.length) {
            return "حكمُ اليوم " + Story.DAY_ORDINALS[st.day] + " بانتظارك";
        }
        if (st.screen == SCREEN_INTRO) return "الحكايةُ لم تبدأ بعد";
        return "أكمل من حيث توقّفت";
    }

    private void drawTitle(Canvas c, long now) {
        drawBackground(c, true, true);
        float cx = W / 2f;
        float R = 54f * u;
        float cy = Math.min(H * 0.15f, 120f * u);
        drawEmblem(c, cx, cy, R, C_GOLD);

        text(c, "حكاية وقرار", 45f, C_GOLD, true, true, cx, cy + R + 58f * u, Paint.Align.CENTER);
        ornament(c, cx, cy + R + 78f * u, 96f * u, C_GOLD_DARK);
        text(c, "قاضي مدينة الزيتون", 20f, C_CREAM, false, true, cx, cy + R + 108f * u, Paint.Align.CENTER);
        text(c, "خمسة عشر يومًا  •  عشر نهايات  •  القرار قرارك", 12.5f, C_MUTED, false, false, cx, cy + R + 136f * u, Paint.Align.CENTER);

        float bw = Math.min(W - 64f * u, 336f * u);
        float left = cx - bw / 2f;
        float bh = 52f * u, gap = 12f * u;
        float y = Math.max(cy + R + 168f * u, H * 0.49f);
        boolean saved = st.hasSavedRun();

        if (!saved) {
            button(c, new RectF(left, y, left + bw, y + bh), "ابدأ الحكاية", true, this::startNewRun);
            y += bh + gap;
        } else {
            button(c, new RectF(left, y, left + bw, y + bh), "أكمل الحكاية", true, () -> openScreen(st.screen));
            text(c, resumeCaption(), 12.5f, C_MUTED, false, false, cx, y + bh + 21f * u, Paint.Align.CENTER);
            y += bh + 36f * u;
            button(c, new RectF(left, y, left + bw, y + 46f * u),
                    confirmNew ? "متأكد؟ اضغط لتأكيد حكاية جديدة" : "حكاية جديدة",
                    confirmNew ? 14f : 14.5f, false, () -> {
                        if (!confirmNew) {
                            confirmNew = true;
                            invalidate();
                        } else {
                            startNewRun();
                        }
                    });
            y += 46f * u + gap;
        }

        float half = (bw - gap) / 2f;
        float rh = 46f * u;
        button(c, new RectF(left, y, left + half, y + rh),
                "سجل النهايات " + ar(st.unlockedCount()) + "/" + ar(Story.ENDINGS.length),
                13.5f, false, () -> {
                    logReturn = SCREEN_TITLE;
                    openScreen(SCREEN_LOG);
                });
        button(c, new RectF(left + half + gap, y, left + bw, y + rh), "كيف تلعب؟", 14.5f, false, () -> {
            helpReturn = SCREEN_TITLE;
            openScreen(SCREEN_HELP);
        });

        text(c, "بلا إنترنت  •  بلا إعلانات  •  بلا أذونات", 12f, C_DIM, false, false, cx, H - 20f * u, Paint.Align.CENTER);
    }

    private void startNewRun() {
        st.newRun();
        openScreen(SCREEN_INTRO);
    }

    private void drawEmblem(Canvas c, float cx, float cy, float R, int gold) {
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(0x22E0B450);
        c.drawCircle(cx, cy, R * 1.24f, pFill);
        pFill.setColor(0xFF172A3A);
        c.drawCircle(cx, cy, R, pFill);
        pStroke.setStyle(Paint.Style.STROKE);
        pStroke.setColor(gold);
        pStroke.setStrokeWidth(2.2f * u);
        c.drawCircle(cx, cy, R, pStroke);
        pStroke.setColor(0x88E0B450);
        pStroke.setStrokeWidth(1f * u);
        c.drawCircle(cx, cy, R - 6f * u, pStroke);

        float k = R / 56f;
        c.save();
        c.translate(cx, cy);

        // post + beam + base
        pStroke.setColor(gold);
        pStroke.setStrokeWidth(3f * k);
        pStroke.setStyle(Paint.Style.STROKE);
        c.drawLine(0, -20f * k, 0, 24f * k, pStroke);
        pStroke.setStrokeWidth(2.6f * k);
        c.drawLine(-30f * k, -14f * k, 30f * k, -14f * k, pStroke);

        pFill.setColor(gold);
        // knob
        c.drawCircle(0, -24f * k, 4.2f * k, pFill);
        // pedestal
        Path base = new Path();
        base.moveTo(-10f * k, 22f * k);
        base.lineTo(10f * k, 22f * k);
        base.lineTo(20f * k, 33f * k);
        base.lineTo(-20f * k, 33f * k);
        base.close();
        c.drawPath(base, pFill);

        // pans
        for (int side = -1; side <= 1; side += 2) {
            float x = side * 30f * k;
            pStroke.setStrokeWidth(1.8f * k);
            c.drawLine(x, -14f * k, x - 11f * k, 8f * k, pStroke);
            c.drawLine(x, -14f * k, x + 11f * k, 8f * k, pStroke);
            Path bowl = new Path();
            bowl.moveTo(x - 16f * k, 8f * k);
            bowl.quadTo(x, 24f * k, x + 16f * k, 8f * k);
            bowl.close();
            c.drawPath(bowl, pFill);
        }
        c.restore();
    }

    // ===================== Intro =====================

    private void drawIntro(Canvas c, long now) {
        drawBackground(c, false, false);
        float left = 16f * u, right = W - 16f * u, top = 50f * u, bottom = H - 108f * u;

        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(0x55000000);
        c.drawRoundRect(new RectF(left + 2f * u, top + 5f * u, right + 2f * u, bottom + 5f * u), 18f * u, 18f * u, pFill);
        pFill.setColor(C_PARCH);
        c.drawRoundRect(new RectF(left, top, right, bottom), 18f * u, 18f * u, pFill);
        pStroke.setColor(C_PARCH_DIV);
        pStroke.setStrokeWidth(1.5f * u);
        pStroke.setStyle(Paint.Style.STROKE);
        c.drawRoundRect(new RectF(left + 7f * u, top + 7f * u, right - 7f * u, bottom - 7f * u), 12f * u, 12f * u, pStroke);

        text(c, "البداية", 15f, C_GOLD_DARK, true, false, W / 2f, top + 42f * u, Paint.Align.CENTER);
        ornament(c, W / 2f, top + 58f * u, 64f * u, C_GOLD_DARK);

        String s = Story.INTRO[st.introPage];
        StaticLayout sl = layout(s, 23f, C_SEPIA, false, true, (right - left) - 52f * u, 1.5f, Layout.Alignment.ALIGN_CENTER);
        float areaTop = top + 80f * u, areaBottom = bottom - 54f * u;
        float ty = areaTop + Math.max(0f, (areaBottom - areaTop - sl.getHeight()) / 2f);
        drawLayout(c, sl, left + 26f * u, ty);

        float dy = bottom - 28f * u;
        for (int i = 0; i < Story.INTRO.length; i++) {
            pFill.setColor(i == st.introPage ? C_GOLD_DARK : 0xFFC9B68C);
            c.drawCircle(W / 2f + (i - 1) * 22f * u, dy, (i == st.introPage ? 4.6f : 3.2f) * u, pFill);
        }

        float bh = 50f * u;
        float by = H - 76f * u;
        float pw = 186f * u;
        String next = st.introPage == Story.INTRO.length - 1 ? "إلى المحكمة" : "التالي";
        button(c, new RectF(right - pw, by, right, by + bh), next, true, this::introNext);

        RectF skip = new RectF(left + 4f * u, by, left + 110f * u, by + bh);
        text(c, "تخطّي", 15f, C_MUTED, false, false, skip.centerX(), centerBaseline(skip.centerY(), 15f, false, false), Paint.Align.CENTER);
        hots.add(new Hot(skip, this::introSkip));
    }

    private void introNext() {
        if (st.introPage < Story.INTRO.length - 1) {
            st.introPage++;
            st.saveRun();
            screenStart = SystemClock.uptimeMillis();
            invalidate();
        } else {
            enterCourt();
        }
    }

    private void introSkip() {
        enterCourt();
    }

    private void enterCourt() {
        st.introPage = Story.INTRO.length - 1;
        st.day = 0;
        st.screen = SCREEN_DAY;
        st.saveRun();
        openScreen(SCREEN_DAY);
    }

    // ===================== Shared pieces =====================

    private float textWidth(String s, float sizeU, boolean bold, boolean serif) {
        pText.setTextSize(sizeU * u);
        pText.setTypeface(serif ? (bold ? tfSerifB : tfSerif) : (bold ? tfSansB : tfSans));
        return pText.measureText(s);
    }

    private void drawParchmentCard(Canvas c, RectF card) {
        float rad = 18f * u;
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(0x44000000);
        c.drawRoundRect(new RectF(card.left + 2f * u, card.top + 4f * u, card.right + 2f * u, card.bottom + 4f * u), rad, rad, pFill);
        pFill.setColor(C_PARCH);
        c.drawRoundRect(card, rad, rad, pFill);
        pStroke.setColor(C_PARCH_DIV);
        pStroke.setStrokeWidth(1.2f * u);
        pStroke.setStyle(Paint.Style.STROKE);
        c.drawRoundRect(card, rad, rad, pStroke);
    }

    private void drawMeters(Canvas c, float top, long now) {
        float gap = 10f * u;
        float margin = 18f * u;
        float cellW = (W - 2f * margin - gap) / 2f;
        float cellH = 46f * u;
        for (int i = 0; i < 4; i++) {
            int col = i % 2, row = i / 2;
            float l = margin + (1 - col) * (cellW + gap);
            float t = top + row * (cellH + gap);
            RectF r = new RectF(l, t, l + cellW, t + cellH);
            pFill.setStyle(Paint.Style.FILL);
            pFill.setColor(C_DARK_CARD);
            c.drawRoundRect(r, 10f * u, 10f * u, pFill);
            pStroke.setColor(C_DARK_BORDER);
            pStroke.setStrokeWidth(1f * u);
            pStroke.setStyle(Paint.Style.STROKE);
            c.drawRoundRect(r, 10f * u, 10f * u, pStroke);

            float v = shown[i];
            int colr = METER_COLORS[i];
            boolean danger = v <= 20.5f;
            if (danger) {
                float pulse = 0.65f + 0.35f * (float) Math.sin(now / 180.0);
                pFill.setColor(C_DANGER);
                pFill.setAlpha((int) (40 * pulse));
                c.drawRoundRect(r, 10f * u, 10f * u, pFill);
                pFill.setAlpha(255);
            }
            text(c, Story.METER_NAMES[i], 13.5f, danger ? 0xFFFFD9CF : C_CREAM, true, false, r.right - 11f * u, t + 20f * u, Paint.Align.RIGHT);
            text(c, ar(Math.round(v)), 14f, danger ? C_DANGER : colr, true, true, r.left + 11f * u, t + 20f * u, Paint.Align.LEFT);

            float bl = r.left + 11f * u, br = r.right - 11f * u;
            float by = t + cellH - 12.5f * u, bh = 5f * u;
            pFill.setColor(0xFF22394B);
            c.drawRoundRect(new RectF(bl, by, br, by + bh), bh / 2f, bh / 2f, pFill);
            float frac = Math.max(0f, Math.min(1f, v / 100f));
            if (frac > 0.015f) {
                pFill.setColor(danger ? C_DANGER : colr);
                // RTL bar: fills from the right side toward the left
                c.drawRoundRect(new RectF(br - (br - bl) * frac, by, br, by + bh), bh / 2f, bh / 2f, pFill);
            }
        }
    }

    private void drawChoiceButton(Canvas c, RectF r, int idx, StaticLayout label) {
        float rad = 14f * u;
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(C_PARCH_BTN);
        c.drawRoundRect(r, rad, rad, pFill);
        pStroke.setColor(C_PARCH_BTN_BORDER);
        pStroke.setStrokeWidth(1.2f * u);
        pStroke.setStyle(Paint.Style.STROKE);
        c.drawRoundRect(r, rad, rad, pStroke);
        float cx = r.right - 28f * u, cy = r.centerY();
        pFill.setColor(C_SEPIA);
        c.drawCircle(cx, cy, 13.5f * u, pFill);
        text(c, ar(idx + 1), 15f, C_PARCH, true, true, cx, centerBaseline(cy, 15f, true, true), Paint.Align.CENTER);
        float tx = r.left + 18f * u;
        drawLayout(c, label, tx, cy - label.getHeight() / 2f);
    }

    // ===================== Day (the case) =====================

    private void drawDay(Canvas c, long now) {
        drawBackground(c, false, false);
        if (st.day < 0 || st.day >= Story.DAYS.length) return;
        Story.Day d = Story.DAYS[st.day];

        text(c, "اليوم " + Story.DAY_ORDINALS[st.day], 24.5f, C_GOLD, true, true, W - 20f * u, 44f * u, Paint.Align.RIGHT);
        text(c, "القضية " + ar(st.day + 1) + " من " + ar(Story.DAYS.length), 14f, C_MUTED, false, false, 20f * u, 43f * u, Paint.Align.LEFT);
        drawMeters(c, 58f * u, now);

        RectF card = new RectF(12f * u, 176f * u, W - 12f * u, H - 12f * u);
        drawParchmentCard(c, card);

        float pad = 24f * u;
        float contentW = card.width() - 2f * pad;
        float x = card.left + pad;

        Path clip = new Path();
        clip.addRoundRect(card, 18f * u, 18f * u, Path.Direction.CW);
        c.save();
        c.clipPath(clip);

        float y = card.top + 22f * u - scrollY;
        text(c, "القضية", 13f, C_GOLD_DARK, true, false, card.right - pad, y + 14f * u, Paint.Align.RIGHT);
        y += 24f * u;

        StaticLayout tl = layout(d.title, 27f, C_SEPIA, true, true, contentW, 1.15f, Layout.Alignment.ALIGN_NORMAL);
        drawLayout(c, tl, x, y);
        y += tl.getHeight() + 12f * u;

        ornament(c, W / 2f, y + 6f * u, 70f * u, C_GOLD_DARK);
        y += 24f * u;

        StaticLayout bl = layout(d.text, 18.5f, C_SEPIA_SOFT, false, true, contentW, 1.4f, Layout.Alignment.ALIGN_NORMAL);
        drawLayout(c, bl, x, y);
        y += bl.getHeight() + 18f * u;

        text(c, "ماذا تحكم؟", 13.5f, C_SEPIA_MUTED, true, false, card.right - pad, y + 12f * u, Paint.Align.RIGHT);
        y += 26f * u;

        float btnTextW = contentW - 70f * u;
        for (int i = 0; i < d.choices.length; i++) {
            StaticLayout cl = layout(d.choices[i].label, 16.5f, C_SEPIA, true, false, btnTextW, 1.2f, Layout.Alignment.ALIGN_NORMAL);
            float h = Math.max(50f * u, cl.getHeight() + 24f * u);
            RectF br = new RectF(x, y, x + contentW, y + h);
            drawChoiceButton(c, br, i, cl);
            float ht = Math.max(br.top, card.top);
            float hb = Math.min(br.bottom, card.bottom);
            if (hb - ht > 12f * u) {
                final int idx = i;
                hots.add(new Hot(new RectF(br.left, ht, br.right, hb), () -> choose(idx)));
            }
            y += h + 10f * u;
        }
        y += 16f * u;

        c.restore();
        maxScroll = Math.max(0f, y + scrollY - card.bottom + 4f * u);
        scrollY = Math.min(scrollY, maxScroll);
        drawScrollbar(c, card.left + 6.5f * u, card.top + 16f * u, card.bottom - 16f * u, C_GOLD_DARK);
        scrollHints(c, card, card.top);
    }

    private void choose(int idx) {
        long now = SystemClock.uptimeMillis();
        for (int i = 0; i < 4; i++) animFrom[i] = shown[i];
        st.applyChoice(idx);
        openScreen(SCREEN_OUTCOME);
        animStart = now + 200L;
        invalidate();
    }

    // ===================== Outcome (what happened) =====================

    private void drawOutcome(Canvas c, long now) {
        drawBackground(c, false, false);
        if (st.day < 0 || st.day >= Story.DAYS.length) return;
        Story.Day d = Story.DAYS[st.day];
        Story.Choice ch = (st.outcomeChoice >= 0 && st.outcomeChoice < d.choices.length) ? d.choices[st.outcomeChoice] : null;

        text(c, "الحكم", 24.5f, C_GOLD, true, true, W - 20f * u, 44f * u, Paint.Align.RIGHT);
        text(c, "اليوم " + Story.DAY_ORDINALS[st.day], 14f, C_MUTED, false, false, 20f * u, 43f * u, Paint.Align.LEFT);
        drawMeters(c, 58f * u, now);

        float btnH = 52f * u;
        float btnY = H - 68f * u;
        RectF card = new RectF(12f * u, 176f * u, W - 12f * u, btnY - 16f * u);
        drawParchmentCard(c, card);

        float pad = 24f * u;
        float contentW = card.width() - 2f * pad;
        float x = card.left + pad;

        Path clip = new Path();
        clip.addRoundRect(card, 18f * u, 18f * u, Path.Direction.CW);
        c.save();
        c.clipPath(clip);

        float y = card.top + 22f * u - scrollY;
        text(c, "قرارك", 13f, C_GOLD_DARK, true, false, card.right - pad, y + 14f * u, Paint.Align.RIGHT);
        y += 24f * u;

        if (ch != null) {
            StaticLayout cl = layout("«" + ch.label + "»", 19f, C_SEPIA, false, true, contentW, 1.3f, Layout.Alignment.ALIGN_NORMAL);
            drawLayout(c, cl, x, y);
            y += cl.getHeight() + 10f * u;
        }

        ornament(c, W / 2f, y + 6f * u, 70f * u, C_GOLD_DARK);
        y += 24f * u;

        text(c, "ما جرى بعد ذلك", 13.5f, C_SEPIA_MUTED, true, false, card.right - pad, y + 12f * u, Paint.Align.RIGHT);
        y += 24f * u;

        if (ch != null) {
            StaticLayout bl = layout(ch.outcome, 19f, C_SEPIA_SOFT, false, true, contentW, 1.42f, Layout.Alignment.ALIGN_NORMAL);
            drawLayout(c, bl, x, y);
            y += bl.getHeight() + 18f * u;

            // Delta chips, laid out right-to-left
            float chipH = 30f * u, gapC = 8f * u;
            float chipX = card.right - pad;
            float chipTop = y;
            boolean any = false;
            for (int i = 0; i < 4; i++) {
                int dv = ch.delta[i];
                if (dv == 0) continue;
                String label = Story.METER_NAMES[i] + " " + signed(dv);
                float tw = textWidth(label, 13.5f, true, false);
                float cw = tw + 24f * u;
                if (chipX - cw < card.left + pad) {
                    chipX = card.right - pad;
                    chipTop += chipH + gapC;
                }
                RectF cr = new RectF(chipX - cw, chipTop, chipX, chipTop + chipH);
                int col = dv > 0 ? C_GOOD_ON_PARCH : C_BAD_ON_PARCH;
                pFill.setStyle(Paint.Style.FILL);
                pFill.setColor(0xFFE9D9B5);
                c.drawRoundRect(cr, chipH / 2f, chipH / 2f, pFill);
                pStroke.setColor(col);
                pStroke.setStrokeWidth(1.2f * u);
                pStroke.setStyle(Paint.Style.STROKE);
                c.drawRoundRect(cr, chipH / 2f, chipH / 2f, pStroke);
                text(c, label, 13.5f, col, true, false, cr.centerX(), centerBaseline(cr.centerY(), 13.5f, true, false), Paint.Align.CENTER);
                chipX -= cw + gapC;
                any = true;
            }
            if (any) y = chipTop + chipH + 16f * u;
        }

        if (st.collapsed) {
            Story.Ending e = Story.byId(st.endingId);
            int meter = (e != null && e.accent >= 0) ? e.accent : Story.ADL;
            String warn = "اهتزَّ الميزان... لقد انكسر ميزان " + Story.METER_NAMES[meter] + "!";
            StaticLayout wl = layout(warn, 18f, C_BAD_ON_PARCH, true, false, contentW, 1.3f, Layout.Alignment.ALIGN_NORMAL);
            drawLayout(c, wl, x, y);
            y += wl.getHeight() + 8f * u;
            StaticLayout wl2 = layout("لم يبقَ في يدك ما تُصلح به... لكنّ الحكاية لم تنتهِ بعد.", 16.5f, C_SEPIA_MUTED, false, true, contentW, 1.35f, Layout.Alignment.ALIGN_NORMAL);
            drawLayout(c, wl2, x, y);
            y += wl2.getHeight() + 14f * u;
        } else if (st.day >= Story.DAYS.length - 1) {
            StaticLayout fl = layout("انتهت الأيامُ الخمسةَ عشر... وحانَ وقتُ الحساب.", 18f, C_SEPIA, true, false, contentW, 1.3f, Layout.Alignment.ALIGN_NORMAL);
            drawLayout(c, fl, x, y);
            y += fl.getHeight() + 14f * u;
        }
        y += 14f * u;

        c.restore();
        maxScroll = Math.max(0f, y + scrollY - card.bottom + 4f * u);
        scrollY = Math.min(scrollY, maxScroll);
        drawScrollbar(c, card.left + 6.5f * u, card.top + 16f * u, card.bottom - 16f * u, C_GOLD_DARK);
        scrollHints(c, card, card.top);

        boolean last = st.collapsed || st.day >= Story.DAYS.length - 1;
        button(c, new RectF(28f * u, btnY, W - 28f * u, btnY + btnH), last ? "اعرف النهاية" : "اليوم التالي", true, this::outcomeNext);
    }

    private void outcomeNext() {
        boolean ended = st.proceedFromOutcome();
        endingWasNew = ended && st.lastUnlockWasNew;
        openScreen(ended ? SCREEN_ENDING : SCREEN_DAY);
    }

    // ===================== Ending =====================

    private void drawStar4(Canvas c, float cx, float cy, float outer, float inner, int color) {
        Path p = new Path();
        for (int i = 0; i < 8; i++) {
            double ang = Math.PI / 4.0 * i - Math.PI / 2.0;
            float r = (i % 2 == 0) ? outer : inner;
            float px = cx + (float) (Math.cos(ang) * r);
            float py = cy + (float) (Math.sin(ang) * r);
            if (i == 0) p.moveTo(px, py);
            else p.lineTo(px, py);
        }
        p.close();
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(color);
        c.drawPath(p, pFill);
    }

    private void drawDiamond(Canvas c, float cx, float cy, float r, int color) {
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(color);
        Path p = new Path();
        p.moveTo(cx, cy - r);
        p.lineTo(cx + r, cy);
        p.lineTo(cx, cy + r);
        p.lineTo(cx - r, cy);
        p.close();
        c.drawPath(p, pFill);
    }

    private float drawParchmentMeters(Canvas c, float x, float y, float contentW) {
        float gap = 10f * u;
        float cellW = (contentW - gap) / 2f;
        float cellH = 36f * u;
        for (int i = 0; i < 4; i++) {
            int col = i % 2, row = i / 2;
            float l = x + (1 - col) * (cellW + gap);
            float t = y + row * (cellH + gap);
            float v = st.meter(i);
            int ic = METER_INK[i];
            text(c, Story.METER_NAMES[i], 13.5f, C_SEPIA, true, false, l + cellW, t + 14f * u, Paint.Align.RIGHT);
            text(c, ar((int) v), 14f, ic, true, true, l, t + 14f * u, Paint.Align.LEFT);
            float bl = l, br = l + cellW, by = t + cellH - 11f * u, bh = 5f * u;
            pFill.setColor(0xFFDDCBA4);
            c.drawRoundRect(new RectF(bl, by, br, by + bh), bh / 2f, bh / 2f, pFill);
            float frac = v / 100f;
            if (frac > 0.01f) {
                pFill.setColor(ic);
                c.drawRoundRect(new RectF(br - (br - bl) * frac, by, br, by + bh), bh / 2f, bh / 2f, pFill);
            }
        }
        return y + 2f * cellH + gap;
    }

    private void drawEnding(Canvas c, long now) {
        drawBackground(c, true, false);
        Story.Ending e = Story.byId(st.endingId);
        if (e == null) e = Story.ENDINGS[0];
        int accent = e.accent >= 0 ? METER_COLORS[e.accent] : (e.accent == -2 ? 0xFFB79CFF : C_GOLD);
        if (e.collapse) accent = C_DANGER;

        float cx = W / 2f;
        float R = 32f * u;
        float cy = 62f * u;
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor((accent & 0x00FFFFFF) | 0x26000000);
        c.drawCircle(cx, cy, R * 1.28f, pFill);
        pFill.setColor(0xFF172A3A);
        c.drawCircle(cx, cy, R, pFill);
        pStroke.setColor(accent);
        pStroke.setStrokeWidth(2.2f * u);
        pStroke.setStyle(Paint.Style.STROKE);
        c.drawCircle(cx, cy, R, pStroke);
        drawStar4(c, cx, cy, 14f * u, 4.5f * u, accent);

        text(c, "النهاية", 14f, accent, true, false, cx, cy + R + 25f * u, Paint.Align.CENTER);

        StaticLayout tl = layout(e.title, 33f, e.collapse ? 0xFFFFD0C6 : C_GOLD, true, true, W - 48f * u, 1.15f, Layout.Alignment.ALIGN_CENTER);
        float titleTop = cy + R + 34f * u;
        drawLayout(c, tl, 24f * u, titleTop);
        float y = titleTop + tl.getHeight() + 8f * u;

        if (endingWasNew) {
            float tw = textWidth("نهاية جديدة", 12.5f, true, false) + 44f * u;
            RectF pr = new RectF(cx - tw / 2f, y, cx + tw / 2f, y + 26f * u);
            pFill.setColor(0x26E0B450);
            c.drawRoundRect(pr, 13f * u, 13f * u, pFill);
            pStroke.setColor(C_GOLD_SOFT);
            pStroke.setStrokeWidth(1.2f * u);
            pStroke.setStyle(Paint.Style.STROKE);
            c.drawRoundRect(pr, 13f * u, 13f * u, pStroke);
            text(c, "نهاية جديدة", 12.5f, C_GOLD, true, false, cx, centerBaseline(pr.centerY(), 12.5f, true, false), Paint.Align.CENTER);
            drawDiamond(c, pr.left + 13f * u, pr.centerY(), 3.4f * u, C_GOLD);
            drawDiamond(c, pr.right - 13f * u, pr.centerY(), 3.4f * u, C_GOLD);
            y += 26f * u + 8f * u;
        }
        y += 10f * u;

        float bw = W - 56f * u;
        float bh = 50f * u;
        float primaryY = H - 122f * u;
        float secondaryY = H - 62f * u;

        RectF card = new RectF(16f * u, y, W - 16f * u, primaryY - 14f * u);
        drawParchmentCard(c, card);

        float pad = 24f * u;
        float contentW = card.width() - 2f * pad;
        float x = card.left + pad;

        Path clip = new Path();
        clip.addRoundRect(card, 18f * u, 18f * u, Path.Direction.CW);
        c.save();
        c.clipPath(clip);

        float yy = card.top + 20f * u - scrollY;
        StaticLayout bl = layout(e.body, 18.5f, C_SEPIA_SOFT, false, true, contentW, 1.42f, Layout.Alignment.ALIGN_NORMAL);
        drawLayout(c, bl, x, yy);
        yy += bl.getHeight() + 12f * u;

        ornament(c, cx, yy + 6f * u, 64f * u, C_GOLD_DARK);
        yy += 22f * u;

        text(c, "الموازينُ في نهايةِ الحكاية", 13f, C_SEPIA_MUTED, true, false, card.right - pad, yy + 12f * u, Paint.Align.RIGHT);
        yy += 22f * u;
        yy = drawParchmentMeters(c, x, yy, contentW);
        yy += 8f * u;

        c.restore();
        maxScroll = Math.max(0f, yy + scrollY - card.bottom + 4f * u);
        scrollY = Math.min(scrollY, maxScroll);
        drawScrollbar(c, card.left + 6.5f * u, card.top + 16f * u, card.bottom - 16f * u, C_GOLD_DARK);
        scrollHints(c, card, card.top);

        button(c, new RectF(28f * u, primaryY, 28f * u + bw, primaryY + bh), "ابدأ حكاية جديدة", true, this::startNewRun);
        float gap = 10f * u;
        float half = (bw - gap) / 2f;
        button(c, new RectF(28f * u, secondaryY, 28f * u + half, secondaryY + 46f * u), "سجل النهايات", 14.5f, false, () -> {
            logReturn = SCREEN_ENDING;
            openScreen(SCREEN_LOG);
        });
        button(c, new RectF(28f * u + half + gap, secondaryY, 28f * u + bw, secondaryY + 46f * u), "الرئيسية", 14.5f, false, () -> openScreen(SCREEN_TITLE));
    }

    // ===================== Endings log =====================

    private void drawLog(Canvas c, long now) {
        drawBackground(c, false, false);
        text(c, "سجل النهايات", 27f, C_GOLD, true, true, W - 22f * u, 50f * u, Paint.Align.RIGHT);
        int count = st.unlockedCount();
        text(c, "اكتشفتَ " + ar(count) + " من " + ar(Story.ENDINGS.length), 14f, C_MUTED, false, false, 22f * u, 49f * u, Paint.Align.LEFT);

        float pbL = 22f * u, pbR = W - 22f * u, pbY = 66f * u, pbH = 6f * u;
        pFill.setColor(0xFF1E3446);
        c.drawRoundRect(new RectF(pbL, pbY, pbR, pbY + pbH), 3f * u, 3f * u, pFill);
        float pf = count / (float) Story.ENDINGS.length;
        if (pf > 0.01f) {
            pFill.setColor(C_GOLD);
            c.drawRoundRect(new RectF(pbR - (pbR - pbL) * pf, pbY, pbR, pbY + pbH), 3f * u, 3f * u, pFill);
        }

        float btnH = 48f * u, btnY = H - 62f * u;
        float listTop = 88f * u, listBottom = btnY - 12f * u;
        float cardL = 14f * u, cardR = W - 14f * u, cardW = cardR - cardL;
        float pad = 16f * u, gap = 10f * u;

        c.save();
        Path clipRect = new Path();
        clipRect.addRect(cardL, listTop, cardR, listBottom, Path.Direction.CW);
        c.clipPath(clipRect);

        float y = listTop - scrollY;
        for (Story.Ending e : Story.ENDINGS) {
            boolean un = st.isUnlocked(e.id);
            int accent = e.collapse ? C_DANGER : (e.accent >= 0 ? METER_COLORS[e.accent] : C_GOLD);
            StaticLayout sub = layout(un ? e.teaser : "تلميح: " + e.hint, 13.5f,
                    un ? C_MUTED : 0xFFB79F6B, false, false, cardW - 2f * pad - (un ? 0f : 26f * u), 1.25f, Layout.Alignment.ALIGN_NORMAL);
            float cardH = 34f * u + sub.getHeight() + 14f * u;
            RectF r = new RectF(cardL, y, cardR, y + cardH);
            if (r.bottom > listTop - scrollY && r.top < listBottom - scrollY) {
                pFill.setStyle(Paint.Style.FILL);
                pFill.setColor(un ? 0xFF172A3A : 0xFF11202E);
                c.drawRoundRect(r, 14f * u, 14f * u, pFill);
                pStroke.setColor(un ? 0xFF35546B : 0xFF21384A);
                pStroke.setStrokeWidth(1.1f * u);
                pStroke.setStyle(Paint.Style.STROKE);
                c.drawRoundRect(r, 14f * u, 14f * u, pStroke);
                if (un) {
                    pFill.setColor(accent);
                    c.drawRoundRect(new RectF(cardR - 5f * u, y + 12f * u, cardR - 1.5f * u, y + cardH - 12f * u), 2f * u, 2f * u, pFill);
                    String title = e.title;
                    text(c, title, 19f, C_CREAM, true, true, cardR - pad - 4f * u, y + 26f * u, Paint.Align.RIGHT);
                    float tw = textWidth(title, 19f, true, true);
                    drawStar4(c, cardR - pad - 4f * u - tw - 12f * u, y + 20f * u, 5.5f * u, 1.9f * u, accent);
                    drawLayout(c, sub, cardL + pad, y + 34f * u);
                } else {
                    text(c, "نهاية لم تُكتشف بعد", 16.5f, 0xFF8EA3B4, true, false, cardR - pad, y + 25f * u, Paint.Align.RIGHT);
                    // small "؟" badge on the left of the card
                    pFill.setColor(0xFF21384A);
                    c.drawCircle(cardL + pad + 8f * u, y + 21f * u, 10f * u, pFill);
                    text(c, "؟", 13f, 0xFF8EA3B4, true, true, cardL + pad + 8f * u, centerBaseline(y + 21f * u, 13f, true, true), Paint.Align.CENTER);
                    drawLayout(c, sub, cardL + pad + 26f * u, y + 34f * u);
                }
            }
            y += cardH + gap;
        }
        c.restore();
        maxScroll = Math.max(0f, y + scrollY - listBottom + 2f * u);
        scrollY = Math.min(scrollY, maxScroll);
        drawScrollbar(c, W - 6f * u, listTop + 8f * u, listBottom - 8f * u, C_GOLD_SOFT);
        if (maxScroll > 0f && scrollY < maxScroll - 1f) drawScrollArrow(c, W / 2f, listBottom - 4f * u, C_GOLD_SOFT, false);
        if (scrollY > 1f) drawScrollArrow(c, W / 2f, listTop - 1f * u, C_GOLD_SOFT, true);

        button(c, new RectF(28f * u, btnY, W - 28f * u, btnY + btnH), "رجوع", true, () -> openScreen(logReturn));
    }

    // ===================== Help =====================

    private void drawHelp(Canvas c, long now) {
        drawBackground(c, false, false);
        text(c, "كيف تلعب؟", 27f, C_GOLD, true, true, W - 22f * u, 50f * u, Paint.Align.RIGHT);

        float btnH = 48f * u, btnY = H - 62f * u;
        RectF card = new RectF(14f * u, 72f * u, W - 14f * u, btnY - 12f * u);
        drawParchmentCard(c, card);

        float pad = 24f * u;
        float contentW = card.width() - 2f * pad;
        float x = card.left + pad;

        Path clip = new Path();
        clip.addRoundRect(card, 18f * u, 18f * u, Path.Direction.CW);
        c.save();
        c.clipPath(clip);

        float y = card.top + 24f * u - scrollY;
        StaticLayout intro = layout(Story.HELP_INTRO, 18.5f, C_SEPIA, true, false, contentW, 1.35f, Layout.Alignment.ALIGN_NORMAL);
        drawLayout(c, intro, x, y);
        y += intro.getHeight() + 14f * u;

        for (int i = 0; i < 4; i++) {
            int ic = METER_INK[i];
            pFill.setColor(ic);
            pFill.setStyle(Paint.Style.FILL);
            c.drawCircle(card.right - pad - 6f * u, y + 9f * u, 5.5f * u, pFill);
            text(c, Story.METER_NAMES[i], 17f, ic, true, true, card.right - pad - 20f * u, y + 15f * u, Paint.Align.RIGHT);
            y += 24f * u;
            StaticLayout dl = layout(Story.HELP_METERS[i], 16f, C_SEPIA_SOFT, false, true, contentW, 1.35f, Layout.Alignment.ALIGN_NORMAL);
            drawLayout(c, dl, x, y);
            y += dl.getHeight() + 12f * u;
        }

        ornament(c, W / 2f, y + 4f * u, 60f * u, C_GOLD_DARK);
        y += 18f * u;

        StaticLayout outro = layout(Story.HELP_OUTRO, 18f, C_SEPIA, false, true, contentW, 1.4f, Layout.Alignment.ALIGN_NORMAL);
        drawLayout(c, outro, x, y);
        y += outro.getHeight() + 16f * u;

        StaticLayout note = layout("نهاياتك المكتشفة: " + ar(st.unlockedCount()) + " من " + ar(Story.ENDINGS.length), 16f, C_SEPIA_MUTED, true, false, contentW, 1.3f, Layout.Alignment.ALIGN_NORMAL);
        drawLayout(c, note, x, y);
        y += note.getHeight() + 14f * u;

        c.restore();
        maxScroll = Math.max(0f, y + scrollY - card.bottom + 4f * u);
        scrollY = Math.min(scrollY, maxScroll);
        drawScrollbar(c, card.left + 6.5f * u, card.top + 16f * u, card.bottom - 16f * u, C_GOLD_DARK);
        scrollHints(c, card, card.top);

        button(c, new RectF(28f * u, btnY, W - 28f * u, btnY + btnH), "فهمت، رجوع", true, () -> openScreen(helpReturn));
    }

    // ===================== Input =====================

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        float x = ev.getX(), y = ev.getY();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downY = y;
                downScroll = scrollY;
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (maxScroll > 0f) {
                    float dy = y - downY;
                    if (!dragging && Math.abs(dy) > touchSlop) dragging = true;
                    if (dragging) {
                        scrollY = Math.max(0f, Math.min(maxScroll, downScroll - dy));
                        invalidate();
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (!dragging) {
                    for (int i = hots.size() - 1; i >= 0; i--) {
                        Hot h = hots.get(i);
                        if (h.r.contains(x, y)) {
                            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                            dragging = false;
                            h.action.run();
                            return true;
                        }
                    }
                }
                dragging = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                return true;
        }
        return super.onTouchEvent(ev);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    /** System back button. Returns true if consumed by the game. */
    boolean handleBack() {
        if (cur == SCREEN_TITLE) return false;
        if (cur == SCREEN_INTRO) {
            if (st.introPage > 0) {
                st.introPage--;
                st.saveRun();
                screenStart = SystemClock.uptimeMillis();
                invalidate();
            } else {
                openScreen(SCREEN_TITLE);
            }
            return true;
        }
        if (cur == SCREEN_LOG) {
            openScreen(logReturn);
            return true;
        }
        if (cur == SCREEN_HELP) {
            openScreen(helpReturn);
            return true;
        }
        // Day / Outcome / Ending: back returns to the title; the run stays resumable.
        openScreen(SCREEN_TITLE);
        return true;
    }
}
