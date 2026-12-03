package com.litterboxd.app.data.file;

/**
 * FILE STORAGE HELPER
 * Photos (cat profile photos, the owner's avatar and diary photos) are kept in internal storage
 * (Context.openFileOutput, getFilesDir()): private to the app, unreadable by other apps, and
 * removed when the app is uninstalled.
 */

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.widget.ImageView;

import com.litterboxd.app.R;
import com.litterboxd.app.ui.profile.CatAvatars;
import com.litterboxd.app.util.AppExecutors;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.IOException;

public class FileStorageHelper {
    public static final String CAT_PHOTO_PREFIX = "cat_photo_";
    /** Owner's own profile photo (not a cat photo); kept separate so cat clean-up never touches it. */
    public static final String OWNER_AVATAR_PREFIX = "owner_avatar_";
    /** Photos attached to Cat Diary entries (never a cat's profile photo or the owner's avatar). */
    public static final String DIARY_PHOTO_PREFIX = "diary_photo_";
    public static final int PREVIEW_MIN_SIDE_PX = 256;
    private static final int SAVED_PHOTO_MIN_SIDE_PX = 1024;

    private final Context context;

    public FileStorageHelper(Context context) {
        this.context = context.getApplicationContext();
    }

    /**
     * Saves a picked image (e.g. from ACTION_GET_CONTENT) into internal storage as a JPEG,
     * downscaled so its shorter side is at most ~2048 px. Call on a background thread.
     *
     * @return true if the file was written
     */
    public boolean saveDownscaledImage(Uri sourceUri, String fileName) {
        Bitmap bitmap = loadScaledBitmap(sourceUri, SAVED_PHOTO_MIN_SIDE_PX);
        if (bitmap == null) return false;
        try (FileOutputStream fos = context.openFileOutput(fileName, Context.MODE_PRIVATE)) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, fos);
            fos.flush();
            return true;
        } catch (IOException e) {
            e.printStackTrace();
            return false;
        }
    }

    /**
     * Decodes an image (content:// or file:// Uri) using inSampleSize so a large camera photo
     * is never loaded at full resolution (avoids OutOfMemoryError). The result's shorter side is
     * at least minSidePx. Call on a background thread; returns null if it cannot be read.
     */
    public Bitmap loadScaledBitmap(Uri uri, int minSidePx) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            BitmapFactory.decodeStream(is, null, options);
        } catch (IOException e) {
            e.printStackTrace();
            return null;
        }

        int scale = 1;
        int width = options.outWidth;
        int height = options.outHeight;
        while (width / 2 >= minSidePx && height / 2 >= minSidePx) {
            width /= 2;
            height /= 2;
            scale *= 2;
        }

        options.inJustDecodeBounds = false;
        options.inSampleSize = scale;
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            return BitmapFactory.decodeStream(is, null, options);
        } catch (IOException e) {
            e.printStackTrace();
            return null;
        }
    }

    /**
     * Shows a saved cat photo in an ImageView: placeholder first, then the downscaled photo
     * decoded on a worker thread and posted back with View.post(). Call from the UI thread.
     */
    public void showCatPhoto(ImageView imageView, String fileName) {
        int index = CatAvatars.bundledIndex(context, fileName);
        if (index >= 0) {
            imageView.setImageResource(CatAvatars.BUNDLED[index]);
            return;
        }
        showImageFile(imageView, fileName, R.drawable.ic_cat_face);
    }

    /**
     * Shows a private image file in an ImageView: {@code placeholderRes} first (and kept if the
     * file is missing), then the downscaled image decoded on a worker thread and posted back with
     * View.post(). Call from the UI thread.
     */
    public void showImageFile(ImageView imageView, String fileName, int placeholderRes) {
        imageView.setImageResource(placeholderRes);
        imageView.setTag(fileName);
        if (fileName == null || fileName.isEmpty()) return;
        AppExecutors.getInstance().diskIO().execute(() -> {
            File file = getInternalImageFile(fileName);
            Bitmap bitmap = file.exists() ? loadScaledBitmap(Uri.fromFile(file), PREVIEW_MIN_SIDE_PX) : null;
            imageView.post(() -> {
                // Skip if the view was asked to show a different image in the meantime.
                if (bitmap != null && fileName.equals(imageView.getTag())) {
                    imageView.setImageBitmap(bitmap);
                }
            });
        });
    }

    /**
     * Returns a File object representing an image stored in internal storage.
     */
    public File getInternalImageFile(String fileName) {
        return new File(context.getFilesDir(), fileName);
    }

    /** Deletes one cat photo from internal storage; null or missing files are ignored. */
    public void deleteImage(String fileName) {
        if (fileName == null || fileName.isEmpty()) return;
        File file = getInternalImageFile(fileName);
        if (file.exists()) file.delete();
    }

    /** Deletes every cat photo, owner avatar and diary photo from internal storage. Used by Reset app. */
    public void deleteAllCatPhotos() {
        File[] files = context.getFilesDir().listFiles();
        if (files == null) return;
        for (File file : files) {
            String name = file.getName();
            if (name.startsWith(CAT_PHOTO_PREFIX) || name.startsWith(OWNER_AVATAR_PREFIX)
                    || name.startsWith(DIARY_PHOTO_PREFIX)) file.delete();
        }
    }
}
