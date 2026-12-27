package cn.toside.music.mobile.visualizer;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.media.audiofx.Visualizer;
import android.os.Build;
import android.view.View;

public class WaveVisualizerView extends View {
  private static final int BAR_COUNT = 104;
  private static final double F_MIN_HZ = 45.0;
  private static final double F_MAX_HZ = 11000.0;
  private static final float MIN_ROLLING_PEAK = 5.0f;
  private static final int ZERO_FRAME_FALLBACK_LIMIT = 36;
  private static final int MAX_RETRY_COUNT = 6;

  private final Object ampLock = new Object();
  private final float[] fftTargetAmp = new float[BAR_COUNT];
  private final float[] displayAmp = new float[BAR_COUNT];
  private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

  private Visualizer visualizer;
  private boolean isPlaying = false;
  private boolean isWindowVisible = true;
  private boolean permissionGrantedProp = false;
  private float playedProgress = 0f;
  private int baseColor = Color.WHITE;

  private int captureSize = 1024;
  private double sampleRateHz = 44100.0;
  private float rollingPeak = 18.0f;

  private int activeSessionId = 0;
  private boolean useAsPlayedMode = true;
  private boolean preferSessionZero = false;
  private volatile boolean hasReceivedRealSignal = false;
  private volatile int consecutiveZeroFrames = 0;
  private int retryCount = 0;

  private final Runnable retryRunnable = new Runnable() {
    @Override
    public void run() {
      if (isPlaying && isAttachedToWindow() && isWindowVisible && visualizer == null) {
        startVisualizer();
      }
    }
  };

  private final AudioSessionTracker.Listener sessionListener =
      new AudioSessionTracker.Listener() {
        @Override
        public void onSessionChanged(final int newSessionId) {
          post(new Runnable() {
            @Override
            public void run() {
              if (newSessionId > 0 && newSessionId != activeSessionId) {
                preferSessionZero = false;
                if (isPlaying && isAttachedToWindow() && isWindowVisible) {
                  restartVisualizer();
                }
              }
            }
          });
        }
      };

  public WaveVisualizerView(Context context) {
    super(context);
    barPaint.setStrokeCap(Paint.Cap.ROUND);
  }

  public void setPlaying(boolean playing) {
    if (this.isPlaying == playing) return;
    this.isPlaying = playing;
    if (playing) {
      retryCount = 0;
      hasReceivedRealSignal = false;
      consecutiveZeroFrames = 0;
      if (isAttachedToWindow() && isWindowVisible) {
        startVisualizer();
      }
      postInvalidateOnAnimation();
    } else {
      removeCallbacks(retryRunnable);
      stopVisualizer();
      synchronized (ampLock) {
        for (int i = 0; i < BAR_COUNT; i++) {
          fftTargetAmp[i] = 0f;
        }
      }
      postInvalidateOnAnimation();
    }
  }

  public void setProgress(float progress) {
    float clamped = Math.max(0f, Math.min(1f, progress));
    if (Math.abs(clamped - playedProgress) > 0.0005f) {
      playedProgress = clamped;
      postInvalidateOnAnimation();
    }
  }

  public void setBarColor(Integer color) {
    int newColor = color == null ? Color.WHITE : color;
    if (newColor != baseColor) {
      baseColor = newColor;
      updateShader(getWidth(), getHeight());
      postInvalidateOnAnimation();
    }
  }

  public void setPermissionGranted(boolean granted) {
    if (permissionGrantedProp == granted) return;
    permissionGrantedProp = granted;
    if (granted && isPlaying && isAttachedToWindow() && isWindowVisible) {
      retryCount = 0;
      startVisualizer();
    } else if (!granted) {
      stopVisualizer();
    }
  }

