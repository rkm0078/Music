package in.rkm.music;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public class Main extends Screen {
  static final int MUTED = 0xff9b9fa4;
  static final ExecutorService scanner = Executors.newSingleThreadExecutor();
  final Handler handler = new Handler(Looper.getMainLooper());
  List<Song> songs = Collections.emptyList();
  Player player;
  boolean bound, started, watching, busy, failed, full, dragging, pendingOpen;
  String last = "", displayed = "";
  int scanId, listPos, listTop;
  ListView list;
  BaseAdapter adapter;
  LinearLayout mini;
  ProgressBar miniProgress;
  TextView miniTitle, miniArtist, title, artist, now, end;
  ImageView miniCover, miniPlay, art, play, repeat, shuffle;
  SeekBar progress;
  final Runnable reload = this::scan;
  final ContentObserver observer =
      new ContentObserver(handler) {
        public void onChange(boolean self) {
          handler.removeCallbacks(reload);
          handler.postDelayed(reload, 650);
        }
      };
  final ServiceConnection connection =
      new ServiceConnection() {
        public void onServiceConnected(ComponentName name, IBinder b) {
          if (!(b instanceof Player.Connection)) return;
          if (!started) return;
          player = ((Player.Connection) b).get();
          player.changed = Main.this::update;
          if (!allowed(Song.permission()) && song() != null) player.stopPlayback();
          if (!busy && !failed && allowed(Song.permission())) reconcile();
          if (pendingOpen && song() != null) showPlayer();
          else update();
          pendingOpen = false;
        }

        public void onServiceDisconnected(ComponentName n) {
          player = null;
          if (started) library();
        }
      };

  Song song() {
    return player == null ? null : player.queue.current();
  }

  protected void onCreate(Bundle state) {
    super.onCreate(state);
    setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
    pendingOpen =
        state != null ? state.getBoolean("player") : "player".equals(getIntent().getAction());
    if (state != null) {
      listPos = state.getInt("first");
      listTop = state.getInt("offset");
    }
    if (Build.VERSION.SDK_INT >= 33)
      getOnBackInvokedDispatcher()
          .registerOnBackInvokedCallback(
              android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
              () -> {
                if (full) library();
                else finishAfterTransition();
              });
    busy = allowed(Song.permission());
    library();
  }

  protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    setIntent(i);
    if ("player".equals(i.getAction())) {
      if (song() != null) showPlayer();
      else pendingOpen = true;
    }
  }

  protected void onSaveInstanceState(Bundle out) {
    saveScroll();
    out.putBoolean("player", full);
    out.putInt("first", listPos);
    out.putInt("offset", listTop);
    super.onSaveInstanceState(out);
  }

  public void onBackPressed() {
    if (full) library();
    else super.onBackPressed();
  }

  protected void onStart() {
    super.onStart();
    started = true;
    bound = bindService(new Intent(this, Player.class), connection, BIND_AUTO_CREATE);
    scan();
    handler.post(tick);
  }

  protected void onStop() {
    started = false;
    scanId++;
    handler.removeCallbacksAndMessages(null);
    if (watching) {
      getContentResolver().unregisterContentObserver(observer);
      watching = false;
    }
    if (player != null) player.changed = null;
    if (bound) unbindService(connection);
    pendingOpen = full;
    bound = false;
    player = null;
    super.onStop();
  }

  void scan() {
    if (!started) return;
    int token = ++scanId;
    if (!allowed(Song.permission())) {
      songs = Collections.emptyList();
      busy = failed = false;
      if (player != null && song() != null) player.stopPlayback();
      library();
      return;
    }
    if (!watching)
      try {
        getContentResolver()
            .registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer);
        watching = true;
      } catch (RuntimeException ignored) {
      }
    if (songs.isEmpty() && !full) {
      busy = true;
      library();
    }
    Context app = getApplicationContext();
    scanner.execute(
        () -> {
          try {
            List<Song> result = Song.scan(app);
            handler.post(() -> received(token, result, false));
          } catch (RuntimeException error) {
            handler.post(() -> received(token, Collections.emptyList(), true));
          }
        });
  }

  void received(int token, List<Song> result, boolean error) {
    if (!started || scanId != token) return;
    failed = error;
    busy = false;
    if (!error) {
      songs = result;
      if (player != null) reconcile();
    }
    if (!full || song() == null && !pendingOpen) library();
  }

  void reconcile() {
    Song current = song();
    if (current == null) return;
    int found = -1;
    boolean same = player.queue.songs.size() == songs.size();
    for (int i = 0; i < songs.size(); i++) {
      if (songs.get(i).uri.equals(current.uri)) found = i;
      if (same && !songs.get(i).artKey().equals(player.queue.songs.get(i).artKey())) same = false;
    }
    if (found < 0) player.stopPlayback();
    else if (!same) player.queue.replace(songs, found);
  }

  void grant() {
    if (allowed(Song.permission())) {
      scan();
      return;
    }
    if (prefs.getBoolean("asked", false)
        && !shouldShowRequestPermissionRationale(Song.permission())) {
      launch(
          new Intent(
              Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
              Uri.parse("package:" + getPackageName())));
    } else {
      prefs.edit().putBoolean("asked", true).apply();
      requestPermissions(new String[] {Song.permission()}, 17);
    }
  }

  public void onRequestPermissionsResult(int req, String[] names, int[] grants) {
    super.onRequestPermissionsResult(req, names, grants);
    if (req == 17) scan();
  }

  void saveScroll() {
    if (!full && list != null && list.getChildCount() > 0) {
      listPos = list.getFirstVisiblePosition();
      listTop = list.getChildAt(0).getTop();
    }
  }

  void library() {
    saveScroll();
    full = dragging = false;
    list = null;
    adapter = null;
    mini = null;
    last = "";
    displayed = "";
    root.removeAllViews();
    LinearLayout top = put(root, box(false), F, 92);
    inset(top, 21, 0);
    LinearLayout heading = put(top, box(true), 0, W, 1);
    TextView h = put(heading, line("Music", 34, WHITE), F, W);
    h.setTypeface(Typeface.create("sans-serif-medium", 0));
    if (!songs.isEmpty()) {
      gap(heading, 4);
      put(heading, line(songs.size() == 1 ? "1 song" : songs.size() + " songs", 14, MUTED), F, W);
      ImageView random = put(top, icon(R.drawable.shuffle, accent, 13), 50, 50);
      random.setContentDescription("Shuffle all");
      outline(random, accent);
      tap(random, () -> start(new Random().nextInt(songs.size()), true));
    }
    if (songs.isEmpty()) {
      empty();
      return;
    }
    list = put(root, new ListView(this), F, 0, 1);
    list.setDivider(null);
    list.setCacheColorHint(0);
    list.setVerticalScrollBarEnabled(false);
    list.setPadding(0, dp(4), 0, dp(10));
    list.setClipToPadding(false);
    list.setSelector(android.R.color.transparent);
    adapter =
        new BaseAdapter() {
          public int getCount() {
            return songs.size();
          }

          public Song getItem(int i) {
            return songs.get(i);
          }

          public long getItemId(int i) {
            return i;
          }

          public View getView(int i, View recycled, ViewGroup parent) {
            Row row = recycled == null ? new Row() : (Row) recycled.getTag();
            row.bind(songs.get(i));
            return row.view;
          }
        };
    list.setAdapter(adapter);
    list.setOnItemClickListener((p, v, i, id) -> start(i, false));
    if (listPos != 0 || listTop != 0)
      list.setSelectionFromTop(listPos, listTop - list.getPaddingTop());
    buildMini();
    update();
  }

  final class Row {
    LinearLayout view = box(false);
    ImageView cover, levels;
    TextView name, author, duration;

    Row() {
      view.setTag(this);
      inset(view, 21, 10);
      view.setBackground(
          new RippleDrawable(
              ColorStateList.valueOf(0x22ffffff), null, new ColorDrawable(Color.BLACK)));
      cover = put(view, new ImageView(Main.this), 53, 53);
      LinearLayout middle = put(view, box(true), 0, W, 1);
      inset(middle, 15, 0);
      name = put(middle, line("", 17, WHITE), F, W);
      gap(middle, 5);
      author = put(middle, line("", 14, MUTED), F, W);
      duration = put(view, line("", 13, MUTED), W, W);
      levels = put(view, icon(R.drawable.music, accent, 1), 24, 24);
    }

    void bind(Song s) {
      boolean active = song() != null && song().uri.equals(s.uri);
      boolean playing = active && player.wantPlay;
      name.setText(s.title);
      name.setTextColor(active ? accent : WHITE);
      author.setText(s.artist);
      duration.setText(Song.clock(s.duration));
      duration.setVisibility(playing ? View.GONE : View.VISIBLE);
      levels.setVisibility(playing ? View.VISIBLE : View.GONE);
      if (!s.artKey().equals(cover.getTag())) Art.bind(cover, s, 160);
    }
  }

  void start(int i, boolean random) {
    if (i < 0 || i >= songs.size()) return;
    if (player == null) {
      toast("Player is starting. Tap again.");
      return;
    }
    if (!random && song() != null && song().uri.equals(songs.get(i).uri)) {
      if (!player.wantPlay) player.resume();
    } else {
      if (random) player.queue.shuffle = true;
      player.play(songs, i);
    }
    showPlayer();
  }

  void empty() {
    boolean denied = !allowed(Song.permission());
    boolean settings =
        denied
            && prefs.getBoolean("asked", false)
            && !shouldShowRequestPermissionRationale(Song.permission());
    ScrollView sc = put(root, new ScrollView(this), F, 0, 1);
    sc.setFillViewport(true);
    LinearLayout middle = box(true);
    sc.addView(middle, new ScrollView.LayoutParams(F, W));
    middle.setGravity(Gravity.CENTER);
    middle.setPadding(dp(30), dp(18), dp(30), dp(88));
    put(
        middle,
        new View(this) {
          final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

          protected void onDraw(Canvas c) {
            float center = getWidth() / 2f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1));
            for (int i = 0; i < 6; i++) {
              p.setColor(accent);
              p.setAlpha(38 + i * 15);
              c.drawCircle(center, center, center - dp(1 + 6 * i), p);
            }
            Drawable d = getDrawable(R.drawable.music);
            d.setTint(accent);
            d.setBounds(dp(57), dp(56), dp(105), dp(104));
            d.draw(c);
          }
        },
        160,
        160);
    gap(middle, 32);
    String title =
        denied
            ? "Your music"
            : busy ? "Finding songs…" : failed ? "Library unavailable" : "No MP3 songs found";
    TextView t = put(middle, txt(title, 24, WHITE), F, W);
    t.setGravity(Gravity.CENTER);
    gap(middle, 12);
    String body =
        denied
            ? (settings
                ? "Allow audio access in App info to show MP3 songs stored on this device."
                : "Allow audio access to play the MP3 songs stored on this device.")
            : busy
                ? ""
                : failed
                    ? "Check audio access and try again."
                    : "Save MP3 files in your Music folder, then refresh.";
    TextView hint = put(middle, txt(body, 16, MUTED), F, W);
    hint.setGravity(Gravity.CENTER);
    hint.setLineSpacing(dp(4), 1);
    if (!busy) {
      gap(middle, 28);
      pill(
          middle,
          denied ? (settings ? "Open settings" : "Allow access") : "Refresh",
          accent,
          this::grant);
    }
  }

  void buildMini() {
    mini = put(root, box(true), F, W);
    miniProgress =
        put(mini, new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal), F, 2);
    miniProgress.setMax(1000);
    miniProgress.setProgressTintList(ColorStateList.valueOf(accent));
    LinearLayout row = put(mini, box(false), F, 82);
    inset(row, 14, 0);
    LinearLayout left = put(row, box(false), 0, F, 1);
    inset(left, 6, 0);
    miniCover = put(left, new ImageView(this), 48, 48);
    LinearLayout details = put(left, box(true), 0, W, 1);
    inset(details, 13, 0);
    miniTitle = put(details, line("", 16, WHITE), F, W);
    gap(details, 4);
    miniArtist = put(details, line("", 13, MUTED), F, W);
    tap(left, this::showPlayer);
    miniPlay = action(row, R.drawable.play, "Play", accent, this::toggle);
    action(row, R.drawable.next, "Next song", WHITE, () -> skip(1));
  }

  void toggle() {
    if (player != null) player.toggle();
  }

  void skip(int n) {
    if (player != null) player.skip(n);
  }

  void showPlayer() {
    if (song() == null) return;
    saveScroll();
    full = true;
    dragging = false;
    displayed = "";
    list = null;
    adapter = null;
    mini = null;
    root.removeAllViews();
    LinearLayout header = put(root, box(false), F, 62);
    inset(header, 9, 0);
    action(header, R.drawable.down, "Show songs", WHITE, this::library);
    TextView label = put(header, center("Now playing", 16, WHITE), 0, F, 1);
    put(header, new Space(this), 48, 1);
    boolean wide =
        getResources().getConfiguration().screenWidthDp
            > getResources().getConfiguration().screenHeightDp;
    LinearLayout body = put(root, box(!wide), F, 0, 1);
    inset(body, wide ? 12 : 20, 0);
    FrameLayout holder = put(body, new FrameLayout(this), wide ? 0 : F, wide ? F : 0, 1);
    art =
        new ImageView(this) {
          @Override
          protected void onMeasure(int w, int h) {
            int side =
                Math.max(
                    1,
                    Math.min(
                        dp(440),
                        Math.min(
                            MeasureSpec.getSize(w) - dp(14), MeasureSpec.getSize(h) - dp(22))));
            int spec = MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY);
            super.onMeasure(spec, spec);
          }
        };
    holder.addView(art, new FrameLayout.LayoutParams(F, F, Gravity.CENTER));
    LinearLayout lower = put(body, box(true), wide ? 0 : F, wide ? F : W, wide ? 1.35f : 0);
    lower.setGravity(Gravity.CENTER);
    gap(lower, wide ? 4 : 22);
    title = put(lower, center("", wide ? 22 : 27, WHITE), F, W);
    title.setTypeface(Typeface.create("sans-serif-medium", 0));
    title.setMaxLines(2);
    gap(lower, 7);
    artist = put(lower, center("", 16, MUTED), F, W);
    gap(lower, wide ? 10 : 26);
    progress = put(lower, new SeekBar(this), F, 38);
    progress.setMax(10000);
    inset(progress, 11, 0);
    progress.setProgressTintList(ColorStateList.valueOf(accent));
    progress.setThumbTintList(ColorStateList.valueOf(accent));
    progress.setContentDescription("Playback position");
    LinearLayout labels = put(lower, box(false), F, 21);
    inset(labels, 9, 0);
    now = put(labels, line("0:00", 13, MUTED), 0, F, 1);
    end = put(labels, line("", 13, MUTED), W, F);
    progress.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onStartTrackingTouch(SeekBar b) {
            dragging = true;
          }

          public void onProgressChanged(SeekBar b, int value, boolean user) {
            if (user && player != null) {
              long at = player.length * value / 10000;
              now.setText(Song.clock(at));
              if (!dragging) player.seek(at);
            }
          }

          public void onStopTrackingTouch(SeekBar b) {
            if (player != null) player.seek(player.length * b.getProgress() / 10000);
            dragging = false;
          }
        });
    gap(lower, wide ? 8 : 22);
    LinearLayout controls = put(lower, box(false), F, 78);
    controls.setGravity(Gravity.CENTER);
    shuffle =
        action(
            controls,
            R.drawable.shuffle,
            "Shuffle",
            WHITE,
            () -> {
              if (player != null) {
                player.queue.toggleShuffle();
                update();
              }
            });
    spring(controls);
    ImageView prev = action(controls, R.drawable.prev, "Previous song", WHITE, () -> skip(-1));
    inset(prev, 5, 5);
    spring(controls);
    play = circle(controls, R.drawable.play, "Play", accent, this::toggle);
    spring(controls);
    ImageView next = action(controls, R.drawable.next, "Next song", WHITE, () -> skip(1));
    inset(next, 5, 5);
    spring(controls);
    repeat =
        action(
            controls,
            R.drawable.repeat_one,
            "Repeat one",
            WHITE,
            () -> {
              if (player != null) {
                player.queue.repeat = !player.queue.repeat;
                update();
              }
            });
    gap(lower, wide ? 6 : 38);
    update();
  }

  void mode(ImageView v, boolean active, String name) {
    v.setSelected(active);
    v.setColorFilter(active ? accent : MUTED);
    v.setContentDescription(name);
    if (Build.VERSION.SDK_INT >= 30) v.setStateDescription(active ? "On" : "Off");
  }

  void update() {
    if (!started) return;
    Song s = song();
    if (full && s == null) {
      library();
      return;
    }
    if (!full && mini == null) return;
    if (!full) {
      mini.setVisibility(s == null ? View.GONE : View.VISIBLE);
      String key = s == null ? "" : s.artKey() + player.wantPlay;
      if (!key.equals(last)) {
        last = key;
        adapter.notifyDataSetChanged();
      }
    }
    if (s == null) {
      displayed = "";
      return;
    }
    if (!displayed.equals(s.artKey())) {
      displayed = s.artKey();
      (full ? title : miniTitle).setText(s.title);
      (full ? artist : miniArtist).setText(s.artist);
      Art.bind(full ? art : miniCover, s, full ? 900 : 160);
    }
    ImageView button = full ? play : miniPlay;
    button.setImageResource(player.wantPlay ? R.drawable.pause : R.drawable.play);
    button.setContentDescription(player.wantPlay ? "Pause" : "Play");
    if (full) {
      mode(shuffle, player.queue.shuffle, "Shuffle");
      mode(repeat, player.queue.repeat, "Repeat one");
      end.setText(Song.clock(player.length));
    }
    timing();
  }

  void timing() {
    if (player == null || song() == null || dragging) return;
    long pos = player.position(), len = Math.max(1, player.length);
    if (full) {
      progress.setProgress((int) (pos * 10000 / len));
      now.setText(Song.clock(pos));
    } else if (mini != null) miniProgress.setProgress((int) (pos * 1000 / len));
  }

  final Runnable tick =
      new Runnable() {
        public void run() {
          if (!started) return;
          timing();
          handler.postDelayed(this, player != null && player.playing ? 350 : 950);
        }
      };
}
