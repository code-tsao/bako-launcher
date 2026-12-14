package dev.bako.launcher;

import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import java.util.*;

/** Public launcher activities only. TV-specific launch intents beat phone fallback entries. */
final class Catalog {
  static final String TV = "com.sony.dtv.tvx";
  static final String[] START = {
    "com.google.android.youtube.tv",
    "com.netflix.ninja",
    "com.xiaodianshi.tv.yst",
    "com.plexapp.android",
    "org.xbmc.kodi"
  };

  static final class Entry {
    final String pkg, name, category;
    final ComponentName component;
    final ResolveInfo info;
    final boolean isTv;
    Bitmap art;
    boolean banner;
    FocusPalette palette;
    boolean analyzing;

    void attach(Artwork image) {
      art = image.bitmap;
      banner = image.wide;
    }

    Entry(PackageManager pm, ResolveInfo i, String cat) {
      info = i;
      category = cat;
      isTv = cat.equals(Intent.CATEGORY_LEANBACK_LAUNCHER);
      pkg = i.activityInfo.packageName;
      component = new ComponentName(pkg, i.activityInfo.name);
      String label = null;
      try {
        CharSequence value = i.loadLabel(pm);
        if (value != null) label = value.toString().trim();
      } catch (RuntimeException ignored) {
      }
      name = label == null || label.isEmpty() ? pkg : label;
    }

    Intent launchIntent() {
      return new Intent(Intent.ACTION_MAIN)
          .addCategory(category)
          .setComponent(component)
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
    }
  }

  static List<Entry> scan(Context context) {
    PackageManager pm = context.getPackageManager();
    Map<String, Entry> found = new LinkedHashMap<>();
    for (String cat : new String[] {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
      for (ResolveInfo ri :
          pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
        ActivityInfo a = ri.activityInfo;
        if (a == null
            || !a.exported
            || !a.enabled
            || !a.applicationInfo.enabled
            || (a.applicationInfo.flags & ApplicationInfo.FLAG_SUSPENDED) != 0
            || (a.permission != null
                && context.checkSelfPermission(a.permission) != PackageManager.PERMISSION_GRANTED)
            || context.getPackageName().equals(a.packageName)
            || found.containsKey(a.packageName)) continue;
        found.put(a.packageName, new Entry(pm, ri, cat));
      }
    }
    List<Entry> list = new ArrayList<>(found.values());
    List<String> order = Arrays.asList(START);
    Collections.sort(
        list,
        (a, b) -> {
          int x = order.indexOf(a.pkg), y = order.indexOf(b.pkg);
          if (x < 0) x = a.isTv ? 100 : 101;
          if (y < 0) y = b.isTv ? 100 : 101;
          return x != y ? Integer.compare(x, y) : a.name.compareToIgnoreCase(b.name);
        });
    return list;
  }

  static final class Artwork {
    final Bitmap bitmap;
    final boolean wide;

    Artwork(Bitmap b, boolean w) {
      bitmap = b;
      wide = w;
    }
  }

  static Artwork load(Context context, Entry app) {
    PackageManager pm = context.getPackageManager();
    Drawable d = null;
    try {
      d = app.info.activityInfo.loadBanner(pm);
      if (d == null) d = app.info.activityInfo.applicationInfo.loadBanner(pm);
    } catch (RuntimeException ignored) {
    }
    boolean wide = d != null && d.getIntrinsicWidth() > d.getIntrinsicHeight() * 1.24;
    if (!wide)
      try {
        d = app.info.loadIcon(pm);
      } catch (RuntimeException ignored) {
        d = null;
      }
    if (d == null) return new Artwork(null, false);
    int w = wide ? 336 : 112, h = wide ? 189 : 112;
    try {
      Bitmap result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
      d.setBounds(0, 0, w, h);
      d.draw(new Canvas(result));
      return new Artwork(result, wide);
    } catch (RuntimeException ignored) {
      return new Artwork(null, false);
    }
  }

  private Catalog() {}
}
