package dev.wang.sticki.view;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import dev.wang.sticki.R;

import java.util.Random;

public class StickyNoteStackView extends View {

    private final Paint noteFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ambientShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint contactShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stackShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paperHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paperShadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paperTexturePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paperFiberPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF noteRect = new RectF();
    private final RectF visualBounds = new RectF();
    private final Path notePath = new Path();
    private final Path stackShadowPath = new Path();
    private final Random random = new Random();

    private String topNoteText = "";
    private int stackCount = 5;
    private boolean contentBlurred = false;

    private LayerConfig[] layerConfigs = new LayerConfig[0];

    private final float noteWidth;
    private final float noteHeight;
    private final float noteCornerRadius;
    private final float notePadding;
    private final float ambientShadowRadius;
    private final float contactShadowRadius;
    private final float stackShadowRadius;
    private final float extraCanvasPadding;
    private final float rotationVisualPadding;
    private final float textInsetHorizontal;
    private final float textInsetTop;

    private final int noteStartColor;
    private final int noteEndColor;
    private final int noteTextColor;
    private final int paperHighlightColor;

    public StickyNoteStackView(Context context) {
        this(context, null);
    }

    public StickyNoteStackView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public StickyNoteStackView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);

        noteWidth = dpToPx(422);
        noteHeight = dpToPx(452);
        noteCornerRadius = dpToPx(5);
        notePadding = dpToPx(24);
        ambientShadowRadius = dpToPx(28);
        contactShadowRadius = dpToPx(11);
        stackShadowRadius = dpToPx(30);
        extraCanvasPadding = dpToPx(10);
        rotationVisualPadding = dpToPx(15);
        textInsetHorizontal = dpToPx(29);
        textInsetTop = dpToPx(30);

        noteStartColor = ContextCompat.getColor(context, R.color.note_start);
        noteEndColor = ContextCompat.getColor(context, R.color.note_end);
        noteTextColor = ContextCompat.getColor(context, R.color.note_body);
        paperHighlightColor = ColorUtils.setAlphaComponent(Color.WHITE, 82);

        textPaint.setColor(noteTextColor);
        textPaint.setTextSize(spToPx(24f));
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        textPaint.setSubpixelText(true);
        textPaint.setLinearText(true);
        textPaint.setLetterSpacing(-0.01f);

        ambientShadowPaint.setStyle(Paint.Style.FILL);
        ambientShadowPaint.setColor(ColorUtils.setAlphaComponent(Color.WHITE, 14));

        contactShadowPaint.setStyle(Paint.Style.FILL);
        contactShadowPaint.setColor(ColorUtils.setAlphaComponent(Color.WHITE, 6));
        stackShadowPaint.setStyle(Paint.Style.FILL);
        stackShadowPaint.setColor(ColorUtils.setAlphaComponent(Color.BLACK, 10));
        paperTexturePaint.setStyle(Paint.Style.FILL);
        paperFiberPaint.setStyle(Paint.Style.STROKE);
        paperFiberPaint.setStrokeCap(Paint.Cap.ROUND);

        if (attrs != null) {
            TypedArray typedArray = context.obtainStyledAttributes(attrs, R.styleable.StickyNoteStackView);
            topNoteText = typedArray.getString(R.styleable.StickyNoteStackView_topNoteText);
            stackCount = Math.max(1, typedArray.getInt(R.styleable.StickyNoteStackView_stackCount, stackCount));
            typedArray.recycle();
        }

        if (topNoteText == null) {
            topNoteText = "";
        }

        regenerateLayerConfigs();
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    public void setTopNoteText(String text) {
        topNoteText = text == null ? "" : text;
        invalidate();
    }

    public String getTopNoteText() {
        return topNoteText;
    }

    public void setStackCount(int count) {
        stackCount = Math.max(1, count);
        regenerateLayerConfigs();
        requestLayout();
        invalidate();
    }

    public int getStackCount() {
        return stackCount;
    }

    public void setContentBlurred(boolean blurred) {
        if (contentBlurred == blurred) {
            return;
        }
        contentBlurred = blurred;
        invalidate();
    }

    public boolean isContentBlurred() {
        return contentBlurred;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        calculateVisualBounds();

        int desiredWidth = Math.round(getPaddingLeft() + getPaddingRight()
                + visualBounds.width() + extraCanvasPadding * 2);
        int desiredHeight = Math.round(getPaddingTop() + getPaddingBottom()
                + visualBounds.height() + extraCanvasPadding * 2);

        setMeasuredDimension(resolveSize(desiredWidth, widthMeasureSpec),
                resolveSize(desiredHeight, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        calculateVisualBounds();

        float availableWidth = getWidth() - getPaddingLeft() - getPaddingRight();
        float availableHeight = getHeight() - getPaddingTop() - getPaddingBottom();
        float contentWidth = visualBounds.width();
        float contentHeight = visualBounds.height();
        float fitScale = Math.min(
                1f,
                Math.min(
                        availableWidth / Math.max(1f, contentWidth),
                        availableHeight / Math.max(1f, contentHeight)
                )
        );
        float scaledVisualWidth = visualBounds.width() * fitScale;
        float scaledVisualHeight = visualBounds.height() * fitScale;
        float baseLeft = getPaddingLeft() + Math.max(0f, (availableWidth - scaledVisualWidth) * 0.5f)
                - visualBounds.left * fitScale;
        float baseTop = getPaddingTop() + Math.max(0f, (availableHeight - scaledVisualHeight) * 0.5f)
                - visualBounds.top * fitScale;

        canvas.save();
        canvas.translate(baseLeft, baseTop);
        canvas.scale(fitScale, fitScale);

        drawStackBaseShadow(canvas, 0f, 0f);

        for (int depth = layerConfigs.length - 1; depth >= 0; depth--) {
            LayerConfig config = layerConfigs[depth];
            float left = config.offsetX;
            float top = config.offsetY;
            noteRect.set(left, top, left + noteWidth, top + noteHeight);

            canvas.save();
            canvas.rotate(config.rotation, noteRect.centerX(), noteRect.centerY());
            canvas.scale(config.scale, config.scale, noteRect.centerX(), noteRect.centerY());
            drawSingleNote(canvas, config);
            canvas.restore();
        }
        canvas.restore();

        if (layerConfigs.length > 0) {
            drawTopTextOverlay(canvas, layerConfigs[0], baseLeft, baseTop, fitScale);
        }
    }

    private void calculateVisualBounds() {
        float minLeft = Float.MAX_VALUE;
        float minTop = Float.MAX_VALUE;
        float maxRight = -Float.MAX_VALUE;
        float maxBottom = -Float.MAX_VALUE;

        for (LayerConfig config : layerConfigs) {
            float centerX = config.offsetX + noteWidth * 0.5f;
            float centerY = config.offsetY + noteHeight * 0.5f;
            float scaledHalfWidth = noteWidth * config.scale * 0.5f + rotationVisualPadding;
            float scaledHalfHeight = noteHeight * config.scale * 0.5f + rotationVisualPadding;
            double angle = Math.toRadians(config.rotation);
            float cosine = (float) Math.abs(Math.cos(angle));
            float sine = (float) Math.abs(Math.sin(angle));
            float rotatedHalfWidth = cosine * scaledHalfWidth + sine * scaledHalfHeight;
            float rotatedHalfHeight = sine * scaledHalfWidth + cosine * scaledHalfHeight;

            float shadowLeftInset = Math.min(
                    config.ambientShadowDx - config.ambientShadowRadius,
                    config.contactShadowDx - config.contactShadowRadius
            );
            float shadowTopInset = Math.min(
                    config.ambientShadowDy - config.ambientShadowRadius,
                    config.contactShadowDy - config.contactShadowRadius
            );
            float shadowRightInset = Math.max(
                    config.ambientShadowDx + config.ambientShadowRadius,
                    config.contactShadowDx + config.contactShadowRadius
            );
            float shadowBottomInset = Math.max(
                    config.ambientShadowDy + config.ambientShadowRadius,
                    config.contactShadowDy + config.contactShadowRadius
            );

            float left = centerX - rotatedHalfWidth + shadowLeftInset;
            float top = centerY - rotatedHalfHeight + shadowTopInset;
            float right = centerX + rotatedHalfWidth + shadowRightInset;
            float bottom = centerY + rotatedHalfHeight + shadowBottomInset;

            minLeft = Math.min(minLeft, left);
            minTop = Math.min(minTop, top);
            maxRight = Math.max(maxRight, right);
            maxBottom = Math.max(maxBottom, bottom);
        }

        float shadowLeft = noteWidth * 0.06f - stackShadowRadius;
        float shadowTop = noteHeight * 0.83f - stackShadowRadius * 0.55f;
        float shadowRight = noteWidth * 0.92f + dpToPx(7) + stackShadowRadius;
        float shadowBottom = noteHeight + dpToPx(16) + dpToPx(10) + stackShadowRadius;

        minLeft = Math.min(minLeft, shadowLeft);
        minTop = Math.min(minTop, shadowTop);
        maxRight = Math.max(maxRight, shadowRight);
        maxBottom = Math.max(maxBottom, shadowBottom);

        if (minLeft == Float.MAX_VALUE) {
            visualBounds.set(0f, 0f, noteWidth, noteHeight);
        } else {
            visualBounds.set(minLeft, minTop, maxRight, maxBottom);
        }
    }

    private void drawSingleNote(Canvas canvas, LayerConfig config) {
        int startColor = ColorUtils.blendARGB(noteStartColor, Color.parseColor("#FFFDF2"), config.lightenAmount);
        int endColor = ColorUtils.blendARGB(noteEndColor, Color.parseColor("#FFF7DD"), config.lightenAmount);
        Path path = buildNotePath(config);

        ambientShadowPaint.setShadowLayer(
                config.ambientShadowRadius,
                config.ambientShadowDx,
                config.ambientShadowDy,
                config.ambientShadowColor
        );
        canvas.drawPath(path, ambientShadowPaint);

        contactShadowPaint.setShadowLayer(
                config.contactShadowRadius,
                config.contactShadowDx,
                config.contactShadowDy,
                config.contactShadowColor
        );
        canvas.drawPath(path, contactShadowPaint);

        LinearGradient shader = new LinearGradient(
                noteRect.left, noteRect.top, noteRect.right, noteRect.bottom,
                startColor, endColor, Shader.TileMode.CLAMP
        );

        noteFillPaint.setShader(shader);
        noteFillPaint.setStyle(Paint.Style.FILL);
        canvas.drawPath(path, noteFillPaint);
        drawPaperHighlight(canvas, path, startColor);
        drawPaperShade(canvas, path);
        drawPaperTexture(canvas, path, config);
    }

    private void drawStackBaseShadow(Canvas canvas, float baseLeft, float baseTop) {
        float left = baseLeft + noteWidth * 0.06f;
        float top = baseTop + noteHeight * 0.83f;
        float right = baseLeft + noteWidth * 0.92f;
        float bottom = baseTop + noteHeight + dpToPx(16);
        float corner = dpToPx(18);

        stackShadowPath.reset();
        stackShadowPath.moveTo(left + corner, top + dpToPx(3));
        stackShadowPath.cubicTo(
                left + noteWidth * 0.24f,
                top - dpToPx(2),
                left + noteWidth * 0.62f,
                top - dpToPx(1),
                right - corner,
                top + dpToPx(2)
        );
        stackShadowPath.quadTo(right + dpToPx(4), top + dpToPx(8), right - dpToPx(2), bottom - corner);
        stackShadowPath.cubicTo(
                right - noteWidth * 0.14f,
                bottom + dpToPx(5),
                left + noteWidth * 0.28f,
                bottom + dpToPx(4),
                left + corner,
                bottom - dpToPx(1)
        );
        stackShadowPath.quadTo(left - dpToPx(2), bottom - dpToPx(7), left + dpToPx(1), top + corner);
        stackShadowPath.close();

        stackShadowPaint.setShadowLayer(
                stackShadowRadius,
                dpToPx(7),
                dpToPx(10),
                Color.argb(20, 72, 54, 18)
        );
        canvas.drawPath(stackShadowPath, stackShadowPaint);
    }

    private Path buildNotePath(LayerConfig config) {
        float left = noteRect.left + config.leftInset;
        float top = noteRect.top + config.topInset;
        float right = noteRect.right - config.rightInset;
        float bottom = noteRect.bottom - config.bottomInset;
        float width = right - left;
        float height = bottom - top;
        float corner = noteCornerRadius;

        notePath.reset();
        notePath.moveTo(left + corner, top);
        notePath.cubicTo(
                left + width * 0.34f,
                top + config.topMidJitter,
                left + width * 0.66f,
                top - config.topMidJitter * 0.5f,
                right - corner,
                top + config.topMidJitter * 0.15f
        );
        notePath.quadTo(right, top, right, top + corner);
        notePath.cubicTo(
                right + config.rightMidJitter * 0.08f,
                top + height * 0.34f,
                right - config.rightMidJitter * 0.15f,
                top + height * 0.7f,
                right - config.rightMidJitter * 0.05f,
                bottom - corner
        );
        notePath.quadTo(right, bottom, right - corner, bottom);
        notePath.cubicTo(
                left + width * 0.68f,
                bottom + config.bottomMidJitter * 0.16f,
                left + width * 0.32f,
                bottom - config.bottomMidJitter * 0.28f,
                left + corner,
                bottom + config.bottomMidJitter * 0.08f
        );
        notePath.quadTo(left, bottom, left, bottom - corner);
        notePath.cubicTo(
                left + config.leftMidJitter * 0.12f,
                top + height * 0.68f,
                left - config.leftMidJitter * 0.08f,
                top + height * 0.26f,
                left + corner,
                top
        );
        notePath.close();
        return notePath;
    }

    private void drawPaperHighlight(Canvas canvas, Path path, int baseColor) {
        LinearGradient highlightShader = new LinearGradient(
                noteRect.left,
                noteRect.top,
                noteRect.left + noteRect.width() * 0.72f,
                noteRect.top + noteRect.height() * 0.88f,
                ColorUtils.setAlphaComponent(paperHighlightColor, 112),
                ColorUtils.setAlphaComponent(baseColor, 0),
                Shader.TileMode.CLAMP
        );
        paperHighlightPaint.setShader(highlightShader);
        canvas.drawPath(path, paperHighlightPaint);
    }

    private void drawPaperShade(Canvas canvas, Path path) {
        LinearGradient shadeShader = new LinearGradient(
                noteRect.left + noteRect.width() * 0.62f,
                noteRect.top + noteRect.height() * 0.42f,
                noteRect.right,
                noteRect.bottom,
                Color.TRANSPARENT,
                ColorUtils.setAlphaComponent(Color.parseColor("#B99C4E"), 16),
                Shader.TileMode.CLAMP
        );
        paperShadePaint.setShader(shadeShader);
        canvas.drawPath(path, paperShadePaint);
    }

    private void drawPaperTexture(Canvas canvas, Path path, LayerConfig config) {
        canvas.save();
        canvas.clipPath(path);

        Random textureRandom = new Random(config.textureSeed);
        float inset = dpToPx(10);
        float left = noteRect.left + inset;
        float top = noteRect.top + inset;
        float right = noteRect.right - inset;
        float bottom = noteRect.bottom - inset;

        for (int i = 0; i < 8; i++) {
            float x = left + textureRandom.nextFloat() * Math.max(1f, right - left);
            float y = top + textureRandom.nextFloat() * Math.max(1f, bottom - top);
            float radius = dpToPx(0.4f) + textureRandom.nextFloat() * dpToPx(0.45f);
            int alpha = 3 + textureRandom.nextInt(5);
            int color = textureRandom.nextBoolean()
                    ? ColorUtils.setAlphaComponent(Color.WHITE, alpha + 3)
                    : ColorUtils.setAlphaComponent(Color.parseColor("#D8BD71"), alpha);
            paperTexturePaint.setColor(color);
            canvas.drawCircle(x, y, radius, paperTexturePaint);
        }

        for (int i = 0; i < 4; i++) {
            float startX = left + textureRandom.nextFloat() * Math.max(1f, right - left);
            float startY = top + textureRandom.nextFloat() * Math.max(1f, bottom - top);
            float length = dpToPx(4) + textureRandom.nextFloat() * dpToPx(5);
            float angle = (float) Math.toRadians(textureRandom.nextInt(180));
            float endX = startX + (float) Math.cos(angle) * length;
            float endY = startY + (float) Math.sin(angle) * length;

            paperFiberPaint.setStrokeWidth(dpToPx(0.4f) + textureRandom.nextFloat() * dpToPx(0.2f));
            paperFiberPaint.setColor(ColorUtils.setAlphaComponent(Color.WHITE, 5 + textureRandom.nextInt(6)));
            canvas.drawLine(startX, startY, endX, endY, paperFiberPaint);
        }

        canvas.restore();
    }

    private void drawTopTextOverlay(Canvas canvas, LayerConfig config, float baseLeft, float baseTop, float fitScale) {
        float noteScale = fitScale * config.scale;
        float centerX = baseLeft + (config.offsetX + noteWidth * 0.5f) * fitScale;
        float centerY = baseTop + (config.offsetY + noteHeight * 0.5f) * fitScale;
        float scaledWidth = noteWidth * noteScale;
        float scaledHeight = noteHeight * noteScale;
        float noteLeft = centerX - scaledWidth * 0.5f;
        float noteTop = centerY - scaledHeight * 0.5f;
        float insetHorizontal = textInsetHorizontal * noteScale;
        float insetTop = textInsetTop * noteScale;

        int availableWidth = Math.round(Math.min(
                scaledWidth - notePadding * 2f * noteScale,
                scaledWidth - insetHorizontal * 2f
        ));
        if (availableWidth <= 0) {
            return;
        }

        CharSequence content = TextUtils.isEmpty(topNoteText)
                ? getResources().getString(R.string.sticky_placeholder_text)
                : topNoteText;

        TextPaint renderPaint = new TextPaint(textPaint);
        renderPaint.setTextSize(textPaint.getTextSize() * noteScale);
        if (contentBlurred) {
            renderPaint.setColor(ColorUtils.setAlphaComponent(noteTextColor, 170));
            renderPaint.setMaskFilter(new BlurMaskFilter(dpToPx(6.5f) * noteScale, BlurMaskFilter.Blur.NORMAL));
        }

        StaticLayout textLayout = StaticLayout.Builder
                .obtain(content, 0, content.length(), renderPaint, availableWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(dpToPx(5) * noteScale, 1.06f)
//                .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setMaxLines(5)
                .build();

        canvas.save();
        canvas.rotate(config.rotation * 0.92f, centerX, centerY);
        canvas.translate(noteLeft + insetHorizontal, noteTop + insetTop);
        textLayout.draw(canvas);
        canvas.restore();
    }

    private void regenerateLayerConfigs() {
        layerConfigs = new LayerConfig[stackCount];
        for (int i = 0; i < stackCount; i++) {
            float depthRatio = stackCount == 1 ? 0f : (float) i / (float) (stackCount - 1);
            LayerConfig config = new LayerConfig();

            float horizontalSpread = dpToPx(3) + depthRatio * dpToPx(10);
            float verticalSpread = dpToPx(10) + depthRatio * dpToPx(28);

            config.offsetX = randomRange(-horizontalSpread, horizontalSpread);
            config.offsetY = randomRange(-verticalSpread * 0.14f, verticalSpread) + depthRatio * dpToPx(17);

            if (i == 0) {
                config.offsetX *= 0.15f;
                config.offsetY *= 0.1f;
            }

            config.rotation = randomRange(-1f, 1f) + depthRatio * randomRange(-5.2f, 5.2f);
            config.scale = 1f - depthRatio * 0.038f + randomRange(-0.008f, 0.006f);
            config.lightenAmount = 0.04f + depthRatio * 0.14f + randomRange(0f, 0.03f);
            config.leftInset = randomRange(0f, dpToPx(1.4f));
            config.topInset = randomRange(0f, dpToPx(1.2f));
            config.rightInset = randomRange(0f, dpToPx(1.6f));
            config.bottomInset = randomRange(0f, dpToPx(1.8f));
            config.topMidJitter = randomRange(-dpToPx(0.8f), dpToPx(1.2f));
            config.rightMidJitter = randomRange(-dpToPx(0.8f), dpToPx(1.4f));
            config.bottomMidJitter = randomRange(-dpToPx(1.1f), dpToPx(1.8f));
            config.leftMidJitter = randomRange(-dpToPx(0.8f), dpToPx(1.2f));
            config.textureSeed = random.nextLong();

            config.ambientShadowDx = dpToPx(2.4f) + depthRatio * dpToPx(1.2f);
            config.ambientShadowDy = dpToPx(8) + depthRatio * dpToPx(8);
            config.ambientShadowRadius = contactShadowRadius + depthRatio * (ambientShadowRadius - contactShadowRadius);
            int ambientAlpha = Math.round(10 + (1f - depthRatio) * 12);
            config.ambientShadowColor = Color.argb(ambientAlpha, 82, 64, 18);

            config.contactShadowDx = dpToPx(1.1f) + depthRatio * dpToPx(0.6f);
            config.contactShadowDy = dpToPx(4) + depthRatio * dpToPx(3);
            config.contactShadowRadius = contactShadowRadius + depthRatio * dpToPx(1.8f);
            int contactAlpha = Math.round(12 + (1f - depthRatio) * 14);
            config.contactShadowColor = Color.argb(contactAlpha, 56, 42, 12);

            layerConfigs[i] = config;
        }
    }

    private float randomRange(float min, float max) {
        return min + random.nextFloat() * (max - min);
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private float dpToPx(float dp) {
        return dp * getResources().getDisplayMetrics().density;
    }

    private float spToPx(float sp) {
        return sp * getResources().getDisplayMetrics().scaledDensity;
    }

    private static class LayerConfig {
        float offsetX;
        float offsetY;
        float rotation;
        float scale;
        float lightenAmount;
        float leftInset;
        float topInset;
        float rightInset;
        float bottomInset;
        float topMidJitter;
        float rightMidJitter;
        float bottomMidJitter;
        float leftMidJitter;
        long textureSeed;
        float ambientShadowDx;
        float ambientShadowDy;
        float ambientShadowRadius;
        int ambientShadowColor;
        float contactShadowDx;
        float contactShadowDy;
        float contactShadowRadius;
        int contactShadowColor;
    }
}
