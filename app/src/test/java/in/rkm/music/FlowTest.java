package in.rkm.music;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.content.*;
import android.database.*;
import android.graphics.*;
import android.media.*;
import android.net.*;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import org.robolectric.shadows.util.DataSource;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w360dp-h804dp-xxhdpi")
public class FlowTest {
  Application app;
  static final String[] titles = {
    "Afterlight",
    "Blue Hour",
    "Cirrus",
    "Desert Lines",
    "Ember",
    "First Rain",
    "Glass Lake",
    "High Tide",
    "Ink",
    "Juniper",
    "Kites",
    "Long Way Home"
  };
  static final String[] artists = {
    "Mira Vale",
    "North Avenue",
    "Elian",
    "Slow Current",
    "Rhea Lane",
    "Ash & June",
    "Oren Miles",
    "Aster Cove",
    "Kairo",
    "Studio East",
    "River Day",
    "Milo Grey"
  };
  List<Song> songs = new ArrayList<>();

  @Before
  public void setup() {
    app = RuntimeEnvironment.getApplication();
    for (int i = 0; i < titles.length; i++) {
      Song s =
          new Song(
              Uri.parse("content://media/external/audio/media/" + (i + 1)),
              titles[i],
              artists[i],
              "",
              1000 * (176 + (i * 43) % 102),
              87);
      songs.add(s);
      ShadowMediaPlayer.addMediaInfo(
          DataSource.toDataSource(app, s.uri),
          new ShadowMediaPlayer.MediaInfo((int) s.duration, 1));
    }
  }

  @Test
  public void onlyMp3() {
    for (String n : new String[] {"01 Song.mp3", "मेरी धुन.MP3", "test.mP3", "a.b.c.Mp3"})
      assertTrue(Song.mp3(n));
    for (String n :
        new String[] {
          null,
          "",
          ".mp3",
          "music.mp3.zip",
          "song.m4a",
          "song.flac",
          "song.wav",
          "song.mp3.wav",
          "mp3",
          "song.mp30",
          "x.aac"
        }) assertFalse(Song.mp3(n));
  }

  public static class Library extends ContentProvider {
    public boolean onCreate() {
      return true;
    }

    public String getType(Uri u) {
      return null;
    }

    public Uri insert(Uri u, ContentValues v) {
      return null;
    }

    public int delete(Uri u, String s, String[] args) {
      return 0;
    }

    public int update(Uri u, ContentValues v, String s, String[] args) {
      return 0;
    }

    public Cursor query(Uri u, String[] cols, String where, String[] args, String sort) {
      assertEquals(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, u);
      assertTrue(where.contains("is_music!=0"));
      assertTrue(where.contains("is_ringtone=0"));
      MatrixCursor rows = new MatrixCursor(cols);
      int i = 0;
      for (String name :
          new String[] {
            "Snow.MP3",
            "Sun.mp3.wav",
            "Ice.flac",
            "Night.wav",
            "Dusk.mP3",
            "Morning.mp3",
            "Ocean.aac",
            "Lake.m4a",
            "audio.ogg",
            "unmarked"
          }) rows.addRow(new Object[] {++i, null, name, null, null, 72000, 1});
      return rows;
    }
  }

  @Test
  public void mixedLibrary() {
    ShadowContentResolver.registerProviderInternal("media", new Library());
    List<Song> tracks = Song.scan(app);
    assertEquals(3, tracks.size());
    assertEquals("Dusk", tracks.get(0).title);
    assertEquals("Morning", tracks.get(1).title);
    assertEquals("Snow", tracks.get(2).title);
    assertEquals("Unknown artist", tracks.get(1).artist);
  }

  @Test
  public void timeDisplay() {
    assertEquals("0:00", Song.clock(-1));
    assertEquals("3:07", Song.clock(187123));
    assertEquals("1:05:03", Song.clock(3903000));
  }