  private boolean hasRecordPermission() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
    return getContext().checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        == PackageManager.PERMISSION_GRANTED;
  }

  private void restartVisualizer() {
    stopVisualizer();
    hasReceivedRealSignal = false;
    consecutiveZeroFrames = 0;
    startVisualizer();
  }

  private synchronized void startVisualizer() {
    if (visualizer != null) return;
    if (!permissionGrantedProp || !hasRecordPermission()) return;
    int sessionId = preferSessionZero ? 0 : AudioSessionTracker.getCurrentSessionId();
    try {
      Visualizer v = new Visualizer(sessionId);
      int[] range = Visualizer.getCaptureSizeRange();
      captureSize = Math.min(1024, range[1]);
      captureSize = Math.max(range[0], captureSize);
      v.setCaptureSize(captureSize);
      if (useAsPlayedMode) {
        try {
          v.setScalingMode(Visualizer.SCALING_MODE_AS_PLAYED);
        } catch (Exception ignored) {
          useAsPlayedMode = false;
        }
      }
      v.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
        @Override
        public void onWaveFormDataCapture(Visualizer visualizer, byte[] waveform,
            int samplingRate) {
        }

        @Override
        public void onFftDataCapture(Visualizer visualizer, byte[] fft, int samplingRate) {
          handleFft(fft, samplingRate);
        }
      }, Visualizer.getMaxCaptureRate(), false, true);
      v.setEnabled(true);
      visualizer = v;
      activeSessionId = sessionId;
    } catch (Exception e) {
      visualizer = null;
      scheduleRetry();
    }
  }

  private void scheduleRetry() {
    if (retryCount >= MAX_RETRY_COUNT) return;
    retryCount++;
    removeCallbacks(retryRunnable);
    postDelayed(retryRunnable, 800L);
  }

  private synchronized void stopVisualizer() {
    if (visualizer != null) {
      try {
        visualizer.setEnabled(false);
        visualizer.release();
      } catch (Exception ignored) {
      }
      visualizer = null;
    }
  }

  private void handleFft(byte[] fft, int samplingRateMilliHz) {
    if (fft == null || fft.length < 4) return;
    if (samplingRateMilliHz > 0) {
      sampleRateHz = samplingRateMilliHz / 1000.0;
    }
    int bins = fft.length / 2;
    float[] mags = new float[bins];
    float framePeak = 0f;
    for (int i = 1; i < bins; i++) {
      float re = fft[2 * i];
      float im = fft[2 * i + 1];
      mags[i] = (float) Math.hypot(re, im);
      if (mags[i] > framePeak) framePeak = mags[i];
    }

    if (framePeak < 1.0f) {
      consecutiveZeroFrames++;
      synchronized (ampLock) {
        for (int i = 0; i < BAR_COUNT; i++) {
          fftTargetAmp[i] = 0f;
        }
      }
      // Bound to a real session but getting only silence for ~1.8s while
      // playing: that session is probably wrong, fall back to global mix (0).
      if (activeSessionId != 0 && !preferSessionZero
          && consecutiveZeroFrames >= ZERO_FRAME_FALLBACK_LIMIT) {
        preferSessionZero = true;
        post(new Runnable() {
          @Override
          public void run() {
            if (isPlaying && isAttachedToWindow() && isWindowVisible) {
              restartVisualizer();
            }
          }
        });
      }
      return;
    }

    consecutiveZeroFrames = 0;
    hasReceivedRealSignal = true;
    retryCount = 0;

    // Slow adaptive gain (AGC): rise instantly to real peaks, decay slowly.
    if (framePeak > rollingPeak) {
      rollingPeak = framePeak;
    } else {
      rollingPeak = Math.max(MIN_ROLLING_PEAK, rollingPeak * 0.995f);
    }

    double binHz = sampleRateHz / captureSize;
    double logMin = Math.log(F_MIN_HZ);
    double logMax = Math.log(F_MAX_HZ);
    synchronized (ampLock) {
      for (int bar = 0; bar < BAR_COUNT; bar++) {
        double f0 = Math.exp(logMin + (logMax - logMin) * bar / BAR_COUNT);
        double f1 = Math.exp(logMin + (logMax - logMin) * (bar + 1) / BAR_COUNT);
        int start = Math.max(1, (int) Math.floor(f0 / binHz));
        int end = Math.max(start + 1, (int) Math.ceil(f1 / binHz));
        float peak = 0f;
        for (int i = start; i < Math.min(end, bins); i++) {
          if (mags[i] > peak) peak = mags[i];
        }
        // Pink-noise style high-frequency compensation.
        double fCenter = Math.sqrt(f0 * f1);
        double compensation = Math.min(3.0, Math.sqrt(Math.max(1.0, fCenter / 500.0)));
        float normalized = (float) (peak * compensation / rollingPeak);
        normalized = (float) Math.pow(Math.min(1f, normalized), 0.8);
        fftTargetAmp[bar] = Math.max(0f, Math.min(1f, normalized));
      }
    }
  }

  @Override
  protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    AudioSessionTracker.addListener(sessionListener);
    if (isPlaying && isWindowVisible) {
      startVisualizer();
      postInvalidateOnAnimation();
    }
  }

  @Override
  protected void onDetachedFromWindow() {
    AudioSessionTracker.removeListener(sessionListener);
    removeCallbacks(retryRunnable);
    stopVisualizer();
    super.onDetachedFromWindow();
  }

  @Override
  protected void onWindowVisibilityChanged(int visibility) {
    super.onWindowVisibilityChanged(visibility);
    isWindowVisible = visibility == VISIBLE;
    if (!isWindowVisible) {
      stopVisualizer();
    } else if (isPlaying) {
      startVisualizer();
      postInvalidateOnAnimation();
    }
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldw, int oldh) {
    super.onSizeChanged(w, h, oldw, oldh);
    updateShader(w, h);
  }

  private void updateShader(int width, int height) {
    if (width <= 0 || height <= 0) return;
    int r = Color.red(baseColor);
    int g = Color.green(baseColor);
    int b = Color.blue(baseColor);
    LinearGradient gradient = new LinearGradient(
        0, height, 0, 0,
        new int[] {
          Color.argb(185, r, g, b),
          Color.argb(80, r, g, b),
          Color.argb(0, r, g, b)
        },
        new float[] {0f, 0.55f, 1f},
        Shader.TileMode.CLAMP);
    barPaint.setShader(gradient);
  }

  // Tukey window: only the outer 11% on each side tapers to zero.
  private static double tukeyEnvelope(double x) {
    double alpha = 0.22;
    if (x < alpha / 2) {
      return 0.5 * (1 - Math.cos(2 * Math.PI * x / alpha));
    } else if (x > 1 - alpha / 2) {
      return 0.5 * (1 - Math.cos(2 * Math.PI * (1 - x) / alpha));
    }
    return 1.0;
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    int width = getWidth();
    int height = getHeight();
    if (width <= 0 || height <= 0) return;

    float slot = (float) width / BAR_COUNT;
    float barWidth = Math.max(1.5f, slot * 0.42f);
    barPaint.setStrokeWidth(barWidth);

    boolean stillAnimating = false;
    synchronized (ampLock) {
      for (int i = 0; i < BAR_COUNT; i++) {
        // 100% real FFT: no fake sine fallback. Silence/pause falls to zero.
        float target = isPlaying ? fftTargetAmp[i] : 0f;
        float factor = target > displayAmp[i] ? 0.34f : 0.14f;
        displayAmp[i] += (target - displayAmp[i]) * factor;
        if (Math.abs(target - displayAmp[i]) > 0.002f) stillAnimating = true;

        double x = (double) i / (BAR_COUNT - 1);
        float amp = (float) (displayAmp[i] * tukeyEnvelope(x));
        if (amp < 0.004f) continue;

        float cx = slot * (i + 0.5f);
        float barHeight = amp * (height - barWidth);
        float bottom = height - barWidth / 2f;
        float top = bottom - barHeight;

        barPaint.setAlpha(x <= playedProgress ? 255 : 120);
        canvas.drawLine(cx, bottom, cx, top, barPaint);
      }
    }
    barPaint.setAlpha(255);

    if (isPlaying || stillAnimating) {
      postInvalidateOnAnimation();
    }
  }
}
