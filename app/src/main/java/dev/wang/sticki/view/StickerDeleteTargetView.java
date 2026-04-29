package dev.wang.sticki.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

public class StickerDeleteTargetView extends LinearLayout {

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private RadialGradient normalGradient;
    private RadialGradient selectedGradient;
    private int cachedWidth;
    private int cachedHeight;

    public StickerDeleteTargetView(Context context) {
        this(context, null);
    }

    public StickerDeleteTargetView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public StickerDeleteTargetView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setWillNotDraw(false);
        fillPaint.setStyle(Paint.Style.FILL);
        haloPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(dpToPx(1.2f));
    }

    @Override
    public void setSelected(boolean selected) {
        super.setSelected(selected);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        cachedWidth = w;
        cachedHeight = h;
        float centerX = w * 0.5f;
        float centerY = h * 0.5f;
        float radius = Math.min(w, h) * 0.46f;
        normalGradient = new RadialGradient(
                centerX,
                centerY,
                radius,
                new int[]{
                        Color.argb(150, 221, 66, 58),
                        Color.argb(108, 221, 66, 58),
                        Color.argb(58, 221, 66, 58)
                },
                new float[]{0f, 0.66f, 1f},
                Shader.TileMode.CLAMP
        );
        selectedGradient = new RadialGradient(
                centerX,
                centerY,
                radius,
                new int[]{
                        Color.argb(214, 207, 44, 40),
                        Color.argb(164, 207, 44, 40),
                        Color.argb(74, 207, 44, 40)
                },
                new float[]{0f, 0.68f, 1f},
                Shader.TileMode.CLAMP
        );
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (cachedWidth <= 0 || cachedHeight <= 0) {
            return;
        }
        fillPaint.setShader(isSelected() ? selectedGradient : normalGradient);
        float centerX = cachedWidth * 0.5f;
        float centerY = cachedHeight * 0.5f;
        float radius = Math.min(cachedWidth, cachedHeight) * (isSelected() ? 0.43f : 0.39f);

        haloPaint.setColor(isSelected()
                ? Color.argb(58, 207, 44, 40)
                : Color.argb(34, 221, 66, 58));
        canvas.drawCircle(centerX, centerY, radius + dpToPx(6f), haloPaint);
        canvas.drawCircle(centerX, centerY, radius, fillPaint);

        strokePaint.setColor(isSelected()
                ? Color.argb(142, 255, 226, 221)
                : Color.argb(92, 255, 226, 221));
        canvas.drawCircle(centerX, centerY, radius - dpToPx(0.6f), strokePaint);
        super.onDraw(canvas);
    }

    private float dpToPx(float dp) {
        return dp * getResources().getDisplayMetrics().density;
    }
}
