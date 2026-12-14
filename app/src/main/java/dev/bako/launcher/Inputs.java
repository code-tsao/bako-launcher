package dev.bako.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.media.tv.*;
import android.net.Uri;
import android.os.Build;
import java.util.*;
import java.util.regex.*;

/** Uses public channel intents only, scoped to Sony's TV player. No synthetic remote keys. */
final class Inputs {
  static final class Source {
    final int port;
    final Intent intent;

    Source(int number, Intent i) {
      port = number;
      intent = i;
    }
  }

  static List<Source> find(Context context) {
    TreeMap<Integer, Source> found = new TreeMap<>();
    final Pattern sony =
        Pattern.compile(
            "com[.]sony[.]dtv[.]tvinput[.]external/[.]ExternalTvInputService/HW([2-5])");
    try {
      TvInputManager manager = (TvInputManager) context.getSystemService(Context.TV_INPUT_SERVICE);
      if (manager != null)
        for (TvInputInfo info : manager.getTvInputList()) {
          if (info.getType() != TvInputInfo.TYPE_HDMI || info.getParentId() != null) continue;
          Matcher id = sony.matcher(info.getId());
          if (!id.matches()) continue;
          int port = Integer.parseInt(id.group(1)) - 1;
          if (!"BRAVIA_VH1_CN".equals(Build.PRODUCT)) {
            String label = String.valueOf(info.loadLabel(context));
            Matcher parsed = Pattern.compile("(?i)HDMI\\s*([1-4])").matcher(label);
            if (!parsed.find()) continue;
            port = Integer.parseInt(parsed.group(1));
          }
          Uri uri = TvContract.buildChannelUriForPassthroughInput(info.getId());
          Intent request =
              new Intent(Intent.ACTION_VIEW)
                  .setPackage(Catalog.TV)
                  .setDataAndType(uri, TvContract.Channels.CONTENT_ITEM_TYPE)
                  .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
          ResolveInfo target = context.getPackageManager().resolveActivity(request, 0);
          if (target != null
              && target.activityInfo.exported
              && Catalog.TV.equals(target.activityInfo.packageName))
            found.put(port, new Source(port, request));
        }
    } catch (RuntimeException ignored) {
    }
    return new ArrayList<>(found.values());
  }

  private Inputs() {}
}
