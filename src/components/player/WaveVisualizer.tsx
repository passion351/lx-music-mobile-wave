import { memo, useEffect, useState } from 'react'
import {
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

let permissionChecked = false
let permissionGrantedCache = false

const WaveVisualizer = memo(({ playing, progress, barColor = '#FFFFFF', style }:
WaveVisualizerProps) => {
  const [granted, setGranted] = useState(permissionGrantedCache)

  useEffect(() => {
    if (Platform.OS !== 'android') return
    if (permissionChecked) {
      setGranted(permissionGrantedCache)
      return
    }
    permissionChecked = true
    PermissionsAndroid.check(PermissionsAndroid.PERMISSIONS.RECORD_AUDIO)
      .then(async(hasPerm) => {
        if (hasPerm) {
          permissionGrantedCache = true
          setGranted(true)
          return
        }
        const res = await PermissionsAndroid.request(
          PermissionsAndroid.PERMISSIONS.RECORD_AUDIO,
          {
            title: '音频频谱权限',
            message: '仅用于读取播放器实时频谱以展示进度条律动效果，不会进行录音。',
            buttonPositive: '允许',
            buttonNegative: '拒绝',
          },
        )
        permissionGrantedCache = res === PermissionsAndroid.RESULTS.GRANTED
        setGranted(permissionGrantedCache)
      })
      .catch(() => {
        permissionGrantedCache = false
        setGranted(false)
      })
  }, [])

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
