package dev.wang.sticki.view;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.core.graphics.ColorUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import dev.wang.sticki.data.NoteStickerItem;

public class StickerBoardLayout extends FrameLayout {

    private static final float MIN_STICKER_SCALE = 0.45f;
    private static final float MAX_STICKER_SCALE = 2.75f;
    private static final float SCALE_DAMPING_EXPONENT = 0.8f;
    private static final float SCALE_DEAD_ZONE = 0.018f;
    private static final float ROTATION_SENSITIVITY = 0.72f;
    private static final float ROTATION_DEAD_ZONE_DEGREES = 1.35f;

    public interface StickerBoardListener {
        void onStickerLayoutChanged(int stickerCount, int maxStickerBottomPx, List<RectF> exclusionRects);

        default void onStickerDragStarted(float rawX, float rawY) {
        }

        default void onStickerDragLocationChanged(float rawX, float rawY) {
        }

        default boolean shouldDeleteStickerAt(float rawX, float rawY) {
            return false;
        }

        default void onStickerDragEnded(boolean deleted) {
        }
    }

    private StickerBoardListener stickerBoardListener;
    private final List<NoteStickerItem> pendingStickerItems = new ArrayList<>();
    private final Matrix pointerTransformMatrix = new Matrix();
    private StickerItemView selectedStickerView;
    private int bottomReservedPx = 0;

    public StickerBoardLayout(Context context) {
        this(context, null);
    }

    public StickerBoardLayout(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public StickerBoardLayout(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setClipChildren(false);
        setClipToPadding(false);
    }

    public void setStickerBoardListener(@Nullable StickerBoardListener listener) {
        stickerBoardListener = listener;
    }

    public void setBottomReservedPx(int bottomReservedPx) {
        this.bottomReservedPx = Math.max(0, bottomReservedPx);
        post(this::reclampAllStickers);
    }

    public void setStickerItems(List<NoteStickerItem> stickerItems) {
        pendingStickerItems.clear();
        pendingStickerItems.addAll(stickerItems == null ? new ArrayList<>() : stickerItems);
        if (getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        populateStickers(pendingStickerItems);
    }

    public void addSticker(NoteStickerItem stickerItem) {
        if (stickerItem == null) {
            return;
        }
        if (getWidth() <= 0 || getHeight() <= 0) {
            pendingStickerItems.add(stickerItem);
            return;
        }
        addStickerInternal(stickerItem, true);
        notifyStickerLayoutChanged();
    }

    public int getStickerCount() {
        return getChildCount();
    }

    public List<NoteStickerItem> getStickerItems() {
        List<NoteStickerItem> stickerItems = new ArrayList<>();
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (!(child instanceof StickerItemView)) {
                continue;
            }
            StickerItemView stickerView = (StickerItemView) child;
            syncStickerFromView(stickerView);
            stickerView.stickerItem.setZIndex(i);
            stickerItems.add(stickerView.stickerItem);
        }
        stickerItems.sort(Comparator.comparingInt(NoteStickerItem::getZIndex));
        return stickerItems;
    }

    public List<RectF> getStickerExclusionRects() {
        List<RectF> rects = new ArrayList<>();
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (!(child instanceof StickerItemView)) {
                continue;
            }
            rects.add(getStickerBounds((StickerItemView) child));
        }
        return rects;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (!pendingStickerItems.isEmpty()) {
            populateStickers(pendingStickerItems);
        } else {
            reclampAllStickers();
        }
    }

    private void populateStickers(List<NoteStickerItem> stickerItems) {
        removeAllViews();
        selectedStickerView = null;
        for (NoteStickerItem stickerItem : stickerItems) {
            addStickerInternal(stickerItem, false);
        }
        notifyStickerLayoutChanged();
    }

    private void addStickerInternal(NoteStickerItem stickerItem, boolean selectAfterAdd) {
        StickerItemView stickerView = new StickerItemView(getContext(), stickerItem);
        int stickerWidth = resolveStickerWidth(stickerItem);
        int stickerHeight = resolveStickerHeight(stickerItem);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(stickerWidth, stickerHeight);
        addView(stickerView, params);
        bindStickerInteractions(stickerView);
        applyStickerTransform(
                stickerView,
                sanitizeStickerScale(stickerItem.getScale()),
                stickerItem.getRotationDegrees()
        );
        positionStickerView(
                stickerView,
                stickerItem.getX() * getWidth(),
                stickerItem.getY() * getHeight()
        );
        stickerView.applyImage(stickerWidth, stickerHeight);
        if (selectAfterAdd) {
            selectSticker(stickerView);
        } else {
            stickerView.setStickerSelected(false);
        }
        stickerView.post(() -> {
            if (!stickerView.isAttachedToWindow()) {
                return;
            }
            positionStickerView(
                    stickerView,
                    stickerView.getX(),
                    stickerView.getY()
            );
            syncStickerFromView(stickerView);
            notifyStickerLayoutChanged();
        });
    }

