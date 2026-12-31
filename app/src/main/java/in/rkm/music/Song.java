package in.rkm.music;

import static android.provider.MediaStore.Audio.Media.*;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import java.text.Collator;
import java.util.*;

final class Song {
  final String title, artist, album;
  final Uri uri;
  final long duration, version;

  Song(Uri u, String name, String who, String record, long length, long stamp) {
    uri = u;
    title = name;
    artist = clean(who, "Unknown artist");
    album = clean(record, "");
    duration = Math.max(0, length);
    version = stamp;
  }

  static String clean(String value, String fallback) {
    return value == null || value.trim().isEmpty() || "<unknown>".equalsIgnoreCase(value.trim())
        ? fallback
        : value.trim();
  }

  static String name(String title, String file) {
    return clean(title, clean(file, "Untitled").replaceFirst("\\.[^.]+$", ""));
  }

  String artKey() {
    return uri.toString() + "@" + version;
  }

  static String clock(long ms) {
    long sec = Math.max(0, ms / 1000);
    return sec >= 3600
        ? String.format(Locale.ROOT, "%d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60)
        : String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60);
  }

  static boolean mp3(String file) {
    return file != null
        && file.length() > 4
        && file.regionMatches(true, file.length() - 4, ".mp3", 0, 4);
  }

  static String permission() {
    return Build.VERSION.SDK_INT >= 33
        ? android.Manifest.permission.READ_MEDIA_AUDIO
        : android.Manifest.permission.READ_EXTERNAL_STORAGE;
  }

  static List<Song> scan(Context c) {
    ArrayList<Song> result = new ArrayList<>();
    String[] columns = {_ID, TITLE, DISPLAY_NAME, ARTIST, ALBUM, DURATION, DATE_MODIFIED};
    // External includes the phone's shared storage and attached SD cards.
    String selection =
        IS_MUSIC
            + "!=0 AND "
            + IS_RINGTONE
            + "=0 AND "
            + IS_NOTIFICATION
            + "=0 AND "
            + IS_ALARM
            + "=0";
    if (Build.VERSION.SDK_INT >= 29) selection += " AND is_pending=0";
    if (Build.VERSION.SDK_INT >= 30) selection += " AND is_trashed=0";
    try (Cursor q =
        c.getContentResolver().query(EXTERNAL_CONTENT_URI, columns, selection, null, null)) {
      if (q == null) throw new IllegalStateException("Media library unavailable");
      while (q.moveToNext()) {
        if (!mp3(q.getString(2))) continue;
        result.add(
            new Song(
                ContentUris.withAppendedId(EXTERNAL_CONTENT_URI, q.getLong(0)),
                name(q.getString(1), q.getString(2)),
                q.getString(3),
                q.getString(4),
                q.getLong(5),
                q.getLong(6)));
      }
    }
    Collator collator = Collator.getInstance();
    collator.setStrength(Collator.PRIMARY);
    result.sort(
        (a, b) -> {
          int r = collator.compare(a.title, b.title);
          return r != 0 ? r : collator.compare(a.artist, b.artist);
        });
    return result;
  }
}
