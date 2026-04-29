package dev.wang.sticki.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import dev.wang.sticki.R;

public class StickerAwareTextPreviewView extends View {

    private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint bodyPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint hintPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint caretPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<RectF> exclusionRects = new ArrayList<>();
    private final List<RectF> selectionRects = new ArrayList<>();
    private final List<Segment> reusableSegments = new ArrayList<>();
    private final List<LayoutFragment> layoutFragments = new ArrayList<>();
    private final List<LineInfo> lineInfos = new ArrayList<>();

    private String textContent = "";
    private String hintText = "";
    private int selectionStart = 0;
    private int selectionEnd = 0;
    private boolean showCaret = false;
    private boolean caretResolved = false;
    private long caretBlinkStart = SystemClock.uptimeMillis();
    private int scrollOffsetY = 0;
    private int contentHeightPx = 0;
    private float caretX = 0f;
    private float caretTop = 0f;
    private float caretBottom = 0f;

    private final float horizontalPadding;
    private final float topPaddingInternal;
    private final float bottomPaddingInternal;
    private final float lineSpacing;
    private final float exclusionInset;

    public StickerAwareTextPreviewView(Context context) {
        this(context, null);
    }

    public StickerAwareTextPreviewView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public StickerAwareTextPreviewView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setWillNotDraw(false);

        horizontalPadding = dpToPx(0f);
        topPaddingInternal = dpToPx(0f);
        bottomPaddingInternal = dpToPx(10f);
        lineSpacing = dpToPx(4f);
        exclusionInset = dpToPx(10f);

        titlePaint.setColor(ContextCompat.getColor(context, R.color.note_body));
        titlePaint.setTextSize(spToPx(21f));
        titlePaint.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        titlePaint.setSubpixelText(true);
        titlePaint.setLinearText(true);

