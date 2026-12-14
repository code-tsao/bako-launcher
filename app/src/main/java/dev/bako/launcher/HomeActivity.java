package dev.bako.launcher;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.util.*;
import java.util.concurrent.*;

public final class HomeActivity extends Activity {
  private static final int REQUEST_PICK_WALLPAPER = 1001;
  private Board board;
  private final ExecutorService worker = Executors.newFixedThreadPool(2);
  private final ExecutorService wallpaperWorker = Executors.newSingleThreadExecutor();
  private volatile int generation;
  private boolean here;
  private final BroadcastReceiver ticks =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent i) {
          board.tick();
        }
      };
  private final BroadcastReceiver packages =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent i) {
          if (Intent.ACTION_PACKAGE_REMOVED.equals(i.getAction())
              && i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return;
          reload();
        }
      };

  private void immersive() {
    getWindow()
        .getDecorView()
        .setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
  }

  @Override
  protected void onCreate(Bundle saved) {
    super.onCreate(saved);
    immersive();
    FrameLayout holder = new FrameLayout(this);
    holder.setBackgroundColor(0xFF080F1C);
    holder.setClipChildren(false);
    board =
        new Board(
            this,
            new Board.Host() {
              @Override
              public void start(Intent intent) {
                open(intent);
              }

              @Override
              public void decode(Board target, int theme, long version, int request) {
                Context appContext = getApplicationContext();
                wallpaperWorker.execute(
                    () -> {
                      Backdrop.Frame frame = Backdrop.load(appContext, theme, version);
                      runOnUiThread(
                          () -> {
                            if (!isDestroyed()) target.decoded(theme, version, request, frame);
                          });
                    });
              }

              @Override
              public void analyze(
                  Board target, Catalog.Entry entry, android.graphics.Bitmap artwork) {
                worker.execute(
                    () -> {
                      FocusPalette palette = Backdrop.artwork(artwork);
                      runOnUiThread(
                          () -> {
                            if (!isDestroyed()) target.analyzed(entry, palette);
                          });
                    });
              }

              @Override
              public void pickWallpaper(Board target) {
                launchWallpaperPicker(target);
              }

              @Override
              public void importWallpaper(Board target, Uri uri, long nextVersion, int request) {
                Context appContext = getApplicationContext();
                wallpaperWorker.execute(
                    () -> {
                      CustomWallpaper.Imported imported =
                          CustomWallpaper.importUri(appContext, uri, nextVersion);
                      Backdrop.Frame frame =
                          imported == null
                              ? null
                              : Backdrop.prepareCustom(imported.bitmap, imported.stamp);
                      runOnUiThread(
                          () -> {
                            if (!isDestroyed())
                              target.wallpaperImported(request, nextVersion, frame);
                          });
                    });
              }

              @Override
              public void removeCustomWallpaper(Board target) {
                Context appContext = getApplicationContext();
                wallpaperWorker.execute(
                    () -> {
                      CustomWallpaper.delete(appContext);
                      Backdrop.invalidateCustom();
                    });
              }

              @Override
              public void toast(String message) {
                if (!isDestroyed())
                  Toast.makeText(HomeActivity.this, message, Toast.LENGTH_SHORT).show();
              }

              @Override
              public void leavePreview() {
                Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
                ComponentName target = home.resolveActivity(getPackageManager());
                if (target != null && !getPackageName().equals(target.getPackageName())) finish();
              }
            });
    board.setPivotX(0);
    board.setPivotY(0);
    holder.addView(board, new FrameLayout.LayoutParams(1920, 1080));
    holder.addOnLayoutChangeListener(
        (v, l, t, r, b, ol, ot, or, ob) -> {
          float s = Math.min((r - l) / 1920f, (b - t) / 1080f);
          board.setScaleX(s);
          board.setScaleY(s);
          board.setTranslationX(((r - l) - 1920 * s) * .5f);
          board.setTranslationY(((b - t) - 1080 * s) * .5f);
        });
    setContentView(holder);
  }

  private void launchWallpaperPicker(Board target) {
    Intent[] candidates = {
      CustomWallpaper.documentPickerIntent(),
      CustomWallpaper.contentPickerIntent(),
      CustomWallpaper.broadContentPickerIntent()
    };
    PackageManager pm = getPackageManager();
    for (Intent candidate : candidates) {
      Intent picker = CustomWallpaper.resolvePicker(pm, candidate);
      if (picker == null) continue;
      try {
        startActivityForResult(picker, REQUEST_PICK_WALLPAPER);
        return;
      } catch (ActivityNotFoundException | SecurityException ignored) {
        // Try the next picker fallback.
      }
    }
    target.pickerUnavailable();
  }

  @Override
  protected void onActivityResult(int requestCode, int resultCode, Intent data) {
    super.onActivityResult(requestCode, resultCode, data);
    if (requestCode != REQUEST_PICK_WALLPAPER || board == null) return;
    Uri uri = resultCode == RESULT_OK && data != null ? data.getData() : null;
    if (uri == null) {
      board.pickerCancelled();
      return;
    }
    board.startWallpaperImport(uri);
  }

  private void open(Intent i) {
    try {
      startActivity(i);
    } catch (ActivityNotFoundException | SecurityException | IllegalArgumentException ex) {
      Toast.makeText(this, board.s("此操作在电视上不可用", "Unavailable on this TV"), Toast.LENGTH_SHORT)
          .show();
      if (i.hasCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
          || i.hasCategory(Intent.CATEGORY_LAUNCHER)) reload();
    }
  }

  @Override
  public void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    setIntent(intent);
    if (intent.hasCategory(Intent.CATEGORY_HOME)) board.goHome();
  }

  @Override
  protected void onStart() {
    super.onStart();
    here = true;
    IntentFilter clock = new IntentFilter(Intent.ACTION_TIME_TICK);
    clock.addAction(Intent.ACTION_TIME_CHANGED);
    clock.addAction(Intent.ACTION_TIMEZONE_CHANGED);
    clock.addAction(Intent.ACTION_DATE_CHANGED);
    registerReceiver(ticks, clock);
    IntentFilter changes = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
    changes.addAction(Intent.ACTION_PACKAGE_REMOVED);
    changes.addAction(Intent.ACTION_PACKAGE_CHANGED);
    changes.addAction(Intent.ACTION_PACKAGE_REPLACED);
    changes.addDataScheme("package");
    registerReceiver(packages, changes);
    board.refreshBackground();
    reload();
  }

  private void reload() {
    int token = ++generation;
    Context context = getApplicationContext();
    worker.execute(
        () -> {
          List<Catalog.Entry> list;
          try {
            list = Catalog.scan(context);
          } catch (RuntimeException failure) {
            runOnUiThread(
                () -> {
                  if (here && token == generation) board.emptyFallback();
                });
            return;
          }
          List<Inputs.Source> inputs = Inputs.find(context);
          runOnUiThread(
              () -> {
                if (!here || token != generation) return;
                board.install(list, inputs);
                List<Catalog.Entry> queue = board.missingArt();
                if (!queue.isEmpty())
                  worker.execute(
                      () -> {
                        for (Catalog.Entry e : queue) {
                          if (Thread.currentThread().isInterrupted() || token != generation) return;
                          Catalog.Artwork art = Catalog.load(context, e);
                          runOnUiThread(
                              () -> {
                                if (here && token == generation) board.artReady(e, art);
                              });
                        }
                      });
              });
        });
  }

  @Override
  public boolean dispatchKeyEvent(KeyEvent event) {
    return (board != null && board.handle(event)) || super.dispatchKeyEvent(event);
  }

  @Override
  public void onBackPressed() {
    board.back();
  }

  @Override
  public void onWindowFocusChanged(boolean hasFocus) {
    super.onWindowFocusChanged(hasFocus);
    if (board == null) return;
    if (hasFocus) {
      immersive();
      board.restoreFocus();
    } else board.cancelKey();
  }

  @Override
  protected void onPause() {
    board.pauseMotion();
    super.onPause();
  }

  @Override
  protected void onStop() {
    here = false;
    generation++;
    unregisterReceiver(ticks);
    unregisterReceiver(packages);
    super.onStop();
  }

  @Override
  public void onTrimMemory(int level) {
    super.onTrimMemory(level);
    if (!here && board != null && level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) board.trim();
  }

  @Override
  protected void onDestroy() {
    generation++;
    worker.shutdownNow();
    wallpaperWorker.shutdown();
    super.onDestroy();
  }
}
