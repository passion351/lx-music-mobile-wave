package cn.toside.music.mobile.visualizer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.audiofx.AudioEffect;
import android.os.Build;

import java.util.concurrent.CopyOnWriteArraySet;

public final class AudioSessionTracker {
  public interface Listener {
    void onSessionChanged(int sessionId);
  }

  private static volatile boolean initialized = false;
  private static volatile int currentSessionId = 0;
  private static final CopyOnWriteArraySet<Listener> listeners = new CopyOnWriteArraySet<>();

  private AudioSessionTracker() {}

  public static void init(Context context) {
    if (initialized || context == null) return;
    initialized = true;
    final Context appContext = context.getApplicationContext();
    final String myPkg = appContext.getPackageName();

    BroadcastReceiver receiver = new BroadcastReceiver() {
      @Override
      public void onReceive(Context ctx, Intent intent) {
        if (intent == null) return;
        String pkg = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME);
        if (pkg != null && !myPkg.equals(pkg)) return;

        int sessionId = intent.getIntExtra(
          AudioEffect.EXTRA_AUDIO_SESSION,
          AudioEffect.ERROR_BAD_VALUE
        );
        String action = intent.getAction();
        if (AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION.equals(action) &&
            sessionId > 0) {
          if (currentSessionId != sessionId) {
            currentSessionId = sessionId;
            notifyListeners(sessionId);
          }
        } else if (AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION.equals(action)) {
          if (currentSessionId == sessionId) {
            currentSessionId = 0;
            notifyListeners(0);
          }
        }
      }
    };

    IntentFilter filter = new IntentFilter();
    filter.addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION);
    filter.addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
      } else {
        appContext.registerReceiver(receiver, filter);
      }
    } catch (Exception ignored) {
      initialized = false;
    }
  }

  public static int getCurrentSessionId() {
    return currentSessionId;
  }

  public static void addListener(Listener listener) {
    if (listener != null) listeners.add(listener);
  }

  public static void removeListener(Listener listener) {
    if (listener != null) listeners.remove(listener);
  }

  private static void notifyListeners(int sessionId) {
    for (Listener listener : listeners) {
      try {
        listener.onSessionChanged(sessionId);
      } catch (Exception ignored) {
      }
    }
  }
}
