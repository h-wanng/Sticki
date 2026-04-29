package dev.wang.sticki.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import java.util.Random;

import dev.wang.sticki.R;

public class StickerLabPaperLayout extends LinearLayout {

    private final Paint paperPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ambientShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgeShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cornerShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint topGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint leftGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bottomTonePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path paperPath = new Path();
    private final Path shadowPath = new Path();
    private final Path bottomEdgePath = new Path();
    private final Path cornerShadowPath = new Path();

    private final float cornerRadius;
    private final float ambientShadowBlur;
    private final float edgeShadowBlur;
    private final float topInset;
    private final float sideInset;
    private final float maxEdgeLift;
    private final float maxCenterDepth;

    private final int noteStartColor;
    private final int noteEndColor;

    private boolean curlOnRight;
    private float curlHeight;
    private float curlReach;
    private float oppositeLift;

    public StickerLabPaperLayout(Context context) {
        this(context, null);
    }

    public StickerLabPaperLayout(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public StickerLabPaperLayout(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setWillNotDraw(false);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        setClipChildren(false);
        setClipToPadding(false);

        cornerRadius = dpToPx(5f);
        ambientShadowBlur = dpToPx(12f);
        edgeShadowBlur = dpToPx(5f);
        topInset = dpToPx(10f);
        sideInset = dpToPx(2f);
        maxEdgeLift = dpToPx(1.8f);
        maxCenterDepth = dpToPx(0.85f);

        noteStartColor = ContextCompat.getColor(context, R.color.note_start);
        noteEndColor = ContextCompat.getColor(context, R.color.note_end);

        ambientShadowPaint.setStyle(Paint.Style.FILL);
        ambientShadowPaint.setColor(ColorUtils.setAlphaComponent(Color.BLACK, 7));
        ambientShadowPaint.setShadowLayer(ambientShadowBlur, 0f, dpToPx(3f),
                ColorUtils.setAlphaComponent(Color.BLACK, 10));

        edgeShadowPaint.setStyle(Paint.Style.STROKE);
        edgeShadowPaint.setStrokeWidth(dpToPx(0.9f));
        edgeShadowPaint.setColor(ColorUtils.setAlphaComponent(Color.BLACK, 5));
        edgeShadowPaint.setShadowLayer(edgeShadowBlur, 0f, dpToPx(0.8f),
                ColorUtils.setAlphaComponent(Color.BLACK, 7));

        cornerShadowPaint.setStyle(Paint.Style.FILL);
        cornerShadowPaint.setColor(ColorUtils.setAlphaComponent(Color.BLACK, 6));
        cornerShadowPaint.setShadowLayer(dpToPx(5.5f), 0f, dpToPx(1.2f),
                ColorUtils.setAlphaComponent(Color.BLACK, 7));

        topGlowPaint.setStyle(Paint.Style.FILL);
        leftGlowPaint.setStyle(Paint.Style.FILL);
        bottomTonePaint.setStyle(Paint.Style.FILL);

        regeneratePaperEdge();
    }

    private void regeneratePaperEdge() {
        Random random = new Random(System.nanoTime() ^ System.identityHashCode(this));
        curlOnRight = random.nextBoolean();
        curlHeight = dpToPx(0.45f) + random.nextFloat() * maxEdgeLift;
        curlReach = dpToPx(34f) + random.nextFloat() * dpToPx(18f);
        oppositeLift = dpToPx(0.05f) + random.nextFloat() * dpToPx(0.35f);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        updatePaperGeometry();

        canvas.drawPath(shadowPath, ambientShadowPaint);
        canvas.drawPath(paperPath, paperPaint);

        canvas.save();
        canvas.clipPath(paperPath);
        canvas.drawRect(0f, 0f, getWidth(), topInset * 5.2f, topGlowPaint);
        canvas.drawRect(0f, 0f, topInset * 3.6f, getHeight(), leftGlowPaint);
        canvas.drawRect(0f, getHeight() - topInset * 4.8f, getWidth(), getHeight(), bottomTonePaint);
        canvas.restore();

        canvas.drawPath(cornerShadowPath, cornerShadowPaint);
        canvas.drawPath(bottomEdgePath, edgeShadowPaint);

        super.onDraw(canvas);
    }

    private void updatePaperGeometry() {
        float left = sideInset;
        float top = sideInset;
        float right = getWidth() - sideInset;
        float bottomBase = getHeight() - dpToPx(8f);

        paperPaint.setShader(new LinearGradient(
                0f,
                top,
                right,
                bottomBase,
                noteStartColor,
                noteEndColor,
                Shader.TileMode.CLAMP
        ));
        topGlowPaint.setShader(new LinearGradient(
                0f,
                top,
                0f,
                top + topInset * 4.8f,
                ColorUtils.setAlphaComponent(Color.WHITE, 56),
                ColorUtils.setAlphaComponent(Color.WHITE, 0),
                Shader.TileMode.CLAMP
        ));
        leftGlowPaint.setShader(new LinearGradient(
                left,
                0f,
                left + topInset * 3.2f,
                0f,
                ColorUtils.setAlphaComponent(Color.WHITE, 26),
                ColorUtils.setAlphaComponent(Color.WHITE, 0),
                Shader.TileMode.CLAMP
        ));
        bottomTonePaint.setShader(new LinearGradient(
                0f,
                bottomBase - topInset * 3.2f,
                0f,
                bottomBase + topInset * 1.4f,
                ColorUtils.setAlphaComponent(Color.parseColor("#A78D4C"), 0),
                ColorUtils.setAlphaComponent(Color.parseColor("#A78D4C"), 18),
                Shader.TileMode.CLAMP
        ));

        float leftY = bottomBase - (curlOnRight ? oppositeLift : curlHeight);
        float rightY = bottomBase - (curlOnRight ? curlHeight : oppositeLift);
        float leftX = left + cornerRadius;
        float rightX = right - cornerRadius;
        float curlStartX = curlOnRight
                ? Math.max(left + getWidth() * 0.72f, right - curlReach)
                : Math.min(right - getWidth() * 0.72f, left + curlReach);
        float flatMidY = bottomBase - dpToPx(0.12f);

        paperPath.reset();
        paperPath.moveTo(left + cornerRadius, top);
        paperPath.lineTo(right - cornerRadius, top);
        paperPath.quadTo(right, top, right, top + cornerRadius);
        paperPath.lineTo(right, rightY - cornerRadius);
        paperPath.quadTo(right, rightY, rightX, rightY);
        if (curlOnRight) {
            paperPath.cubicTo(
                    right - curlReach * 0.18f,
                    rightY + maxCenterDepth * 0.12f,
                    right - curlReach * 0.58f,
                    flatMidY,
                    curlStartX,
                    flatMidY
            );
            paperPath.lineTo(left + cornerRadius, leftY);
        } else {
            paperPath.lineTo(curlStartX, flatMidY);
            paperPath.cubicTo(
                    left + curlReach * 0.58f,
                    flatMidY,
                    left + curlReach * 0.18f,
                    leftY + maxCenterDepth * 0.12f,
                    leftX,
                    leftY
            );
        }
        paperPath.quadTo(left, leftY, left, leftY - cornerRadius);
        paperPath.lineTo(left, top + cornerRadius);
        paperPath.quadTo(left, top, left + cornerRadius, top);
        paperPath.close();

        shadowPath.reset();
        shadowPath.addPath(paperPath);
        shadowPath.offset(0f, dpToPx(1.5f));

        bottomEdgePath.reset();
        if (curlOnRight) {
            bottomEdgePath.moveTo(curlStartX + dpToPx(2f), flatMidY + dpToPx(0.45f));
            bottomEdgePath.cubicTo(
                    right - curlReach * 0.52f,
                    flatMidY + dpToPx(0.42f),
                    right - curlReach * 0.16f,
                    rightY + dpToPx(0.6f),
                    rightX - dpToPx(0.7f),
                    rightY + dpToPx(0.55f)
            );
        } else {
            bottomEdgePath.moveTo(leftX + dpToPx(0.7f), leftY + dpToPx(0.55f));
            bottomEdgePath.cubicTo(
                    left + curlReach * 0.16f,
                    leftY + dpToPx(0.6f),
                    left + curlReach * 0.52f,
                    flatMidY + dpToPx(0.42f),
                    curlStartX - dpToPx(2f),
                    flatMidY + dpToPx(0.45f)
            );
        }

        cornerShadowPath.reset();
        if (curlOnRight) {
            cornerShadowPaint.setShader(new LinearGradient(
                    right,
                    flatMidY,
                    curlStartX + dpToPx(4f),
                    rightY + dpToPx(1.2f),
                    ColorUtils.setAlphaComponent(Color.BLACK, 16),
                    ColorUtils.setAlphaComponent(Color.BLACK, 0),
                    Shader.TileMode.CLAMP
            ));
            cornerShadowPath.moveTo(curlStartX + dpToPx(8f), flatMidY + dpToPx(0.45f));
            cornerShadowPath.cubicTo(
                    right - curlReach * 0.42f,
                    flatMidY + dpToPx(1.05f),
                    right - curlReach * 0.16f,
                    rightY + dpToPx(1.55f),
                    rightX - dpToPx(1.6f),
                    rightY + dpToPx(1.0f)
            );
            cornerShadowPath.lineTo(rightX - dpToPx(1.6f), rightY + dpToPx(0.35f));
            cornerShadowPath.cubicTo(
                    right - curlReach * 0.2f,
                    rightY + dpToPx(0.35f),
                    right - curlReach * 0.48f,
                    flatMidY + dpToPx(0.28f),
                    curlStartX + dpToPx(7f),
                    flatMidY + dpToPx(0.25f)
            );
        } else {
            cornerShadowPaint.setShader(new LinearGradient(
                    left,
                    flatMidY,
                    curlStartX - dpToPx(4f),
                    leftY + dpToPx(1.2f),
                    ColorUtils.setAlphaComponent(Color.BLACK, 16),
                    ColorUtils.setAlphaComponent(Color.BLACK, 0),
                    Shader.TileMode.CLAMP
            ));
            cornerShadowPath.moveTo(leftX + dpToPx(1.6f), leftY + dpToPx(1.25f));
            cornerShadowPath.cubicTo(
                    left + curlReach * 0.16f,
                    leftY + dpToPx(1.55f),
                    left + curlReach * 0.42f,
                    flatMidY + dpToPx(1.05f),
                    curlStartX - dpToPx(8f),
                    flatMidY + dpToPx(0.45f)
            );
            cornerShadowPath.lineTo(curlStartX - dpToPx(7f), flatMidY + dpToPx(0.25f));
            cornerShadowPath.cubicTo(
                    left + curlReach * 0.48f,
                    flatMidY + dpToPx(0.28f),
                    left + curlReach * 0.2f,
                    leftY + dpToPx(0.35f),
                    leftX + dpToPx(1.6f),
                    leftY + dpToPx(0.35f)
            );
        }
        cornerShadowPath.close();
    }

    private float dpToPx(float dp) {
        return dp * getResources().getDisplayMetrics().density;
    }
}
