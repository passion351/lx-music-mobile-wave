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
import android.os.SystemClock;
import android.view.View;

public class WaveVisualizerView extends View {
  private static final int BAR_COUNT = 88;
  private static final long REAL_SIGNAL_TIMEOUT_MS = 1200L;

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
  private volatile long lastRealSignalTimeMs = 0L;

  public WaveVisualizerView(Context context) {
    super(context);
    barPaint.setStrokeCap(Paint.Cap.ROUND);
  }

  public void setPlaying(boolean playing) {
    if (this.isPlaying == playing) return;
    this.isPlaying = playing;
    if (playing) {
      if (isAttachedToWindow() && isWindowVisible) {
        startVisualizer();
      }
      postInvalidateOnAnimation();
    } else {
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

  private synchronized void startVisualizer() {
    if (visualizer != null) return;
    if (!permissionGrantedProp || !hasRecordPermission()) return;
    try {
      Visualizer v = new Visualizer(0);
      int[] range = Visualizer.getCaptureSizeRange();
      int captureSize = Math.min(1024, range[1]);
      captureSize = Math.max(range[0], captureSize);
      v.setCaptureSize(captureSize);
      v.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
        @Override
        public void onWaveFormDataCapture(Visualizer visualizer, byte[] waveform,
            int samplingRate) {
        }

        @Override
        public void onFftDataCapture(Visualizer visualizer, byte[] fft, int samplingRate) {
          handleFft(fft);
        }
      }, Visualizer.getMaxCaptureRate() / 2, false, true);
      v.setEnabled(true);
      visualizer = v;
    } catch (Exception e) {
      visualizer = null;
    }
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

  private void handleFft(byte[] fft) {
    if (fft == null || fft.length < 4) return;
    int bins = fft.length / 2;
    float maxMag = 0f;
    float[] mags = new float[bins];
    for (int i = 1; i < bins; i++) {
      float re = fft[2 * i];
      float im = fft[2 * i + 1];
      mags[i] = (float) Math.hypot(re, im);
      if (mags[i] > maxMag) maxMag = mags[i];
    }
    if (maxMag < 2f) return;
    synchronized (ampLock) {
      for (int bar = 0; bar < BAR_COUNT; bar++) {
        // Log-scale mapping so low frequencies get more bars.
        double frac0 = Math.pow((double) bar / BAR_COUNT, 1.6);
        double frac1 = Math.pow((double) (bar + 1) / BAR_COUNT, 1.6);
        int start = Math.max(1, (int) (frac0 * (bins - 1)));
        int end = Math.max(start + 1, (int) (frac1 * (bins - 1)));
        float peak = 0f;
        for (int i = start; i < Math.min(end, bins); i++) {
          if (mags[i] > peak) peak = mags[i];
        }
        float normalized = (float) (Math.log1p(peak) / Math.log1p(180.0));
        fftTargetAmp[bar] = Math.max(0f, Math.min(1f, normalized));
      }
    }
    lastRealSignalTimeMs = SystemClock.elapsedRealtime();
  }

  @Override
  protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    if (isPlaying && isWindowVisible) {
      startVisualizer();
      postInvalidateOnAnimation();
    }
  }

  @Override
  protected void onDetachedFromWindow() {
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

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    int width = getWidth();
    int height = getHeight();
    if (width <= 0 || height <= 0) return;

    long now = SystemClock.elapsedRealtime();
    boolean useRealSignal = isPlaying
        && lastRealSignalTimeMs > 0
        && now - lastRealSignalTimeMs < REAL_SIGNAL_TIMEOUT_MS;

    float slot = (float) width / BAR_COUNT;
    float barWidth = Math.max(1.5f, slot * 0.42f);
    barPaint.setStrokeWidth(barWidth);

    boolean stillAnimating = false;
    synchronized (ampLock) {
      for (int i = 0; i < BAR_COUNT; i++) {
        float target;
        if (!isPlaying) {
          target = 0f;
        } else if (useRealSignal) {
          target = fftTargetAmp[i];
        } else {
          // Organic fallback wave when FFT is unavailable (e.g. Bluetooth offload).
          double t = now / 1000.0;
          double x = (double) i / (BAR_COUNT - 1);
          double wave = 0.45
              + 0.28 * Math.sin(t * 2.6 + x * 9.0)
              + 0.18 * Math.sin(t * 4.3 - x * 15.0)
              + 0.12 * Math.sin(t * 7.1 + x * 23.0);
          target = (float) Math.max(0.04, Math.min(1.0, wave));
        }
        float factor = target > displayAmp[i] ? 0.34f : 0.14f;
        displayAmp[i] += (target - displayAmp[i]) * factor;
        if (Math.abs(target - displayAmp[i]) > 0.002f) stillAnimating = true;

        // Ends converge naturally to zero.
        double x = (double) i / (BAR_COUNT - 1);
        double envelope = Math.sin(Math.PI * Math.min(1.0, Math.max(0.0, x)));
        envelope = Math.pow(envelope, 0.65);
        float amp = (float) (displayAmp[i] * envelope);
        if (amp < 0.004f) continue;

        float cx = slot * (i + 0.5f);
        float barHeight = amp * (height - barWidth);
        float bottom = height - barWidth / 2f;
        float top = bottom - barHeight;

        // Played part brighter than unplayed part.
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
