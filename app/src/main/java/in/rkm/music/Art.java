package in.rkm.music;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.MediaMetadataRetriever;
import android.os.*;
import android.util.*;
import android.view.*;
import android.widget.ImageView;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

final class Art {
  static final LruCache<String, Bitmap> cache =
      new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        protected int sizeOf(String k, Bitmap b) {
          return b.getByteCount();
        }
      };
  static final ExecutorService worker = Executors.newFixedThreadPool(2);
  static final Handler ui = new Handler(Looper.getMainLooper());

  static Bitmap decode(Context c, Song s, int pixels) {
    if (Build.VERSION.SDK_INT >= 29) {
      try {
        return c.getContentResolver().loadThumbnail(s.uri, new Size(pixels, pixels), null);
      } catch (Exception ignored) {
      }
    }
    MediaMetadataRetriever retriever = new MediaMetadataRetriever();
    try {
      retriever.setDataSource(c, s.uri);
      byte[] art = retriever.getEmbeddedPicture();
      if (art == null || art.length == 0) return null;
      BitmapFactory.Options opt = new BitmapFactory.Options();
      opt.inJustDecodeBounds = true;
      BitmapFactory.decodeByteArray(art, 0, art.length, opt);
      if (opt.outHeight < 1 || opt.outWidth < 1) return null;
      opt.inJustDecodeBounds = false;
      opt.inSampleSize = 1;
      while (Math.max(opt.outHeight, opt.outWidth) / opt.inSampleSize > pixels * 1.4f)
        opt.inSampleSize *= 2;
      return BitmapFactory.decodeByteArray(art, 0, art.length, opt);
    } catch (Exception ignored) {
      return null;
    } finally {
      try {
        retriever.release();
      } catch (Exception ignored) {
      }
    }
  }

  static void get(Context c, Song s, int size, Consumer<Bitmap> callback) {
    String k = s.artKey() + "/" + size;
    Bitmap ready = cache.get(k);
    if (ready != null) {
      callback.accept(ready);
      return;
    }
    Context app = c.getApplicationContext();
    worker.execute(
        () -> {
          Bitmap b = cache.get(k);
          if (b == null) {
            try {
              b = decode(app, s, size);
            } catch (OutOfMemoryError e) {
              cache.evictAll();
            }
            if (b == null) b = fallback(s, size);
            cache.put(k, b);
          }
          Bitmap result = b;
          ui.post(() -> callback.accept(result));
        });
  }

  static void bind(ImageView v, Song s, int size) {
    v.setTag(s.artKey());
    v.setImageDrawable(null);
    v.setScaleType(ImageView.ScaleType.CENTER_CROP);
    GradientDrawable shape = new GradientDrawable();
    shape.setColor(0xff17191a);
    shape.setCornerRadius(v.getResources().getDisplayMetrics().density * (size > 200 ? 20 : 10));
    v.setBackground(shape);
    v.setClipToOutline(true);
    get(
        v.getContext(),
        s,
        size,
        b -> {
          if (s.artKey().equals(v.getTag())) v.setImageBitmap(b);
        });
  }

  // Original colored record sleeves for tracks without embedded art.
  static Bitmap fallback(Song s, int size) {
    int[][] palettes = {
      {0xff170e1c, 0xff853044, 0xffff9c75},
      {0xff120e11, 0xffad2529, 0xffffb395},
      {0xff130c14, 0xffb72137, 0xffff7954},
      {0xff1c0f10, 0xff8a281c, 0xffffb359},
      {0xff210e1a, 0xff902047, 0xffff98a2},
      {0xff100e14, 0xff553238, 0xfffe6a69}
    };
    int seed = (s.album.isEmpty() ? s.title : s.album + s.artist).hashCode();
    int[] colors = palettes[Math.floorMod(seed, palettes.length)];
    Random random = new Random(seed);
    Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(out);
    canvas.scale(size / 400f, size / 400f);
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    p.setShader(new LinearGradient(65, 0, 240, 335, colors, null, Shader.TileMode.CLAMP));
    canvas.drawRect(0, 0, 400, 400, p);
    p.setShader(null);
    p.setColor(0xafffffff);
    for (int i = 0; i < 55; i++)
      canvas.drawCircle(random.nextInt(400), random.nextInt(205), random.nextFloat() * 1.15f, p);
    float x = 95 + random.nextInt(210), y = 125 + random.nextInt(67), r = 48 + random.nextInt(34);
    p.setShader(
        new LinearGradient(x, y - r, x, y + r, 0xfffef6d8, colors[2], Shader.TileMode.CLAMP));
    canvas.drawCircle(x, y, r, p);
    p.setShader(null);
    for (int i = 0; i < 5; i++) {
      Path path = new Path();
      path.moveTo(-1, 410);
      double phase = random.nextDouble() * 7;
      for (int j = -1; j < 403; j += 2) {
        float h =
            (float)
                (206
                    + i * 37
                    + 37 * Math.sin(phase + j * .012)
                    + 9 * Math.cos(phase * 2 + j * .031)
                    + 3 * Math.sin(j * .074 + phase));
        path.lineTo(j, h);
      }
      path.lineTo(402, 410);
      path.close();
      p.setColor(colors[0]);
      p.setAlpha(115 + 34 * i);
      canvas.drawPath(path, p);
    }
    return out;
  }
}