  @Test
  public void shuffleNoDuplicatesAndReversible() {
    Queue q = new Queue();
    q.replace(songs, 5);
    q.toggleShuffle();
    assertSame(songs.get(5), q.current());
    HashSet<Song> heard = new HashSet<>();
    for (int i = 0; i < songs.size(); i++) {
      assertTrue(heard.add(q.current()));
      q.advance(1, false);
    }
    assertSame(songs.get(5), q.current());
    q.advance(1, false);
    Song second = q.current();
    q.advance(-1, false);
    assertSame(songs.get(5), q.current());
    q.advance(1, false);
    assertSame(second, q.current());
    q.toggleShuffle();
    assertSame(second, q.current());
    assertEquals(songs.indexOf(second), q.index);
  }

  @Test
  public void boundariesAndRepeatOne() {
    Queue q = new Queue();
    assertFalse(q.advance(1, true));
    q.replace(songs, 0);
    q.advance(-1, false);
    assertSame(songs.get(songs.size() - 1), q.current());
    assertFalse(q.advance(1, true));
    assertTrue(q.advance(1, false));
    assertSame(songs.get(0), q.current());
    q.repeat = true;
    assertTrue(q.advance(1, true));
    assertSame(songs.get(0), q.current());
    q.advance(1, false);
    assertSame(songs.get(1), q.current());
    q.replace(Collections.singletonList(songs.get(2)), 0);
    q.toggleShuffle();
    q.advance(1, true);
    assertSame(songs.get(2), q.current());
  }

  Player service() {
    return Robolectric.buildService(Player.class).create().get();
  }