        bodyPaint.set(titlePaint);
        bodyPaint.setTextSize(spToPx(17.5f));
        bodyPaint.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL));

        hintPaint.set(bodyPaint);
        hintPaint.setColor(ColorUtils.setAlphaComponent(ContextCompat.getColor(context, R.color.screen_subtitle), 120));

        caretPaint.setColor(ContextCompat.getColor(context, R.color.note_body));
        caretPaint.setStrokeWidth(dpToPx(1.4f));

        selectionPaint.setColor(ColorUtils.setAlphaComponent(ContextCompat.getColor(context, R.color.note_end), 68));
    }

    public void setTextContent(@Nullable String text) {
        textContent = text == null ? "" : text;
        invalidate();
    }

    public void setHintText(@Nullable String hint) {
        hintText = hint == null ? "" : hint;
        invalidate();
    }

    public void setSelectionState(int start, int end, boolean focused) {
        boolean selectionChanged = selectionStart != start || selectionEnd != end || showCaret != focused;
        selectionStart = Math.max(0, start);
        selectionEnd = Math.max(0, end);
        showCaret = focused;
        if (selectionChanged) {
            caretBlinkStart = SystemClock.uptimeMillis();
        }
        invalidate();
    }

    public void setScrollOffsetY(int scrollOffsetY) {
        this.scrollOffsetY = Math.max(0, scrollOffsetY);
        invalidate();
    }

    public int getContentHeightPx() {
        return contentHeightPx;
    }

    public void setExclusionRects(@Nullable List<RectF> rects) {
        exclusionRects.clear();
        if (rects != null) {
            for (RectF rect : rects) {
                if (rect == null) {
                    continue;
                }
                exclusionRects.add(new RectF(rect));
            }
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        selectionRects.clear();
        layoutFragments.clear();
        lineInfos.clear();
        caretResolved = false;
        caretX = horizontalPadding;
        caretTop = topPaddingInternal;
        caretBottom = topPaddingInternal + getLineHeightPx(titlePaint);

        String renderText = textContent;
        boolean drawHint = false;
        if (TextUtils.isEmpty(renderText)) {
            renderText = hintText;
            drawHint = true;
        }

        canvas.save();
        canvas.clipRect(0f, 0f, getWidth(), getHeight());
        canvas.translate(0f, -scrollOffsetY);
        layoutAndDrawText(canvas, renderText, drawHint);
        if (TextUtils.isEmpty(textContent)) {
            layoutFragments.clear();
            lineInfos.clear();
            lineInfos.add(new LineInfo(
                    topPaddingInternal,
                    topPaddingInternal + getLineHeightPx(bodyPaint),
                    0,
                    0,
                    horizontalPadding,
                    horizontalPadding
            ));
        }
        updateContentHeight();
        resolveCaretPosition();

        for (RectF rect : selectionRects) {
            canvas.drawRoundRect(rect, dpToPx(2f), dpToPx(2f), selectionPaint);
        }

        if (shouldDrawCaret()) {
            canvas.drawLine(caretX, caretTop, caretX, caretBottom, caretPaint);
        }
        if (showCaret && selectionStart == selectionEnd) {
            postInvalidateDelayed(530L);
        }
        canvas.restore();
    }

    private void layoutAndDrawText(Canvas canvas, String source, boolean drawHint) {
        float lineTop = topPaddingInternal;
        int index = 0;
        int sourceLength = source.length();
        float availableRight = getWidth() - horizontalPadding;
        int titleEndExclusive = textContent.indexOf('\n');
        if (titleEndExclusive < 0) {
            titleEndExclusive = textContent.length();
        }

        while (index <= sourceLength) {
            TextPaint linePaint = resolvePaintForIndex(index, drawHint, titleEndExclusive);
            float lineHeight = getLineHeightPx(linePaint);
            if (index == sourceLength) {
                lineInfos.add(new LineInfo(lineTop, lineTop + lineHeight, index, index, horizontalPadding, horizontalPadding));
                break;
            }

            if (source.charAt(index) == '\n') {
                lineInfos.add(new LineInfo(lineTop, lineTop + lineHeight, index, index, horizontalPadding, horizontalPadding));
                lineTop += getLineAdvance(linePaint);
                index++;
                continue;
            }

            List<Segment> segments = computeSegments(lineTop, lineTop + lineHeight, availableRight);
            if (segments.isEmpty()) {
                lineInfos.add(new LineInfo(lineTop, lineTop + lineHeight, index, index, horizontalPadding, horizontalPadding));
                lineTop += getLineAdvance(linePaint);
                continue;
            }

            float baseline = lineTop - linePaint.getFontMetrics().top;
            boolean consumedAnyOnThisLine = false;
            int lineStartOffset = index;
            float lineStartX = horizontalPadding;
            float lineEndX = horizontalPadding;

            for (Segment segment : segments) {
                if (index >= sourceLength || source.charAt(index) == '\n') {
                    break;
                }

                float segmentWidth = segment.endX - segment.startX;
                if (segmentWidth <= dpToPx(8f)) {
                    continue;
                }

                int segmentStartIndex = index;
                int breakIndex = findBreakIndex(source, index, segmentWidth, linePaint);
                if (breakIndex <= index) {
                    continue;
                }

                String part = source.substring(index, breakIndex);
                float drawX = segment.startX;
                if (!consumedAnyOnThisLine) {
                    lineStartX = drawX;
                }
                canvas.drawText(part, drawX, baseline, linePaint);
                layoutFragments.add(new LayoutFragment(
                        segmentStartIndex,
                        breakIndex,
                        drawX,
                        lineTop,
                        lineTop + lineHeight,
                        part,
                        linePaint
                ));

                if (!drawHint) {
                    captureSelection(segmentStartIndex, breakIndex, drawX, lineTop, linePaint);
                }

                lineEndX = drawX + linePaint.measureText(part);
                index = breakIndex;
                consumedAnyOnThisLine = true;

                if (index < sourceLength && source.charAt(index) == '\n') {
                    break;
                }
            }

            if (!consumedAnyOnThisLine) {
                lineInfos.add(new LineInfo(lineTop, lineTop + lineHeight, index, index, horizontalPadding, horizontalPadding));
                lineTop += getLineAdvance(linePaint);
            } else {
                lineInfos.add(new LineInfo(lineTop, lineTop + lineHeight,
                        lineStartOffset, index, lineStartX, lineEndX));
                if (index < sourceLength && source.charAt(index) == '\n') {
                    index++;
                }
                lineTop += getLineAdvance(linePaint);
            }
        }
    }

    private TextPaint resolvePaintForIndex(int index, boolean drawHint, int titleEndExclusive) {
        if (drawHint) {
            return hintPaint;
        }
        if (index < titleEndExclusive) {
            return titlePaint;
        }
        return bodyPaint;
    }

    private int findBreakIndex(String source, int start, float maxWidth, TextPaint paint) {
        int maxCount = paint.breakText(source, start, source.length(), true, maxWidth, null);
        if (maxCount <= 0) {
            return start;
        }

        int tentativeEnd = Math.min(source.length(), start + maxCount);
        int newlineIndex = source.indexOf('\n', start);
        if (newlineIndex >= 0 && newlineIndex < tentativeEnd) {
            tentativeEnd = newlineIndex;
        }
        if (tentativeEnd >= source.length()) {
            return tentativeEnd;
        }

        int lastSpace = -1;
        for (int i = tentativeEnd - 1; i > start; i--) {
            if (Character.isWhitespace(source.charAt(i)) && source.charAt(i) != '\n') {
                lastSpace = i;
                break;
            }
        }
        if (lastSpace > start) {
            return lastSpace + 1;
        }
        return tentativeEnd;
    }

    private List<Segment> computeSegments(float lineTop, float lineBottom, float maxRight) {
        reusableSegments.clear();
        reusableSegments.add(new Segment(horizontalPadding, maxRight));

        float viewportLineTop = lineTop - scrollOffsetY;
        float viewportLineBottom = lineBottom - scrollOffsetY;
        List<RectF> intersecting = new ArrayList<>();
        for (RectF rect : exclusionRects) {
            if (rect.bottom > viewportLineTop && rect.top < viewportLineBottom) {
                intersecting.add(rect);
            }
        }
        if (intersecting.isEmpty()) {
            return reusableSegments;
        }

        Collections.sort(intersecting, Comparator.comparingDouble(rect -> rect.left));
        for (RectF rect : intersecting) {
            float blockLeft = Math.max(horizontalPadding, rect.left - exclusionInset);
            float blockRight = Math.min(maxRight, rect.right + exclusionInset);
            if (blockRight <= blockLeft) {
                continue;
            }
            splitSegments(blockLeft, blockRight);
        }
        reusableSegments.removeIf(segment -> segment.endX - segment.startX < dpToPx(14f));
        return reusableSegments;
    }

    private void splitSegments(float blockLeft, float blockRight) {
        List<Segment> next = new ArrayList<>();
        for (Segment segment : reusableSegments) {
            if (blockRight <= segment.startX || blockLeft >= segment.endX) {
                next.add(segment);
                continue;
            }
            if (blockLeft > segment.startX) {
                next.add(new Segment(segment.startX, blockLeft));
            }
            if (blockRight < segment.endX) {
                next.add(new Segment(blockRight, segment.endX));
            }
        }
        reusableSegments.clear();
        reusableSegments.addAll(next);
    }

    private void captureSelection(int start, int end, float drawX, float lineTop, TextPaint paint) {
        int safeSelStart = Math.min(selectionStart, textContent.length());
        int safeSelEnd = Math.min(selectionEnd, textContent.length());

        if (safeSelStart == safeSelEnd) {
            return;
        }

        int overlapStart = Math.max(start, safeSelStart);
        int overlapEnd = Math.min(end, safeSelEnd);
        if (overlapStart >= overlapEnd) {
            return;
        }

        float startOffset = paint.measureText(textContent, start, overlapStart);
        float endOffset = paint.measureText(textContent, start, overlapEnd);
        selectionRects.add(new RectF(
                drawX + startOffset,
                lineTop + dpToPx(1f),
                drawX + endOffset,
                lineTop + getLineHeightPx(paint) - dpToPx(1f)
        ));
    }

    private void resolveCaretPosition() {
        if (caretResolved || !showCaret || selectionStart != selectionEnd) {
            return;
        }

        int safeSelection = Math.max(0, Math.min(selectionStart, textContent.length()));
        LineInfo targetLine = findLineForOffset(safeSelection);
        if (targetLine == null) {
            setCaretForLine(horizontalPadding, topPaddingInternal);
            return;
        }

        List<LayoutFragment> sameLineFragments = getFragmentsForLine(targetLine);
        if (sameLineFragments.isEmpty()) {
            float fallbackX = safeSelection <= targetLine.lineStart
                    ? targetLine.lineStartX
                    : targetLine.lineEndX;
            setCaretForLine(fallbackX, targetLine.lineTop);
            return;
        }

        for (LayoutFragment fragment : sameLineFragments) {
            if (safeSelection >= fragment.start && safeSelection <= fragment.end) {
                float caretOffset = fragment.paint.measureText(textContent, fragment.start, safeSelection);
                setCaretForLine(fragment.drawX + caretOffset, fragment.lineTop);
                return;
            }
        }

        if (safeSelection <= targetLine.lineStart) {
            setCaretForLine(targetLine.lineStartX, targetLine.lineTop);
            return;
        }

        setCaretForLine(targetLine.lineEndX, targetLine.lineTop);
    }

    private LineInfo findLineForOffset(int offset) {
        if (lineInfos.isEmpty()) {
            return null;
        }

        for (LineInfo lineInfo : lineInfos) {
            if (offset < lineInfo.lineStart) {
                return lineInfo;
            }
            if (offset <= lineInfo.lineEnd) {
                return lineInfo;
            }
        }
        return lineInfos.get(lineInfos.size() - 1);
    }

    private List<LayoutFragment> getFragmentsForLine(LineInfo targetLine) {
        List<LayoutFragment> sameLineFragments = new ArrayList<>();
        for (LayoutFragment fragment : layoutFragments) {
            if (Math.abs(fragment.lineTop - targetLine.lineTop) < dpToPx(1f)) {
                sameLineFragments.add(fragment);
            }
        }
        Collections.sort(sameLineFragments, Comparator.comparingDouble(fragment -> fragment.drawX));
        return sameLineFragments;
    }

    private void setCaretForLine(float x, float lineTop) {
        caretResolved = true;
        caretX = x;
        caretTop = lineTop + dpToPx(2f);
        LineInfo lineInfo = findLineAtTop(lineTop);
        float lineHeight = lineInfo != null ? lineInfo.lineBottom - lineInfo.lineTop : getLineHeightPx(bodyPaint);
        caretBottom = lineTop + lineHeight - dpToPx(2f);
    }

    private void updateContentHeight() {
        if (lineInfos.isEmpty()) {
            contentHeightPx = Math.round(topPaddingInternal + bottomPaddingInternal);
            return;
        }
        LineInfo lastLine = lineInfos.get(lineInfos.size() - 1);
        contentHeightPx = Math.round(lastLine.lineBottom + bottomPaddingInternal);
    }

    public int getOffsetForPosition(float x, float y) {
        float contentY = y + scrollOffsetY;
        if (TextUtils.isEmpty(textContent)) {
            return 0;
        }
        if (lineInfos.isEmpty()) {
            return Math.min(textContent.length(), selectionStart);
        }

        LineInfo targetLine = findLineAtY(contentY);
        if (targetLine == null) {
            targetLine = findNearestLineByVerticalDistance(contentY);
        }
        if (targetLine == null) {
            return textContent.length();
        }

        return getNearestOffsetOnLine(targetLine, x);
    }

    private int getNearestOffsetOnLine(LineInfo lineInfo, float x) {
        List<LayoutFragment> sameLineFragments = getFragmentsForLine(lineInfo);
        if (sameLineFragments.isEmpty()) {
            return lineInfo.lineStart;
        }

        int bestOffset = lineInfo.lineStart;
        float bestDistance = Math.abs(x - lineInfo.lineStartX);

        for (LayoutFragment fragment : sameLineFragments) {
            CandidateResult candidate = findNearestOffsetInFragment(fragment, x);
            if (candidate.distance < bestDistance
                    || (Math.abs(candidate.distance - bestDistance) < 0.5f && candidate.offset > bestOffset)) {
                bestDistance = candidate.distance;
                bestOffset = candidate.offset;
            }
        }

        float endDistance = Math.abs(x - lineInfo.lineEndX);
        if (endDistance < bestDistance || (Math.abs(endDistance - bestDistance) < 0.5f && lineInfo.lineEnd > bestOffset)) {
            bestOffset = lineInfo.lineEnd;
        }
        return bestOffset;
    }

    private CandidateResult findNearestOffsetInFragment(LayoutFragment fragment, float targetX) {
        float bestDistance = Math.abs(targetX - fragment.drawX);
        int bestOffset = fragment.start;
        float runningX = fragment.drawX;

        for (int i = 0; i < fragment.text.length(); i++) {
            float charWidth = fragment.paint.measureText(fragment.text, i, i + 1);
            runningX += charWidth;
            int offset = fragment.start + i + 1;
            float distance = Math.abs(targetX - runningX);
            if (distance < bestDistance || (Math.abs(distance - bestDistance) < 0.5f && offset > bestOffset)) {
                bestDistance = distance;
                bestOffset = offset;
            }
        }
        return new CandidateResult(bestOffset, bestDistance);
    }

    private float verticalDistance(float lineTop, float lineBottom, float y) {
        if (y >= lineTop && y <= lineBottom) {
            return 0f;
        }
        if (y < lineTop) {
            return lineTop - y;
        }
        return y - lineBottom;
    }

    private LineInfo findLineAtTop(float lineTop) {
        for (LineInfo lineInfo : lineInfos) {
            if (Math.abs(lineInfo.lineTop - lineTop) < dpToPx(1f)) {
                return lineInfo;
            }
        }
        return null;
    }

    @Nullable
    private LineInfo findLineAtY(float y) {
        for (LineInfo lineInfo : lineInfos) {
            if (y >= lineInfo.lineTop && y <= lineInfo.lineBottom) {
                return lineInfo;
            }
        }
        return null;
    }

    @Nullable
    private LineInfo findNearestLineByVerticalDistance(float y) {
        LineInfo bestLine = null;
        float bestVerticalDistance = Float.MAX_VALUE;
        for (LineInfo lineInfo : lineInfos) {
            float distance = verticalDistance(lineInfo.lineTop, lineInfo.lineBottom, y);
            if (distance < bestVerticalDistance) {
                bestVerticalDistance = distance;
                bestLine = lineInfo;
            }
        }
        return bestLine;
    }

    private boolean shouldDrawCaret() {
        if (!showCaret || selectionStart != selectionEnd) {
            return false;
        }
        long elapsed = SystemClock.uptimeMillis() - caretBlinkStart;
        return (elapsed / 530L) % 2L == 0L;
    }

    private float getLineHeightPx(TextPaint paint) {
        Paint.FontMetrics metrics = paint.getFontMetrics();
        return metrics.bottom - metrics.top;
    }

    private float getLineAdvance(TextPaint paint) {
        return getLineHeightPx(paint) + lineSpacing;
    }

    private float dpToPx(float dp) {
        return dp * getResources().getDisplayMetrics().density;
    }

    private float spToPx(float sp) {
        return sp * getResources().getDisplayMetrics().scaledDensity;
    }

    private static class Segment {
        final float startX;
        final float endX;

        Segment(float startX, float endX) {
            this.startX = startX;
            this.endX = endX;
        }
    }

    private static class LayoutFragment {
        final int start;
        final int end;
        final float drawX;
        final float lineTop;
        final float lineBottom;
        final String text;
        final TextPaint paint;

        LayoutFragment(int start, int end, float drawX, float lineTop, float lineBottom, String text, TextPaint paint) {
            this.start = start;
            this.end = end;
            this.drawX = drawX;
            this.lineTop = lineTop;
            this.lineBottom = lineBottom;
            this.text = text;
            this.paint = paint;
        }
    }

    private static class LineInfo {
        final float lineTop;
        final float lineBottom;
        final int lineStart;
        final int lineEnd;
        final float lineStartX;
        final float lineEndX;

        LineInfo(float lineTop, float lineBottom, int lineStart, int lineEnd, float lineStartX, float lineEndX) {
            this.lineTop = lineTop;
            this.lineBottom = lineBottom;
            this.lineStart = lineStart;
            this.lineEnd = lineEnd;
            this.lineStartX = lineStartX;
            this.lineEndX = lineEndX;
        }
    }

    private static class CandidateResult {
        final int offset;
        final float distance;

        CandidateResult(int offset, float distance) {
            this.offset = offset;
            this.distance = distance;
        }
    }
}
