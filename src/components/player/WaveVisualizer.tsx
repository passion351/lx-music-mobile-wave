import { memo, useCallback, useEffect, useState } from 'react'
import {
  AppState,
  PermissionsAndroid,
  Platform,
  requireNativeComponent,
  type ColorValue,
  type StyleProp,
  type ViewStyle,
} from 'react-native'

interface NativeWaveVisualizerProps {
  playing: boolean
  progress: number
  barColor?: ColorValue
  permissionGranted?: boolean
  pointerEvents?: 'none' | 'box-none' | 'box-only' | 'auto'
  style?: StyleProp<ViewStyle>
}

interface WaveVisualizerProps {
  playing: boolean
  progress: number
  barColor?: ColorValue
  style?: StyleProp<ViewStyle>
}

const NativeWaveVisualizer =
  Platform.OS === 'android'
    ? requireNativeComponent<NativeWaveVisualizerProps>('LXWaveVisualizer')
    : null

let permissionPrompted = false

const WaveVisualizer = memo(({ playing, progress, barColor = '#FFFFFF', style }:
WaveVisualizerProps) => {
  const [granted, setGranted] = useState(false)

  const syncPermission = useCallback((allowPrompt: boolean) => {
    if (Platform.OS !== 'android') return
    PermissionsAndroid.check(PermissionsAndroid.PERMISSIONS.RECORD_AUDIO)
      .then(async(hasPerm) => {
        if (hasPerm) {
          setGranted(true)
          return
        }
        if (!allowPrompt || permissionPrompted) {
          setGranted(false)
          return
        }
        permissionPrompted = true
        const res = await PermissionsAndroid.request(
          PermissionsAndroid.PERMISSIONS.RECORD_AUDIO,
          {
            title: '音频频谱权限',
            message: '仅用于读取播放器实时频谱以展示进度条律动效果，不会进行录音。',
            buttonPositive: '允许',
            buttonNegative: '暂不',
          },
        )
        setGranted(res === PermissionsAndroid.RESULTS.GRANTED)
      })
      .catch(() => {
        setGranted(false)
      })
  }, [])

  useEffect(() => {
    syncPermission(true)
    // Re-check when returning to foreground, e.g. after granting the
    // microphone permission in system settings.
    const subscription = AppState.addEventListener('change', (state) => {
      if (state === 'active') syncPermission(false)
    })
    return () => {
      subscription.remove()
    }
  }, [syncPermission])

  if (!NativeWaveVisualizer) return null

  return (
    <NativeWaveVisualizer
      playing={playing}
      progress={progress}
      barColor={barColor}
      permissionGranted={granted}
      pointerEvents="none"
      style={style}
    />
  )
})

export default WaveVisualizer
