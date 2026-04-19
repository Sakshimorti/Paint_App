package com.example.simplepaintapp;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Utility methods for local image storage (gallery save + load from Uri).
 */
public final class FileUtils {

    private FileUtils() {
    }

    public static Uri saveBitmapToStorage(Context context, Bitmap bitmap, Bitmap.CompressFormat format) throws IOException {
        String extension = format == Bitmap.CompressFormat.JPEG ? "jpg" : "png";
        String mime = format == Bitmap.CompressFormat.JPEG ? "image/jpeg" : "image/png";
        String fileName = "SimplePaint_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                .format(new Date()) + "." + extension;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return saveUsingMediaStore(context, bitmap, format, fileName, mime);
        }
        return saveLegacy(context, bitmap, format, fileName, mime);
    }

    private static Uri saveUsingMediaStore(Context context, Bitmap bitmap, Bitmap.CompressFormat format,
                                           String fileName, String mime) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
        values.put(MediaStore.Images.Media.MIME_TYPE, mime);
        values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/SimplePaintApp");

        Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            throw new IOException("Unable to create MediaStore record");
        }

        OutputStream stream = resolver.openOutputStream(uri);
        if (stream == null) {
            throw new IOException("Unable to open output stream");
        }

        try (OutputStream out = stream) {
            bitmap.compress(format, 100, out);
            out.flush();
        }

        return uri;
    }

    private static Uri saveLegacy(Context context, Bitmap bitmap, Bitmap.CompressFormat format,
                                  String fileName, String mime) throws IOException {
        File pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
        File folder = new File(pictures, "SimplePaintApp");
        if (!folder.exists() && !folder.mkdirs()) {
            throw new IOException("Unable to create output directory");
        }

        File file = new File(folder, fileName);
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(format, 100, out);
            out.flush();
        }

        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DATA, file.getAbsolutePath());
        values.put(MediaStore.Images.Media.MIME_TYPE, mime);
        return context.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
    }

    public static Bitmap loadBitmapFromUri(Context context, Uri uri) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.Source source = ImageDecoder.createSource(context.getContentResolver(), uri);
            return ImageDecoder.decodeBitmap(source);
        }
        return MediaStore.Images.Media.getBitmap(context.getContentResolver(), uri);
    }
}
