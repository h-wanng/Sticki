package dev.wang.sticki.data;

public class NoteStickerItem {

    public static final String CUTOUT_MODE_CUTOUT = "cutout";
    public static final String CUTOUT_MODE_RECTANGULAR_FALLBACK = "rectangular-fallback";

    private String id;
    private String localPath;
    private String cutoutMode = CUTOUT_MODE_RECTANGULAR_FALLBACK;
    private float x;
    private float y;
    private float width;
    private float height;
    private float rotationDegrees;
    private float scale = 1f;
    private int zIndex;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getLocalPath() {
        return localPath;
    }

    public void setLocalPath(String localPath) {
        this.localPath = localPath;
    }

    public String getCutoutMode() {
        return cutoutMode;
    }

    public void setCutoutMode(String cutoutMode) {
        this.cutoutMode = cutoutMode;
    }

    public float getX() {
        return x;
    }

    public void setX(float x) {
        this.x = x;
    }

    public float getY() {
        return y;
    }

    public void setY(float y) {
        this.y = y;
    }

    public float getWidth() {
        return width;
    }

    public void setWidth(float width) {
        this.width = width;
    }

    public float getHeight() {
        return height;
    }

    public void setHeight(float height) {
        this.height = height;
    }

    public float getRotationDegrees() {
        return rotationDegrees;
    }

    public void setRotationDegrees(float rotationDegrees) {
        this.rotationDegrees = rotationDegrees;
    }

    public float getScale() {
        return scale;
    }

    public void setScale(float scale) {
        this.scale = scale;
    }

    public int getZIndex() {
        return zIndex;
    }

    public void setZIndex(int zIndex) {
        this.zIndex = zIndex;
    }
}
