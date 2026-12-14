package dev.bako.launcher;

import android.annotation.TargetApi;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorSpace;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.util.Size;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * Durable app-private storage, bounded off-main decoding, orientation, and center-crop for a
 * user-selected custom wallpaper. Requires no storage permissions or network access.
 */
final class CustomWallpaper {
  private static final String DIR_NAME = "wallpaper";
  private static final String FILE_NAME = "custom.jpg";
  private static final String TEMP_NAME = "custom.tmp";
  private static final int FILL_COLOR = 0xFF0B1322;
  private static final int JPEG_QUALITY = 92;

  static final class Imported {
    final Bitmap bitmap;
    final String stamp;

    Imported(Bitmap bitmap, String stamp) {
      this.bitmap = bitmap;
      this.stamp = stamp;
    }
  }

  static File file(Context context) {
    return new File(new File(context.getFilesDir(), DIR_NAME), FILE_NAME);
  }

  private static File tempFile(Context context) {
    return new File(new File(context.getFilesDir(), DIR_NAME), TEMP_NAME);
  }

  static boolean exists(Context context) {
    File saved = file(context);
    return saved.isFile() && saved.length() > 0;
  }

  static String stamp(Context context, long version) {
    File saved = file(context);
    if (!saved.isFile()) return null;
    return WallpaperPolicy.cacheStamp(version, saved.length(), saved.lastModified());
  }

  static Intent documentPickerIntent() {
    return new Intent(Intent.ACTION_OPEN_DOCUMENT)
        .addCategory(Intent.CATEGORY_OPENABLE)
        .setType("image/*");
  }

  static Intent contentPickerIntent() {
    return new Intent(Intent.ACTION_GET_CONTENT)
        .addCategory(Intent.CATEGORY_OPENABLE)
        .setType("image/*");
  }

  static Intent broadContentPickerIntent() {
    return new Intent(Intent.ACTION_GET_CONTENT).setType("image/*");
  }