    private void bindStickerInteractions(StickerItemView stickerView) {
        int touchSlop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        stickerView.setOnClickListener(v -> {
            selectSticker(stickerView);
            bringChildToFront(stickerView);
            syncStickerFromView(stickerView);
            notifyStickerLayoutChanged();
        });
        stickerView.setOnTouchListener(new OnTouchListener() {
            float downRawX;
            float downRawY;
            float startX;
            float startY;
            boolean dragging;
            boolean dragArmed;
            boolean longPressTriggered;
            boolean dragTargetVisible;
            boolean transforming;
            float transformStartDistance;
            float transformStartAngle;
            float transformStartScale;
            float transformStartRotation;
            float transformStartCenterX;
            float transformStartCenterY;
            float transformStartMidpointX;
            float transformStartMidpointY;
            final float[] pointer0 = new float[2];
            final float[] pointer1 = new float[2];
            final Runnable longPressRunnable = new Runnable() {
                @Override
                public void run() {
                    if (!stickerView.isAttachedToWindow()) {
                        return;
                    }
                    dragArmed = true;
                    longPressTriggered = true;
                    selectSticker(stickerView);
                    bringChildToFront(stickerView);
                    stickerView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    requestDisallowInterceptTouchEvent(true);
                    dragTargetVisible = true;
                    notifyStickerDragStarted(downRawX, downRawY);
                }
            };

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                        startX = stickerView.getX();
                        startY = stickerView.getY();
                        dragging = false;
                        dragArmed = false;
                        longPressTriggered = false;
                        dragTargetVisible = false;
                        transforming = false;
                        stickerView.postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout());
                        return true;
                    case MotionEvent.ACTION_POINTER_DOWN:
                        if (event.getPointerCount() < 2) {
                            return true;
                        }
                        stickerView.removeCallbacks(longPressRunnable);
                        if (dragTargetVisible) {
                            notifyStickerDragEnded(false);
                            dragTargetVisible = false;
                        }
                        dragging = false;
                        dragArmed = false;
                        longPressTriggered = false;
                        transforming = true;
                        mapPointerToBoard(stickerView, event, 0, pointer0);
                        mapPointerToBoard(stickerView, event, 1, pointer1);
                        transformStartDistance = Math.max(1f, distanceBetween(pointer0, pointer1));
                        transformStartAngle = angleBetween(pointer0, pointer1);
                        transformStartScale = sanitizeStickerScale(stickerView.getScaleX());
                        transformStartRotation = stickerView.getRotation();
                        transformStartCenterX = stickerView.getX() + resolveViewWidth(stickerView) * 0.5f;
                        transformStartCenterY = stickerView.getY() + resolveViewHeight(stickerView) * 0.5f;
                        transformStartMidpointX = (pointer0[0] + pointer1[0]) * 0.5f;
                        transformStartMidpointY = (pointer0[1] + pointer1[1]) * 0.5f;
                        selectSticker(stickerView);
                        bringChildToFront(stickerView);
                        requestDisallowInterceptTouchEvent(true);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (transforming) {
                            if (event.getPointerCount() >= 2) {
                                mapPointerToBoard(stickerView, event, 0, pointer0);
                                mapPointerToBoard(stickerView, event, 1, pointer1);
                                float currentDistance = Math.max(1f, distanceBetween(pointer0, pointer1));
                                float currentAngle = angleBetween(pointer0, pointer1);
                                float currentMidpointX = (pointer0[0] + pointer1[0]) * 0.5f;
                                float currentMidpointY = (pointer0[1] + pointer1[1]) * 0.5f;
                                float scaleRatio = dampenScaleRatio(currentDistance / transformStartDistance);
                                applyStickerTransform(
                                        stickerView,
                                        transformStartScale * scaleRatio,
                                        transformStartRotation + dampenRotationDelta(
                                                shortestAngleDelta(transformStartAngle, currentAngle)
                                        )
                                );
                                positionStickerView(
                                        stickerView,
                                        transformStartCenterX
                                                + (currentMidpointX - transformStartMidpointX)
                                                - resolveViewWidth(stickerView) * 0.5f,
                                        transformStartCenterY
                                                + (currentMidpointY - transformStartMidpointY)
                                                - resolveViewHeight(stickerView) * 0.5f
                                );
                                syncStickerFromView(stickerView);
                                notifyStickerLayoutChanged();
                            }
                            return true;
                        }
                        float deltaX = event.getRawX() - downRawX;
                        float deltaY = event.getRawY() - downRawY;
                        if (!dragArmed && (Math.abs(deltaX) > touchSlop || Math.abs(deltaY) > touchSlop)) {
                            stickerView.removeCallbacks(longPressRunnable);
                            return true;
                        }
                        if (dragArmed && !dragging && (Math.abs(deltaX) > touchSlop || Math.abs(deltaY) > touchSlop)) {
                            dragging = true;
                            requestDisallowInterceptTouchEvent(true);
                        }
                        if (dragging) {
                            positionStickerView(stickerView, startX + deltaX, startY + deltaY);
                            notifyStickerLayoutChanged();
                        }
                        if (dragArmed) {
                            notifyStickerDragLocationChanged(event.getRawX(), event.getRawY());
                        }
                        return true;
                    case MotionEvent.ACTION_POINTER_UP:
                        if (!transforming) {
                            return true;
                        }
                        if (event.getPointerCount() - 1 < 2) {
                            transforming = false;
                            positionStickerView(stickerView, stickerView.getX(), stickerView.getY());
                            syncStickerFromView(stickerView);
                            notifyStickerLayoutChanged();
                            requestDisallowInterceptTouchEvent(false);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        stickerView.removeCallbacks(longPressRunnable);
                        if (transforming) {
                            transforming = false;
                            positionStickerView(stickerView, stickerView.getX(), stickerView.getY());
                            syncStickerFromView(stickerView);
                            notifyStickerLayoutChanged();
                            requestDisallowInterceptTouchEvent(false);
                            return true;
                        }
                        boolean actionUp = event.getActionMasked() == MotionEvent.ACTION_UP;
                        boolean shouldDelete = actionUp
                                && dragTargetVisible
                                && shouldDeleteStickerAt(event.getRawX(), event.getRawY());
                        if (shouldDelete) {
                            stickerView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                            removeView(stickerView);
                            if (selectedStickerView == stickerView) {
                                selectedStickerView = null;
                            }
                        } else {
                            syncStickerFromView(stickerView);
                            if (longPressTriggered && !dragging && actionUp) {
                                selectSticker(stickerView);
                                bringChildToFront(stickerView);
                            } else if (!dragging && actionUp) {
                                v.performClick();
                            }
                        }
                        notifyStickerLayoutChanged();
                        if (dragTargetVisible) {
                            notifyStickerDragEnded(shouldDelete);
                        }
                        requestDisallowInterceptTouchEvent(false);
                        dragging = false;
                        dragArmed = false;
                        longPressTriggered = false;
                        dragTargetVisible = false;
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void selectSticker(@Nullable StickerItemView stickerView) {
        if (selectedStickerView == stickerView) {
            return;
        }
        if (selectedStickerView != null) {
            selectedStickerView.setStickerSelected(false);
        }
        selectedStickerView = stickerView;
        if (selectedStickerView != null) {
            selectedStickerView.setStickerSelected(true);
        }
    }

    private void reclampAllStickers() {
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (!(child instanceof StickerItemView)) {
                continue;
            }
            positionStickerView((StickerItemView) child, child.getX(), child.getY());
            syncStickerFromView((StickerItemView) child);
        }
        notifyStickerLayoutChanged();
    }

    private void notifyStickerLayoutChanged() {
        int maxBottom = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (!(child instanceof StickerItemView)) {
                continue;
            }
            RectF bounds = getStickerBounds((StickerItemView) child);
            maxBottom = Math.max(maxBottom, Math.round(bounds.bottom));
        }
        if (stickerBoardListener != null) {
            stickerBoardListener.onStickerLayoutChanged(getChildCount(), maxBottom, getStickerExclusionRects());
        }
    }

    private void notifyStickerDragStarted(float rawX, float rawY) {
        if (stickerBoardListener != null) {
            stickerBoardListener.onStickerDragStarted(rawX, rawY);
            stickerBoardListener.onStickerDragLocationChanged(rawX, rawY);
        }
    }

    private void notifyStickerDragLocationChanged(float rawX, float rawY) {
        if (stickerBoardListener != null) {
            stickerBoardListener.onStickerDragLocationChanged(rawX, rawY);
        }
    }

    private boolean shouldDeleteStickerAt(float rawX, float rawY) {
        return stickerBoardListener != null && stickerBoardListener.shouldDeleteStickerAt(rawX, rawY);
    }

    private void notifyStickerDragEnded(boolean deleted) {
        if (stickerBoardListener != null) {
            stickerBoardListener.onStickerDragEnded(deleted);
        }
    }

    private void positionStickerView(StickerItemView stickerView, float desiredX, float desiredY) {
        RectF desiredBounds = calculateStickerBounds(stickerView, desiredX, desiredY);
        float adjustedX = adjustAxisPosition(desiredX, desiredBounds.left, desiredBounds.right, 0f, getWidth());
        float maxBottom = Math.max(0f, getHeight() - bottomReservedPx);
        float adjustedY = adjustAxisPosition(desiredY, desiredBounds.top, desiredBounds.bottom, 0f, maxBottom);
        stickerView.setX(adjustedX);
        stickerView.setY(adjustedY);
    }

    private void syncStickerFromView(StickerItemView stickerView) {
        if (getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        stickerView.stickerItem.setX(stickerView.getX() / (float) getWidth());
        stickerView.stickerItem.setY(stickerView.getY() / (float) getHeight());
        stickerView.stickerItem.setWidth(resolveViewWidth(stickerView) / (float) getWidth());
        stickerView.stickerItem.setHeight(resolveViewHeight(stickerView) / (float) getHeight());
        stickerView.stickerItem.setScale(sanitizeStickerScale(stickerView.getScaleX()));
        stickerView.stickerItem.setRotationDegrees(normalizeDegrees(stickerView.getRotation()));
    }

    private int resolveStickerWidth(NoteStickerItem stickerItem) {
        int width = Math.round(stickerItem.getWidth() * getWidth());
        return Math.max(dpToPx(88), width);
    }

    private int resolveStickerHeight(NoteStickerItem stickerItem) {
        int height = Math.round(stickerItem.getHeight() * getHeight());
        return Math.max(dpToPx(88), height);
    }

    private void applyStickerTransform(StickerItemView stickerView, float scale, float rotationDegrees) {
        float sanitizedScale = sanitizeStickerScale(scale);
        stickerView.setScaleX(sanitizedScale);
        stickerView.setScaleY(sanitizedScale);
        stickerView.setRotation(normalizeDegrees(rotationDegrees));
    }

    private float sanitizeStickerScale(float scale) {
        return Math.max(MIN_STICKER_SCALE, Math.min(MAX_STICKER_SCALE, scale <= 0f ? 1f : scale));
    }

    private float normalizeDegrees(float rotationDegrees) {
        float normalized = rotationDegrees % 360f;
        if (normalized <= -180f) {
            normalized += 360f;
        } else if (normalized > 180f) {
            normalized -= 360f;
        }
        return normalized;
    }

    private float shortestAngleDelta(float startAngle, float endAngle) {
        return normalizeDegrees(endAngle - startAngle);
    }

    private float dampenScaleRatio(float rawRatio) {
        if (rawRatio <= 0f) {
            return 1f;
        }
        if (Math.abs(rawRatio - 1f) < SCALE_DEAD_ZONE) {
            return 1f;
        }
        return (float) Math.pow(rawRatio, SCALE_DAMPING_EXPONENT);
    }

    private float dampenRotationDelta(float rawDeltaDegrees) {
        if (Math.abs(rawDeltaDegrees) < ROTATION_DEAD_ZONE_DEGREES) {
            return 0f;
        }
        return rawDeltaDegrees * ROTATION_SENSITIVITY;
    }

    private void mapPointerToBoard(StickerItemView stickerView,
                                   MotionEvent event,
                                   int pointerIndex,
                                   float[] outPoint) {
        outPoint[0] = event.getX(pointerIndex);
        outPoint[1] = event.getY(pointerIndex);
        pointerTransformMatrix.set(stickerView.getMatrix());
        pointerTransformMatrix.postTranslate(stickerView.getLeft(), stickerView.getTop());
        pointerTransformMatrix.mapPoints(outPoint);
    }

    private float adjustAxisPosition(float desiredPosition,
                                     float boundsStart,
                                     float boundsEnd,
                                     float minBound,
                                     float maxBound) {
        float span = boundsEnd - boundsStart;
        float offset = boundsStart - desiredPosition;
        float available = Math.max(0f, maxBound - minBound);
        if (span >= available) {
            float centeredStart = minBound + (available - span) * 0.5f;
            return centeredStart - offset;
        }
        if (boundsStart < minBound) {
            return desiredPosition + (minBound - boundsStart);
        }
        if (boundsEnd > maxBound) {
            return desiredPosition - (boundsEnd - maxBound);
        }
        return desiredPosition;
    }

    private float distanceBetween(float[] point0, float[] point1) {
        float dx = point1[0] - point0[0];
        float dy = point1[1] - point0[1];
        return (float) Math.hypot(dx, dy);
    }

    private float angleBetween(float[] point0, float[] point1) {
        return (float) Math.toDegrees(Math.atan2(
                point1[1] - point0[1],
                point1[0] - point0[0]
        ));
    }

    private RectF getStickerBounds(StickerItemView stickerView) {
        return calculateStickerBounds(stickerView, stickerView.getX(), stickerView.getY());
    }

    private RectF calculateStickerBounds(StickerItemView stickerView, float left, float top) {
        float baseWidth = resolveViewWidth(stickerView);
        float baseHeight = resolveViewHeight(stickerView);
        float scaledHalfWidth = baseWidth * sanitizeStickerScale(stickerView.getScaleX()) * 0.5f;
        float scaledHalfHeight = baseHeight * sanitizeStickerScale(stickerView.getScaleY()) * 0.5f;
        double radians = Math.toRadians(stickerView.getRotation());
        float cosine = (float) Math.abs(Math.cos(radians));
        float sine = (float) Math.abs(Math.sin(radians));
        float rotatedHalfWidth = cosine * scaledHalfWidth + sine * scaledHalfHeight;
        float rotatedHalfHeight = sine * scaledHalfWidth + cosine * scaledHalfHeight;
        float centerX = left + baseWidth * 0.5f;
        float centerY = top + baseHeight * 0.5f;
        return new RectF(
                centerX - rotatedHalfWidth,
                centerY - rotatedHalfHeight,
                centerX + rotatedHalfWidth,
                centerY + rotatedHalfHeight
        );
    }

    private float resolveViewWidth(View view) {
        if (view.getWidth() > 0) {
            return view.getWidth();
        }
        LayoutParams layoutParams = (LayoutParams) view.getLayoutParams();
        return layoutParams != null && layoutParams.width > 0 ? layoutParams.width : 0f;
    }

    private float resolveViewHeight(View view) {
        if (view.getHeight() > 0) {
            return view.getHeight();
        }
        LayoutParams layoutParams = (LayoutParams) view.getLayoutParams();
        return layoutParams != null && layoutParams.height > 0 ? layoutParams.height : 0f;
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private static class StickerItemView extends FrameLayout {

        private final NoteStickerItem stickerItem;
        private final AppCompatImageView imageView;

        StickerItemView(Context context, NoteStickerItem stickerItem) {
            super(context);
            this.stickerItem = stickerItem;
            setClipChildren(false);
            setClipToPadding(false);
            setElevation(dpToPx(4));

            imageView = new AppCompatImageView(context);
            imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            addView(imageView, new LayoutParams(
                    LayoutParams.MATCH_PARENT,
                    LayoutParams.MATCH_PARENT
            ));
            setStickerSelected(false);
        }

        void applyImage(int targetWidth, int targetHeight) {
            if (TextUtils.isEmpty(stickerItem.getLocalPath())) {
                imageView.setImageDrawable(null);
                return;
            }
            imageView.setImageBitmap(decodeStickerBitmap(stickerItem.getLocalPath(), targetWidth, targetHeight));
        }

        void setStickerSelected(boolean selected) {
            setBackground(null);
        }

        private Bitmap decodeStickerBitmap(String localPath, int targetWidth, int targetHeight) {
            File file = new File(localPath);
            if (!file.exists()) {
                return null;
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(localPath, bounds);

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = calculateSampleSize(bounds, targetWidth, targetHeight);
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeFile(localPath, options);
        }

        private int calculateSampleSize(BitmapFactory.Options bounds, int targetWidth, int targetHeight) {
            int sampleSize = 1;
            int width = bounds.outWidth;
            int height = bounds.outHeight;
            while (width / sampleSize > targetWidth * 2 || height / sampleSize > targetHeight * 2) {
                sampleSize *= 2;
            }
            return Math.max(1, sampleSize);
        }

        private int dpToPx(int dp) {
            return Math.round(dp * getResources().getDisplayMetrics().density);
        }

    }
}
