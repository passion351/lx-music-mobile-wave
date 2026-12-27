package cn.toside.music.mobile.visualizer;

import com.facebook.react.uimanager.SimpleViewManager;
import com.facebook.react.uimanager.ThemedReactContext;
import com.facebook.react.uimanager.annotations.ReactProp;

public class WaveVisualizerManager extends SimpleViewManager<WaveVisualizerView> {
  @Override
  public String getName() {
    return "LXWaveVisualizer";
  }

  @Override
  protected WaveVisualizerView createViewInstance(ThemedReactContext reactContext) {
    return new WaveVisualizerView(reactContext);
  }

  @ReactProp(name = "playing", defaultBoolean = false)
  public void setPlaying(WaveVisualizerView view, boolean playing) {
    view.setPlaying(playing);
  }

  @ReactProp(name = "progress", defaultFloat = 0f)
  public void setProgress(WaveVisualizerView view, float progress) {
    view.setProgress(progress);
  }

  @ReactProp(name = "barColor", customType = "Color")
  public void setBarColor(WaveVisualizerView view, Integer color) {
    view.setBarColor(color);
  }

  @ReactProp(name = "permissionGranted", defaultBoolean = false)
  public void setPermissionGranted(WaveVisualizerView view, boolean granted) {
    view.setPermissionGranted(granted);
  }
}
