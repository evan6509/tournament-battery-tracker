package com.evan.batterydirect;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Presentation only. The camera still sends the entire unmodified preview to the decoder. */
final class ScannerView extends LinearLayout {
    private static final long WARNING_MS = 2200;
    private final AccentPalette accent;
    private final UiColors colors;
    private final Guide guide;
    private final ImageView symbol;
    private final TextView prompt;
    private boolean warning;
    private long lastWrongCode;

    ScannerView(Context context, SurfaceView preview, AccentPalette accent, UiColors colors, Runnable back) {
        super(context);
        this.accent = accent;
        this.colors=colors;
        FieldUi ui = new FieldUi(context,colors);
        Configuration config = getResources().getConfiguration();
        boolean wide = config.screenWidthDp > config.screenHeightDp;
        setOrientation(wide ? HORIZONTAL : VERTICAL);
        setBackgroundColor(colors.surface);
        if (Build.VERSION.SDK_INT >= 35) {
            setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets safe = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets;
            });
        }

        FrameLayout finder = new FrameLayout(context);
        guide = new Guide(context, ui, accent.selected);
        preview.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        finder.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        finder.addView(guide, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout header = ui.row();
        header.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        ImageButton close = new ImageButton(context);
        close.setBackground(ui.touch(accent.tint, colors.border, 24, accent));
        close.setImageDrawable(new FieldIcon(FieldIcon.BACK, accent.foreground));
        close.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        close.setContentDescription("Back to dashboard");
        close.setTooltipText("Back to dashboard");
        close.setOnClickListener(v -> back.run());
        header.addView(close, new LayoutParams(ui.dp(48), ui.dp(48)));
        TextView title = ui.heading("Scan QR code", 21);
        title.setTextColor(accent.foreground);
        title.setPadding(ui.dp(14), 0, 0, 0);
        header.addView(title, ui.flex());

        // Constrain just the instructions at large font sizes, never the camera or Back button.
        ScrollView instructions = new ScrollView(context) {
            @Override protected void onMeasure(int width, int height) {
                if (!wide && config.screenHeightDp > 0) {
                    int limit = Math.min(MeasureSpec.getSize(height), ui.dp(config.screenHeightDp)/3);
                    height = MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST);
                }
                super.onMeasure(width, height);
            }
        };
        LinearLayout card = wide ? ui.column() : ui.row();
        card.setBackground(ui.shape(colors.card, colors.border, 19));
        card.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
        symbol = new ImageView(context);
        symbol.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        symbol.setBackground(ui.shape(accent.tint, 0, 13));
        symbol.setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9));
        symbol.setImageDrawable(new ToolbarIcon(true, accent.foreground));
        card.addView(symbol, new LayoutParams(ui.dp(44), ui.dp(44)));
        LinearLayout copy = ui.column();
        if (!wide && (config.screenWidthDp < 350 || config.fontScale > 1.25f)) {
            symbol.setVisibility(GONE);
        } else {
            copy.setPadding(wide ? 0 : ui.dp(14), wide ? ui.dp(12) : 0, 0, 0);
        }
        prompt = ui.heading("Opening camera…", 18);
        prompt.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        copy.addView(prompt);
        TextView detail = ui.label("Scan a tablet to pair it, or another dashboard to copy its setup.", 15, colors.subtle);
        copy.addView(detail, ui.gap(5, 0));
        card.addView(copy, wide ? new LayoutParams(-1, -2) : ui.flex());
        instructions.addView(card, new FrameLayout.LayoutParams(-1, -2));

        LinearLayout pane = wide ? ui.column() : this;
        if (wide) {
            addView(finder, new LayoutParams(0, -1, 1));
            addView(pane, new LayoutParams(ui.dp(Math.min(340, config.screenWidthDp*2/5)), -1));
        }
        pane.addView(header);
        if (!wide) addView(finder, new LayoutParams(-1, 0, 1));
        LayoutParams lp = new LayoutParams(-1, -2);
        lp.setMargins(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
        pane.addView(instructions, lp);
    }

    void cameraReady() {
        setWarning(false);
    }

    // A foreign QR may stay in view for hundreds of frames. Announce it only once.
    void noMatch(boolean otherCode) {
        if (!otherCode && !warning) return;
        long now = SystemClock.elapsedRealtime();
        if (otherCode) lastWrongCode = now;
        boolean show = otherCode || now - lastWrongCode < WARNING_MS;
        if (warning != show) setWarning(show);
    }

    private void setWarning(boolean show) {
        warning = show;
        guide.setTone(show ? colors.alert : accent.selected);
        prompt.setTextColor(show ? colors.alert : colors.ink);
        prompt.setText(show ? "Unrecognized QR code" : "Center the QR code");
        symbol.setImageDrawable(show ? new FieldIcon(FieldIcon.ALERT, colors.alert) : new ToolbarIcon(true, accent.foreground));
    }

    /** A light veil outside the frame leaves the code itself completely unobstructed. */
    private static final class Guide extends View {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path shade = new Path(), corner = new Path();
        private final RectF frame = new RectF();
        private final FieldUi ui;
        private float radius;
        private int tone, outline;

        Guide(Context context, FieldUi ui, int tone) {
            super(context);
            this.ui = ui;
            setTone(tone);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            ink.setStrokeCap(Paint.Cap.ROUND);
        }

        void setTone(int color) {
            // Preserve the exact chosen RGB. Give it a contrasting edge against any camera image.
            tone = color;
            outline = AccentPalette.contrast(color, Color.WHITE) >= 3 ? Color.WHITE : 0xff142235;
            invalidate();
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            float size = Math.min(ui.dp(420), Math.min(w, h) * .79f);
            radius = Math.min(ui.dp(22), size * .08f);
            frame.set((w-size)/2, (h-size)/2, (w+size)/2, (h+size)/2);
            shade.rewind();
            shade.setFillType(Path.FillType.EVEN_ODD);
            shade.addRect(0, 0, w, h, Path.Direction.CW);
            shade.addRoundRect(frame, radius, radius, Path.Direction.CW);
            float x = frame.left, y = frame.top, arm = size * .16f;
            corner.rewind();
            corner.moveTo(x, y + arm);
            corner.lineTo(x, y + radius);
            corner.arcTo(x, y, x + 2*radius, y + 2*radius, 180, 90, false);
            corner.lineTo(x + arm, y);
        }

        @Override protected void onDraw(Canvas canvas) {
            ink.setStyle(Paint.Style.FILL);
            ink.setColor((ui.colors.surface & 0xffffff) | 0x2b000000);
            canvas.drawPath(shade, ink);
            ink.setStyle(Paint.Style.STROKE);
            ink.setColor((tone & 0x00ffffff) | 0x80000000);
            ink.setStrokeWidth(ui.dp(1));
            canvas.drawRoundRect(frame, radius, radius, ink);
            canvas.save();
            for (int n = 0; n < 4; n++) {
                ink.setColor(outline);
                ink.setStrokeWidth(ui.dp(8));
                canvas.drawPath(corner, ink);
                ink.setColor(tone);
                ink.setStrokeWidth(ui.dp(4));
                canvas.drawPath(corner, ink);
                canvas.rotate(90, frame.centerX(), frame.centerY());
            }
            canvas.restore();
        }
    }
}
