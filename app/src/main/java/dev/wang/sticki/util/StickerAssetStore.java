package dev.wang.sticki.util;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.webkit.MimeTypeMap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class StickerAssetStore {

    private static final String ROOT_DIR = "stickers";
    private static final String LIBRARY_DIR = "library";
    private static final String CUTOUT_DIR = "cutouts";
    private static final String NOTE_DIR = "notes";
    private static final String TEMP_DIR = "temp";

    private StickerAssetStore() {
    }

    @NonNull
    public static Uri createCameraOutputUri(Context context) {
        File file = createTempStickerFile(context, ".jpg");
        return FileProvider.getUriForFile(
                context,
                context.getPackageName() + ".fileprovider",
                file
        );
    }

    @NonNull
    public static File createCameraOutputFile(Context context) {
        return createTempStickerFile(context, ".jpg");
    }

    @NonNull
    public static String copyIntoCutoutInputStorage(Context context, Uri sourceUri) throws Exception {
        ContentResolver resolver = context.getContentResolver();
        String extension = resolveExtension(resolver.getType(sourceUri));
        File targetFile = createTempStickerFile(context, extension);

        try (InputStream inputStream = resolver.openInputStream(sourceUri);
             OutputStream outputStream = new FileOutputStream(targetFile)) {
            if (inputStream == null) {
                throw new IllegalStateException("Unable to open sticker input stream");
            }
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, bytesRead);
            }
            outputStream.flush();
        }
        return targetFile.getAbsolutePath();
    }

    @NonNull
    public static String resolvePathFromUri(Uri uri) {
        return uri == null ? "" : new File(uri.getPath() == null ? "" : uri.getPath()).getAbsolutePath();
    }

    @NonNull
    public static String saveLibrarySticker(Context context, Bitmap bitmap) throws IOException {
        File targetFile = createLibraryStickerFile(context, ".png");
        saveBitmapAsPng(bitmap, targetFile);
        return targetFile.getAbsolutePath();
    }

    @NonNull
    public static String saveLibraryCutout(Context context, Bitmap bitmap) throws IOException {
        File targetFile = createLibraryCutoutFile(context, ".png");
        saveBitmapAsPng(bitmap, targetFile);
        return targetFile.getAbsolutePath();
    }

    @NonNull
    public static String duplicateLibraryStickerToNote(Context context, String sourcePath) throws IOException {
        File sourceFile = new File(sourcePath == null ? "" : sourcePath);
        if (!sourceFile.exists()) {
            throw new IOException("Sticker asset does not exist");
        }
        String extension = resolveExtensionFromPath(sourcePath, ".png");
        File targetFile = createNoteStickerFile(context, extension);
        copyFile(sourceFile, targetFile);
        return targetFile.getAbsolutePath();
    }

    @NonNull
    public static List<File> listLibraryStickerFiles(Context context) {
        File libraryDir = getOrCreateDirectory(context, LIBRARY_DIR);
        File[] files = libraryDir.listFiles(file ->
                file != null && file.isFile() && !file.getName().startsWith("."));
        if (files == null || files.length == 0) {
            return new ArrayList<>();
        }

        List<File> stickerFiles = new ArrayList<>();
        Collections.addAll(stickerFiles, files);
        stickerFiles.sort(Comparator.comparingLong(File::lastModified).reversed());
        return stickerFiles;
    }

    public static boolean deleteLibrarySticker(String localPath) {
        if (localPath == null || localPath.trim().isEmpty()) {
            return false;
        }
        return new File(localPath).delete();
    }

    public static void deleteIfExists(@Nullable String localPath) {
        if (localPath == null || localPath.trim().isEmpty()) {
            return;
        }
        new File(localPath).delete();
    }

    @NonNull
    private static File createLibraryStickerFile(Context context, String extension) {
        return new File(getOrCreateDirectory(context, LIBRARY_DIR),
                "sticker-library-" + UUID.randomUUID() + extension);
    }

    @NonNull
    private static File createLibraryCutoutFile(Context context, String extension) {
        return new File(getOrCreateDirectory(context, CUTOUT_DIR),
                "cutout-library-" + UUID.randomUUID() + extension);
    }

    @NonNull
    private static File createNoteStickerFile(Context context, String extension) {
        return new File(getOrCreateDirectory(context, NOTE_DIR),
                "sticker-note-" + UUID.randomUUID() + extension);
    }

    @NonNull
    private static File createTempStickerFile(Context context, String extension) {
        return new File(getOrCreateDirectory(context, TEMP_DIR),
                "sticker-temp-" + UUID.randomUUID() + extension);
    }

    @NonNull
    private static File getOrCreateDirectory(Context context, String childDir) {
        File rootDir = new File(context.getFilesDir(), ROOT_DIR);
        if (!rootDir.exists()) {
            rootDir.mkdirs();
        }
        File targetDir = new File(rootDir, childDir);
        if (!targetDir.exists()) {
            targetDir.mkdirs();
        }
        return targetDir;
    }

    private static void copyFile(File sourceFile, File targetFile) throws IOException {
        try (InputStream inputStream = new java.io.FileInputStream(sourceFile);
             OutputStream outputStream = new FileOutputStream(targetFile)) {
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, bytesRead);
            }
            outputStream.flush();
        }
    }

    private static void saveBitmapAsPng(Bitmap bitmap, File targetFile) throws IOException {
        try (FileOutputStream outputStream = new FileOutputStream(targetFile)) {
            boolean success = bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream);
            outputStream.flush();
            if (!success) {
                throw new IOException("Failed to compress sticker bitmap");
            }
        }
    }

    @NonNull
    private static String resolveExtension(String mimeType) {
        if (mimeType == null || mimeType.trim().isEmpty()) {
            return ".jpg";
        }
        String extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType);
        if (extension == null || extension.trim().isEmpty()) {
            return ".jpg";
        }
        return "." + extension;
    }

    @NonNull
    private static String resolveExtensionFromPath(@Nullable String localPath, String fallback) {
        if (localPath == null) {
            return fallback;
        }
        int dotIndex = localPath.lastIndexOf('.');
        if (dotIndex < 0 || dotIndex >= localPath.length() - 1) {
            return fallback;
        }
        return localPath.substring(dotIndex);
    }
}
