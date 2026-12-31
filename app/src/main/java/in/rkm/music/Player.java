package in.rkm.music;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.media.*;
import android.media.session.*;
import android.os.*;
import android.widget.Toast;
import java.util.*;

public class Player extends Service {
  static final int ID = 37;
  static final String CHANNEL = "playing";
  final Queue queue = new Queue();

  class Connection extends Binder {
    Player get() {
      return Player.this;
    }
  }

  final Connection binder = new Connection();
  final Handler main = new Handler(Looper.getMainLooper());

  public IBinder onBind(Intent i) {
    return binder;
  }

  Runnable changed;
  MediaPlayer audio;
  MediaSession session;
  AudioManager manager;
  AudioFocusRequest focus;
  AudioAttributes attrs;
  boolean ready, playing, wantPlay, interrupted, focused, foreground;
  long length, seekTo;
  Bitmap art;
  int generation;
  final Runnable idle =
      () -> {
        if (!wantPlay && !playing) {
          stopForeground(STOP_FOREGROUND_DETACH);
          foreground = false;
          stopSelf();
        }
      };
  final BroadcastReceiver unplugged =
      new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
          if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(i.getAction())) pause(false);
        }
      };

  public void onCreate() {
    super.onCreate();
    manager = getSystemService(AudioManager.class);
    attrs =
        new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build();
    focus =
        new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(this::focusChanged, main)
            .build();
    session = new MediaSession(this, "Music");
    session.setSessionActivity(open());
    session.setCallback(
        new MediaSession.Callback() {
          public void onPlay() {
            resume();
          }

          public void onPause() {
            pause(false);
          }

          public void onSkipToNext() {
            skip(1);
          }

          public void onSkipToPrevious() {
            skip(-1);
          }

          public void onSeekTo(long ms) {
            seek(ms);
          }

          public void onStop() {
            stopPlayback();
          }
        },
        main);
    NotificationChannel ch =
        new NotificationChannel(CHANNEL, "Playback", NotificationManager.IMPORTANCE_LOW);
    ch.setShowBadge(false);
    ch.setSound(null, null);
    getSystemService(NotificationManager.class).createNotificationChannel(ch);
    IntentFilter f = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
    if (Build.VERSION.SDK_INT >= 33) registerReceiver(unplugged, f, RECEIVER_NOT_EXPORTED);
    else registerReceiver(unplugged, f);
  }

  void focusChanged(int value) {
    if (value == AudioManager.AUDIOFOCUS_GAIN) {
      if (interrupted) {
        interrupted = false;
        resume();
      }
    } else if (value == AudioManager.AUDIOFOCUS_LOSS) {
      pause(false);
    } else if (wantPlay) pause(true);
  }

  PendingIntent open() {
    return PendingIntent.getActivity(
        this,
        0,
        new Intent(this, Main.class)
            .setAction("player")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE);
  }

  PendingIntent cmd(String op) {
    return PendingIntent.getService(
        this, 0, new Intent(this, Player.class).setAction(op), PendingIntent.FLAG_IMMUTABLE);
  }

  public int onStartCommand(Intent i, int flags, int id) {
    if (i != null && queue.current() != null) {
      String op = i.getAction();
      if ("toggle".equals(op)) toggle();
      if ("previous".equals(op)) skip(-1);
      if ("next".equals(op)) skip(1);
      if ("stop".equals(op)) stopPlayback();
    } else if (queue.current() == null) stopSelf(id);
    return START_NOT_STICKY;
  }

  Notification notification() {
    Song s = queue.current();
    return new Notification.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.music)
        .setColor(getColor(R.color.music_red))
        .setContentTitle(s.title)
        .setContentText(s.artist)
        .setContentIntent(open())
        .setDeleteIntent(cmd("stop"))
        .setOnlyAlertOnce(true)
        .setCategory(Notification.CATEGORY_TRANSPORT)
        .setVisibility(Notification.VISIBILITY_PUBLIC)
        .setOngoing(wantPlay)
        .setShowWhen(false)
        .setLargeIcon(art)
        .addAction(R.drawable.prev, "Previous", cmd("previous"))
        .addAction(
            wantPlay ? R.drawable.pause : R.drawable.play,
            wantPlay ? "Pause" : "Play",
            cmd("toggle"))
        .addAction(R.drawable.next, "Next", cmd("next"))
        .setStyle(
            new Notification.MediaStyle()
                .setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(0, 1, 2))
        .build();
  }

  void metadata() {
    Song s = queue.current();
    if (s == null) return;
    MediaMetadata.Builder b =
        new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, s.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, s.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, s.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, length);
    if (art != null) b.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
    session.setMetadata(b.build());
  }

  void notifyUi() {
    if (changed != null) changed.run();
  }

  void state() {
    if (queue.current() == null) {
      notifyUi();
      return;
    }
    int state =
        playing
            ? PlaybackState.STATE_PLAYING
            : wantPlay ? PlaybackState.STATE_BUFFERING : PlaybackState.STATE_PAUSED;
    session.setPlaybackState(
        new PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY
                    | PlaybackState.ACTION_PAUSE
                    | PlaybackState.ACTION_PLAY_PAUSE
                    | PlaybackState.ACTION_SKIP_TO_NEXT
                    | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                    | PlaybackState.ACTION_SEEK_TO
                    | PlaybackState.ACTION_STOP)
            .setState(state, position(), playing ? 1 : 0)
            .build());
    if (foreground) getSystemService(NotificationManager.class).notify(ID, notification());
    notifyUi();
  }

  long position() {
    if (ready && audio != null)
      try {
        return Math.max(0, audio.getCurrentPosition());
      } catch (IllegalStateException ignored) {
      }
    return seekTo;
  }

  void seek(long ms) {
    seekTo = Math.max(0, Math.min(length, ms));
    if (ready && audio != null) {
      try {
        audio.seekTo(seekTo, MediaPlayer.SEEK_CLOSEST);
      } catch (IllegalStateException ignored) {
      }
    }
  }

  void play(List<Song> songs, int index) {
    queue.replace(songs, index);
    if (queue.current() != null) load();
  }

  void skip(int by) {
    if (queue.advance(by, false)) load();
  }

  void toggle() {
    if (wantPlay) pause(false);
    else resume();
  }

  void begin() {
    main.removeCallbacks(idle);
    if (!foreground) {
      startService(new Intent(this, Player.class));
      startForeground(ID, notification());
      foreground = true;
    }
    session.setActive(true);
  }

  void load() {
    releaseAudio();
    Song s = queue.current();
    length = s.duration;
    seekTo = 0;
    wantPlay = true;
    interrupted = false;
    art = null;
    int ticket = generation;
    try {
      begin();
      metadata();
      state();
      Art.get(
          this,
          s,
          192,
          b -> {
            if (generation == ticket) {
              art = b;
              metadata();
              state();
            }
          });
      MediaPlayer mp = audio = new MediaPlayer();
      mp.setAudioAttributes(attrs);
      mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
      mp.setOnErrorListener(
          (m, what, extra) -> {
            if (audio == m) failure();
            return true;
          });
      mp.setOnCompletionListener(
          m -> {
            if (m != audio) return;
            if (!wantPlay) return;
            if (queue.repeat) {
              seek(0);
              resume();
            } else if (queue.advance(1, true)) load();
            else {
              pause(false);
              seek(0);
            }
          });
      mp.setOnSeekCompleteListener(
          m -> {
            if (audio == m) state();
          });
      mp.setOnPreparedListener(
          m -> {
            if (m != audio) return;
            ready = true;
            try {
              length = Math.max(0, m.getDuration());
              metadata();
              if (seekTo > 0) seek(seekTo);
              if (wantPlay) resume();
              else state();
            } catch (RuntimeException e) {
              failure();
            }
          });
      mp.setDataSource(this, s.uri);
      mp.prepareAsync();
    } catch (Exception e) {
      failure();
    }
  }

  void resume() {
    if (queue.current() == null) return;
    if (audio == null) {
      load();
      return;
    }
    interrupted = false;
    wantPlay = true;
    try {
      begin();
      if (ready) {
        if (!focused) {
          focused = manager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
          if (!focused) {
            pause(false);
            Toast.makeText(this, "Audio is busy. Try again shortly.", Toast.LENGTH_SHORT).show();
            return;
          }
        }
        audio.start();
        playing = true;
      }
      state();
    } catch (RuntimeException e) {
      failure();
    }
  }

  void pause(boolean temporary) {
    interrupted = temporary;
    wantPlay = false;
    if (playing && audio != null)
      try {
        audio.pause();
      } catch (IllegalStateException ignored) {
      }
    playing = false;
    if (!temporary) abandon();
    state();
    main.removeCallbacks(idle);
    if (!temporary && foreground) main.postDelayed(idle, 300000);
  }

  void abandon() {
    if (focused) manager.abandonAudioFocusRequest(focus);
    focused = false;
  }

  void failure() {
    Toast.makeText(
            this,
            "Can't play this file. Check the format or choose another song.",
            Toast.LENGTH_SHORT)
        .show();
    releaseAudio();
    pause(false);
  }

  void releaseAudio() {
    generation++;
    playing = ready = false;
    MediaPlayer old = audio;
    audio = null;
    if (old != null) old.release();
  }

  void stopPlayback() {
    releaseAudio();
    abandon();
    wantPlay = interrupted = false;
    main.removeCallbacks(idle);
    queue.replace(Collections.emptyList(), -1);
    session.setActive(false);
    session.setMetadata(null);
    session.setPlaybackState(null);
    stopForeground(STOP_FOREGROUND_REMOVE);
    foreground = false;
    getSystemService(NotificationManager.class).cancel(ID);
    notifyUi();
    stopSelf();
  }

  public void onDestroy() {
    changed = null;
    stopPlayback();
    unregisterReceiver(unplugged);
    session.release();
    super.onDestroy();
  }
}
