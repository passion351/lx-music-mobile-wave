#!/usr/bin/env python3
"""Apply the 4 in-place edits from the guide to a fresh lx-music-mobile checkout."""
import pathlib
import sys

root = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "app")


def edit(rel, fn):
    p = root / rel
    s = p.read_text()
    s2 = fn(s)
    assert s2 != s, f"no change applied to {rel}"
    p.write_text(s2)
    print("patched", rel)


# 1. AndroidManifest.xml: RECORD_AUDIO + MODIFY_AUDIO_SETTINGS permissions
edit(
    "android/app/src/main/AndroidManifest.xml",
    lambda s: s.replace(
        '<uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" />',
        '<uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" />\n'
        '    <uses-permission android:name="android.permission.RECORD_AUDIO" />\n'
        '    <uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />',
        1,
    ),
)

# 2. MainApplication.java: import + register package
def patch_main(s):
    s = s.replace(
        "import cn.toside.music.mobile.utils.UtilsPackage;",
        "import cn.toside.music.mobile.utils.UtilsPackage;\n"
        "import cn.toside.music.mobile.visualizer.WaveVisualizerPackage;",
        1,
    )
    s = s.replace(
        "packages.add(new UserApiPackage());",
        "packages.add(new UserApiPackage());\n"
        "          packages.add(new WaveVisualizerPackage());",
        1,
    )
    s = s.replace(
        "import cn.toside.music.mobile.visualizer.WaveVisualizerPackage;",
        "import cn.toside.music.mobile.visualizer.WaveVisualizerPackage;\n"
        "import cn.toside.music.mobile.visualizer.AudioSessionTracker;",
        1,
    )
    assert "public void onCreate() {\n    super.onCreate();" in s
    s = s.replace(
        "public void onCreate() {\n    super.onCreate();",
        "public void onCreate() {\n    super.onCreate();\n"
        "    AudioSessionTracker.init(this);",
        1,
    )
    return s


edit(
    "android/app/src/main/java/cn/toside/music/mobile/MainApplication.java",
    patch_main,
)

# 3. proguard-rules.pro: keep visualizer classes
edit(
    "android/app/proguard-rules.pro",
    lambda s: s.rstrip("\n")
    + "\n\n# 保留自定义音频频谱视图及 @ReactProp 属性方法\n"
    + "-keep class cn.toside.music.mobile.visualizer.** { *; }\n",
)

# 4. build.gradle: signing config debug-keystore fallback
def patch_gradle(s):
    old = """            } else {
                def keystorePropertiesFile = rootProject.file("keystore.properties")"""
    new = """            } else if (rootProject.file("keystore.properties").exists()) {
                def keystorePropertiesFile = rootProject.file("keystore.properties")"""
    assert old in s
    s = s.replace(old, new, 1)
    old2 = """                keyPassword keystoreProperties['keyPassword']
            }
        }"""
    new2 = """                keyPassword keystoreProperties['keyPassword']
            } else {
                storeFile file('debug.keystore')
                storePassword 'android'
                keyAlias 'androiddebugkey'
                keyPassword 'android'
            }
        }"""
    assert old2 in s
    return s.replace(old2, new2, 1)


edit("android/app/build.gradle", patch_gradle)
print("all patches applied")
