package app.hack.eightballpool;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

/**
 * Manual, live shot-planning overlay.
 *
 * The center of the canvas is the manually aligned cue-ball position.
 * Drag the aiming handle to set direction and drag the power bar to
 * change the predicted travel distance. This is a geometric estimate,
 * not game-state reading or automated input.
 */
public class Normal extends View {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trajectory = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stopPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sliderTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sliderFill = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float aimX, aimY;
    private float power = 0.55f;
    private float downX, downY;
    private boolean draggingPower;
    private boolean draggingAim;
    private final float handleRadius = 48f;
    private final float cueRadius = 13f;

    public Normal(Context context) { super(context); init(); }
    public Normal(Context context, AttributeSet attrs) { super(context, attrs); init(); }
    public Normal(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); init(); }

    private void init() {
        line.setColor(Color.WHITE);
        line.setStrokeWidth(4f);
        line.setStyle(Paint.Style.STROKE);
        shadow.setColor(Color.WHITE);
        shadow.setAlpha(70);
        shadow.setStrokeWidth(22f);
        shadow.setStrokeCap(Paint.Cap.ROUND);
        handle.setColor(Color.rgb(255, 190, 45));
        handle.setStyle(Paint.Style.STROKE);
        handle.setStrokeWidth(5f);
        trajectory.setColor(Color.rgb(50, 220, 170));
        trajectory.setStrokeWidth(6f);
        trajectory.setStyle(Paint.Style.STROKE);
        trajectory.setStrokeCap(Paint.Cap.ROUND);
        stopPaint.setColor(Color.rgb(50, 220, 170));
        stopPaint.setStyle(Paint.Style.STROKE);
        stopPaint.setStrokeWidth(5f);
        text.setColor(Color.WHITE);
        text.setTextSize(27f);
        text.setFakeBoldText(true);
        sliderTrack.setColor(Color.argb(150, 255, 255, 255));
        sliderTrack.setStrokeWidth(12f);
        sliderTrack.setStrokeCap(Paint.Cap.ROUND);
        sliderFill.setColor(Color.rgb(255, 190, 45));
        sliderFill.setStrokeWidth(12f);
        sliderFill.setStrokeCap(Paint.Cap.ROUND);
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        float sliderY = getHeight() - 42f;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = x; downY = y;
                draggingPower = y >= getHeight() - 105f;
                draggingAim = !draggingPower;
                if (draggingPower) updatePower(x);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (draggingPower) updatePower(x);
                else if (draggingAim) {
                    aimX = clamp(x, 12f, getWidth() - 12f);
                    aimY = clamp(y, 12f, getHeight() - 115f);
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                draggingPower = false;
                draggingAim = false;
                performClick();
                return true;
        }
        return true;
    }

    private void updatePower(float x) {
        float left = getWidth() * 0.12f;
        float right = getWidth() * 0.88f;
        power = clamp((x - left) / (right - left), 0.05f, 1f);
        invalidate();
    }

    private float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        // Cue-ball alignment point is the center of the drawing area.
        float sx = w * 0.5f;
        float sy = (h - 105f) * 0.5f;
        if ((aimX == 0f && aimY == 0f) || (Math.abs(aimX - w * 0.5f) < 1f && Math.abs(aimY - h * 0.5f) < 1f)) {
            aimX = w * 0.72f;
            aimY = sy;
        }
        float dx = aimX - sx;
        float dy = aimY - sy;
        float len = (float)Math.hypot(dx, dy);
        if (len < 1f) len = 1f;
        float ux = dx / len, uy = dy / len;

        // Direction guide and draggable aiming handle.
        canvas.drawLine(sx, sy, aimX, aimY, shadow);
        canvas.drawLine(sx, sy, aimX, aimY, line);
        canvas.drawCircle(aimX, aimY, handleRadius, handle);
        canvas.drawCircle(sx, sy, cueRadius, line);
        canvas.drawCircle(sx, sy, cueRadius + 5f, shadow);

        // Lightweight friction + rail-bounce estimate; recalculated on every drag.
        float speed = 180f + power * Math.min(w, h) * 1.55f;
        float px = sx, py = sy;
        float vx = ux * speed, vy = uy * speed;
        float minX = 14f, maxX = w - 14f;
        float minY = 14f, maxY = h - 112f;
        float friction = 0.992f;
        android.graphics.Path path = new android.graphics.Path();
        path.moveTo(px, py);
        for (int i = 0; i < 420; i++) {
            px += vx * 0.025f;
            py += vy * 0.025f;
            if (px < minX || px > maxX) { vx = -vx; px = clamp(px, minX, maxX); }
            if (py < minY || py > maxY) { vy = -vy; py = clamp(py, minY, maxY); }
            vx *= friction;
            vy *= friction;
            path.lineTo(px, py);
            if ((float)Math.hypot(vx, vy) < 9f) break;
        }
        canvas.drawPath(path, trajectory);
        canvas.drawCircle(px, py, 19f, stopPaint);
        canvas.drawCircle(px, py, 5f, stopPaint);
        canvas.drawText("Várható megállás", Math.min(px + 22f, w - 250f), Math.max(28f, py - 18f), text);

        // Live power control.
        float left = w * 0.12f, right = w * 0.88f, sliderY = h - 42f;
        canvas.drawLine(left, sliderY, right, sliderY, sliderTrack);
        canvas.drawLine(left, sliderY, left + (right - left) * power, sliderY, sliderFill);
        canvas.drawCircle(left + (right - left) * power, sliderY, 17f, handle);
        canvas.drawText("ERŐ " + Math.round(power * 100f) + "%", left, h - 70f, text);
    }

    public void setPositionCircle(float x, float y) {
        aimX = x;
        aimY = y;
        invalidate();
    }
}