  // Some TV images register an empty document activity. Do not offer it as a picker.
  static Intent resolvePicker(PackageManager pm, Intent intent) {
    ComponentName only = null;
    for (ResolveInfo match : pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)) {
      if (match.activityInfo == null
          || !match.activityInfo.exported
          || WallpaperPolicy.isStubPicker(match.activityInfo.packageName)) continue;
      ComponentName current =
          new ComponentName(match.activityInfo.packageName, match.activityInfo.name);
      if (only != null && !only.equals(current)) {
        // Keep Android's resolver and any user-selected default for multiple providers.
        return intent;
      }
      only = current;
    }
    return only == null ? null : intent.setComponent(only);
  }

  /** Load the durable app-private 1920x1080 wallpaper copy with bounded decoding. */
  static Bitmap load(Context context) {
    File saved = file(context);
    if (!saved.isFile() || saved.length() <= 0) return null;
    try {
      BitmapFactory.Options bounds = new BitmapFactory.Options();
      bounds.inJustDecodeBounds = true;
      BitmapFactory.decodeFile(saved.getPath(), bounds);
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

      BitmapFactory.Options options = new BitmapFactory.Options();
      options.inScaled = false;
      options.inPreferredConfig = Bitmap.Config.ARGB_8888;
      options.inSampleSize =
          WallpaperPolicy.sampleSize(
              bounds.outWidth,
              bounds.outHeight,
              WallpaperPolicy.EXIF_NORMAL,
              Board.SCREEN_W,
              Board.SCREEN_H,
              WallpaperPolicy.MAX_DECODE_SIDE,
              WallpaperPolicy.MAX_DECODE_PIXELS);
      Bitmap decoded = BitmapFactory.decodeFile(saved.getPath(), options);
      if (decoded == null || decoded.getWidth() <= 0 || decoded.getHeight() <= 0) {
        if (decoded != null) decoded.recycle();
        return null;
      }
      if (decoded.getWidth() == Board.SCREEN_W && decoded.getHeight() == Board.SCREEN_H) {
        return decoded;
      }
      try {
        return renderBakor(decoded, WallpaperPolicy.EXIF_NORMAL);
      } finally {
        decoded.recycle();
      }
    } catch (RuntimeException | OutOfMemoryError ignored) {
      return null;
    }
  }

  /**
   * Decode, orient, center-crop, and atomically persist a user-selected image URI. On any failure,
   * leaves any previously saved custom wallpaper untouched and returns null.
   */
  static Imported importUri(Context context, Uri uri, long nextVersion) {
    if (uri == null || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) return null;
    Bitmap normalized = decodeAndCrop(context.getContentResolver(), uri);
    if (normalized == null) return null;
    if (!saveAtomically(context, normalized)) {
      normalized.recycle();
      return null;
    }
    String nextStamp = stamp(context, nextVersion);
    if (nextStamp == null) {
      normalized.recycle();
      return null;
    }
    return new Imported(normalized, nextStamp);
  }

  static void delete(Context context) {
    deleteQuietly(tempFile(context));
    deleteQuietly(file(context));
  }

  private static Bitmap decodeAndCrop(ContentResolver resolver, Uri uri) {
    if (Build.VERSION.SDK_INT >= 28) {
      Bitmap decoded = null;
      try {
        decoded = decodeWithImageDecoder(resolver, uri);
        if (decoded != null && decoded.getWidth() > 0 && decoded.getHeight() > 0) {
          return renderBakor(decoded, WallpaperPolicy.EXIF_NORMAL);
        }
      } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
        // Fall back to BitmapFactory + ExifInterface below.
      } finally {
        if (decoded != null) decoded.recycle();
      }
    }
    return decodeWithBitmapFactory(resolver, uri);
  }

  @TargetApi(28)
  private static Bitmap decodeWithImageDecoder(ContentResolver resolver, Uri uri)
      throws IOException {
    ImageDecoder.Source source = ImageDecoder.createSource(resolver, uri);
    return ImageDecoder.decodeBitmap(
        source,
        (decoder, info, src) -> {
          decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
          decoder.setMutableRequired(false);
          decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
          Size size = info.getSize();
          int[] target =
              WallpaperPolicy.decodeSize(
                  size.getWidth(),
                  size.getHeight(),
                  Board.SCREEN_W,
                  Board.SCREEN_H,
                  WallpaperPolicy.MAX_DECODE_SIDE,
                  WallpaperPolicy.MAX_DECODE_PIXELS);
          if (target != null && (target[0] != size.getWidth() || target[1] != size.getHeight())) {
            decoder.setTargetSize(target[0], target[1]);
          }
        });
  }

  private static Bitmap decodeWithBitmapFactory(ContentResolver resolver, Uri uri) {
    Bitmap decoded = null;
    try {
      BitmapFactory.Options bounds = new BitmapFactory.Options();
      bounds.inJustDecodeBounds = true;
      try (InputStream in = resolver.openInputStream(uri)) {
        if (in == null) return null;
        BitmapFactory.decodeStream(in, null, bounds);
      }
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

      int orientation = readExifOrientation(resolver, uri);
      BitmapFactory.Options options = new BitmapFactory.Options();
      options.inScaled = false;
      options.inPreferredConfig = Bitmap.Config.ARGB_8888;
      options.inSampleSize =
          WallpaperPolicy.sampleSize(
              bounds.outWidth,
              bounds.outHeight,
              orientation,
              Board.SCREEN_W,
              Board.SCREEN_H,
              WallpaperPolicy.MAX_DECODE_SIDE,
              WallpaperPolicy.MAX_DECODE_PIXELS);
      try (InputStream in = resolver.openInputStream(uri)) {
        if (in == null) return null;
        decoded = BitmapFactory.decodeStream(in, null, options);
      }
      if (decoded == null || decoded.getWidth() <= 0 || decoded.getHeight() <= 0) {
        return null;
      }
      return renderBakor(decoded, orientation);
    } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
      return null;
    } finally {
      if (decoded != null) decoded.recycle();
    }
  }

  private static int readExifOrientation(ContentResolver resolver, Uri uri) {
    try (InputStream in = resolver.openInputStream(uri)) {
      if (in == null) return WallpaperPolicy.EXIF_NORMAL;
      ExifInterface exif = new ExifInterface(in);
      return exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, WallpaperPolicy.EXIF_NORMAL);
    } catch (IOException | RuntimeException ignored) {
      return WallpaperPolicy.EXIF_NORMAL;
    }
  }

  /** Single-pass EXIF orientation and centered cover-crop onto an opaque 1920x1080 bitmap. */
  private static Bitmap renderBakor(Bitmap source, int orientation) {
    int srcW = source.getWidth();
    int srcH = source.getHeight();
    boolean swapped = WallpaperPolicy.swapsAxes(orientation);
    int orientedW = swapped ? srcH : srcW;
    int orientedH = swapped ? srcW : srcH;
    float scale = WallpaperPolicy.coverScale(orientedW, orientedH, Board.SCREEN_W, Board.SCREEN_H);

    Matrix matrix = new Matrix();
    matrix.postTranslate(-srcW * 0.5f, -srcH * 0.5f);
    int degrees = WallpaperPolicy.rotationDegrees(orientation);
    if (degrees != 0) matrix.postRotate(degrees);
    if (WallpaperPolicy.flipHorizontal(orientation)) matrix.postScale(-1f, 1f);
    if (WallpaperPolicy.flipVertical(orientation)) matrix.postScale(1f, -1f);
    matrix.postScale(scale, scale);
    matrix.postTranslate(Board.SCREEN_W * 0.5f, Board.SCREEN_H * 0.5f);

    Bitmap target = Bitmap.createBitmap(Board.SCREEN_W, Board.SCREEN_H, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(target);
    canvas.drawColor(FILL_COLOR);
    Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    canvas.drawBitmap(source, matrix, paint);
    return target;
  }

  private static boolean saveAtomically(Context context, Bitmap normalized) {
    File target = file(context);
    File dir = target.getParentFile();
    if (dir == null || (!dir.exists() && !dir.mkdirs() && !dir.isDirectory())) return false;
    File temp = tempFile(context);
    boolean written = false;
    try (FileOutputStream out = new FileOutputStream(temp)) {
      written = normalized.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out);
      if (written) {
        out.flush();
        try {
          out.getFD().sync();
        } catch (IOException ignored) {
          // Best-effort fsync; flush already completed.
        }
      }
    } catch (IOException | RuntimeException ignored) {
      written = false;
    }
    if (!written || temp.length() <= 0) {
      deleteQuietly(temp);
      return false;
    }
    try {
      try {
        Files.move(
            temp.toPath(),
            target.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException fallback) {
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
      return true;
    } catch (IOException | RuntimeException ignored) {
      deleteQuietly(temp);
      return false;
    }
  }

  private static void deleteQuietly(File target) {
    if (target != null && target.exists()) {
      //noinspection ResultOfMethodCallIgnored
      target.delete();
    }
  }

  private CustomWallpaper() {}
}