  void waitAudio() {
    shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS);
  }

  @Test
  public void playPauseSeekSkip() {
    Player p = service();
    p.play(songs, 0);
    waitAudio();
    assertTrue(p.playing);
    assertTrue(p.audio.isPlaying());
    assertTrue(p.session.isActive());
    p.seek(30000);
    waitAudio();
    assertTrue(p.position() >= 30000);
    p.toggle();
    assertFalse(p.audio.isPlaying());
    p.toggle();
    assertTrue(p.audio.isPlaying());
    p.skip(1);
    waitAudio();
    assertSame(songs.get(1), p.queue.current());
    p.skip(-1);
    waitAudio();
    assertSame(songs.get(0), p.queue.current());
    p.stopPlayback();
    assertFalse(p.playing);
    assertNull(p.queue.current());
  }

  @Test
  public void completionRepeatAndEnd() {
    Player p = service();
    p.play(songs, 2);
    waitAudio();
    p.queue.repeat = true;
    shadowOf(p.audio).invokeCompletionListener();
    waitAudio();
    assertSame(songs.get(2), p.queue.current());
    assertTrue(p.playing);
    p.queue.repeat = false;
    shadowOf(p.audio).invokeCompletionListener();
    waitAudio();
    assertSame(songs.get(3), p.queue.current());
    assertTrue(p.playing);
    p.skip(8);
    waitAudio();
    shadowOf(p.audio).invokeCompletionListener();
    waitAudio();
    assertFalse(p.playing);
    p.stopPlayback();
  }

  @Test
  public void unplugAndInterrupt() {
    Player p = service();
    p.play(songs, 0);
    waitAudio();
    p.focusChanged(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
    assertFalse(p.playing);
    p.focusChanged(AudioManager.AUDIOFOCUS_GAIN);
    assertTrue(p.playing);
    p.unplugged.onReceive(app, new Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
    assertFalse(p.playing);
    p.focusChanged(AudioManager.AUDIOFOCUS_GAIN);
    assertFalse(p.playing);
    p.stopPlayback();
  }

  @Test
  public void missingFileNoCrash() {
    Player p = service();
    p.play(
        Collections.singletonList(
            new Song(Uri.parse("content://media/404"), "Missing", "", "", 0, 0)),
        0);
    waitAudio();
    assertFalse(p.playing);
    p.stopPlayback();
  }

  @Test
  public void permissionRequestedOnlyAfterTap() {
    shadowOf(app).denyPermissions(Song.permission());
    shadowOf(app)
        .setComponentNameAndServiceForBindService(
            new ComponentName(app, Player.class), service().binder);
    Main m = Robolectric.buildActivity(Main.class).setup().get();
    assertNull(shadowOf(m).getLastRequestedPermission());
    m.grant();
    assertArrayEquals(
        new String[] {"android.permission.READ_MEDIA_AUDIO"},
        shadowOf(m).getLastRequestedPermission().requestedPermissions);
  }

  void snapshot(Main m, String name) throws Exception {
    int w = m.dp(360), h = m.dp(760);
    View v = m.root;
    for (int j = 0; j < 3; j++) {
      v.measure(
          View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
          View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
      v.layout(0, 0, w, h);
    }
    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    v.draw(new Canvas(b));
    String path = System.getProperty("music.shots");
    if (path != null)
      try (FileOutputStream out = new FileOutputStream(path + "/" + name + ".png")) {
        b.compress(Bitmap.CompressFormat.PNG, 100, out);
      }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  public void screens() throws Exception {
    shadowOf(app).denyPermissions(Song.permission());
    shadowOf(app)
        .setComponentNameAndServiceForBindService(
            new ComponentName(app, Player.class), service().binder);
    Main m = Robolectric.buildActivity(Main.class).setup().get();
    snapshot(m, "access");
    shadowOf(app).grantPermissions(Song.permission());
    for (Song s : songs)
      for (int size : new int[] {160, 900, 192}) {
        if (size > 160 && !s.equals(songs.get(1))) continue;
        Art.cache.put(s.artKey() + "/" + size, Art.fallback(s, size));
      }
    m.songs = songs;
    assertNotNull(m.player);
    m.player.queue.replace(songs, 1);
    m.player.wantPlay = true;
    m.player.length = 219000;
    m.player.seekTo = 78000;
    m.library();
    snapshot(m, "library");
    assertEquals(12, m.list.getCount());
    m.showPlayer();
    snapshot(m, "playing");
    assertTrue(m.full);
    assertEquals("Blue Hour", m.title.getText().toString());
    assertTrue(m.art.getWidth() >= m.dp(250));
    assertEquals(m.art.getWidth(), m.art.getHeight());
    assertNotNull(m.art.getDrawable());
    m.repeat.performClick();
    assertTrue(m.player.queue.repeat);
    m.shuffle.performClick();
    assertTrue(m.player.queue.shuffle);
    assertEquals(0xffff404a,m.progress.getProgressTintList().getDefaultColor());
    assertEquals(0xffff404a,m.progress.getThumbTintList().getDefaultColor());
    snapshot(m,"active");
    m.onBackPressed();
    assertFalse(m.full);
    m.player.stopPlayback();
  }
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  public void compactRedMarkOnBlack() throws Exception {
    android.graphics.drawable.AdaptiveIconDrawable icon =
        (android.graphics.drawable.AdaptiveIconDrawable)app.getDrawable(R.mipmap.ic_launcher);
    assertEquals(Color.BLACK, ((android.graphics.drawable.ColorDrawable)icon.getBackground()).getColor());
    assertEquals(0xffff404a, app.getColor(R.color.music_red));
    for (int size : new int[]{48,96,192,512}) {
      Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
      icon.setBounds(0,0,size,size);
      icon.draw(new Canvas(b));
      int count=0, x0=size, x1=0, y0=size, y1=0;
      for (int y=0;y<size;y++) for(int x=0;x<size;x++) {
        int pixel=b.getPixel(x,y);
        if(Color.alpha(pixel)==255 && Color.red(pixel)>127){
          assertTrue(Color.green(pixel)<90 && Color.blue(pixel)<100);
          count++;
          x0=Math.min(x0,x);x1=Math.max(x1,x);
          y0=Math.min(y0,y);y1=Math.max(y1,y);
        }
      }
      assertTrue(count>size*size/14);
      assertTrue(x1-x0<size*.55 && x1-x0>size*.40);
      assertTrue(y1-y0<size*.55 && y1-y0>size*.40);
      String path=System.getProperty("music.shots");
      if(path!=null && size==512)try(FileOutputStream out=new FileOutputStream(path+"/icon.png")){
        b.compress(Bitmap.CompressFormat.PNG,100,out);
      }
    }
  }
}
