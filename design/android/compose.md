# Ánh xạ sang Compose

Mọi token dựng được bằng Jetpack Compose Material 3, không thư viện UI bên thứ ba. Mã dưới đây sinh từ `tokens.json`; khi token đổi, sinh lại. Màu động (`dynamicDarkColorScheme`) không dùng.

## Màu khung: `ColorScheme`

```kotlin
val SillDarkColors = darkColorScheme(
    primary = Color(0xFF80D5CF),
    onPrimary = Color(0xFF003735),
    primaryContainer = Color(0xFF00504C),
    onPrimaryContainer = Color(0xFF9CF2EB),
    secondary = Color(0xFFB0CCC9),
    onSecondary = Color(0xFF1C3533),
    secondaryContainer = Color(0xFF324B49),
    onSecondaryContainer = Color(0xFFCCE8E5),
    tertiary = Color(0xFFF0BE50),
    onTertiary = Color(0xFF412D00),
    tertiaryContainer = Color(0xFF5E4200),
    onTertiaryContainer = Color(0xFFFFDEA6),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surface = Color(0xFF0E1514),
    surfaceDim = Color(0xFF0E1514),
    surfaceBright = Color(0xFF343B3A),
    surfaceContainerLowest = Color(0xFF090F0F),
    surfaceContainerLow = Color(0xFF161D1C),
    surfaceContainer = Color(0xFF1A2120),
    surfaceContainerHigh = Color(0xFF252B2A),
    surfaceContainerHighest = Color(0xFF2F3635),
    onSurface = Color(0xFFDDE4E2),
    onSurfaceVariant = Color(0xFFBEC9C7),
    outline = Color(0xFF899391),
    outlineVariant = Color(0xFF3F4948),
    inverseSurface = Color(0xFFDDE4E2),
    inverseOnSurface = Color(0xFF2B3231),
    inversePrimary = Color(0xFF006A66),
    scrim = Color(0xFF000000),
)

val SillLightColors = lightColorScheme(
    primary = Color(0xFF006A66),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF9CF2EB),
    onPrimaryContainer = Color(0xFF00504C),
    secondary = Color(0xFF4A6361),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCE8E5),
    onSecondaryContainer = Color(0xFF324B49),
    tertiary = Color(0xFF7C5800),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDEA6),
    onTertiaryContainer = Color(0xFF5E4200),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A),
    surface = Color(0xFFF4FBF9),
    surfaceDim = Color(0xFFD5DBDA),
    surfaceBright = Color(0xFFF4FBF9),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEEF5F3),
    surfaceContainer = Color(0xFFE9EFEE),
    surfaceContainerHigh = Color(0xFFE3EAE8),
    surfaceContainerHighest = Color(0xFFDDE4E2),
    onSurface = Color(0xFF161D1C),
    onSurfaceVariant = Color(0xFF3F4948),
    outline = Color(0xFF6F7978),
    outlineVariant = Color(0xFFBEC9C7),
    inverseSurface = Color(0xFF2B3231),
    inverseOnSurface = Color(0xFFECF2F0),
    inversePrimary = Color(0xFF80D5CF),
    scrim = Color(0xFF000000),
)
```

## Màu đế: `DeckColors`

Material 3 không có vai trò cho phím và trackpad, nên đế có bảng riêng, cung cấp qua `CompositionLocal` cạnh `MaterialTheme`.

```kotlin
@Immutable
data class DeckColors(
    val deckSurface: Color,
    val deckPalm: Color,
    val deckBar: Color,
    val deckKey: Color,
    val deckKeyPressed: Color,
    val deckKeyLabel: Color,
    val deckKeyLabelMuted: Color,
    val deckKeyEdge: Color,
    val deckModLatched: Color,
    val onDeckModLatched: Color,
    val deckLedOn: Color,
    val deckLedOff: Color,
    val deckTrackpad: Color,
    val deckTrackpadEdge: Color,
    val thumbActive: Color,
    val streamBg: Color,
    val streamDim: Color,
    val pill: Color,
    val onPill: Color,
    val pointerFill: Color,
    val pointerStroke: Color,
    val windowClose: Color,
    val onWindowClose: Color,
    val windowMinimize: Color,
    val onWindowMinimize: Color,
    val windowZoom: Color,
    val onWindowZoom: Color,
    val windowLightEdge: Color,
)

val DeckDark = DeckColors(
    deckSurface = Color(0xFF16171A),
    deckPalm = Color(0xFF16171A),
    deckBar = Color(0xFF0B0C0E),
    deckKey = Color(0xFF2B2D31),
    deckKeyPressed = Color(0xFF3A3D42),
    deckKeyLabel = Color(0xFFECEEF1),
    deckKeyLabelMuted = Color(0xFFA3A8B0),
    deckKeyEdge = Color(0xFF6A6F77),
    deckModLatched = Color(0xFF80D5CF),
    onDeckModLatched = Color(0xFF003735),
    deckLedOn = Color(0xFF4CD889),
    deckLedOff = Color(0xFF45484E),
    deckTrackpad = Color(0xFF202226),
    deckTrackpadEdge = Color(0xFF6A6F77),
    thumbActive = Color(0xFF80D5CF),
    streamBg = Color(0xFF000000),
    streamDim = Color(0x66000000),
    pill = Color(0xFFDDE4E2),
    onPill = Color(0xFF2B3231),
    pointerFill = Color(0xFF000000),
    pointerStroke = Color(0xFFFFFFFF),
    windowClose = Color(0xFFFF5F57),
    onWindowClose = Color(0xFF4D0000),
    windowMinimize = Color(0xFFFEBC2E),
    onWindowMinimize = Color(0xFF7A4500),
    windowZoom = Color(0xFF28C840),
    onWindowZoom = Color(0xFF00480A),
    windowLightEdge = Color(0x1FFFFFFF),
)

val DeckLight = DeckColors(
    deckSurface = Color(0xFFD4D7DB),
    deckPalm = Color(0xFFD4D7DB),
    deckBar = Color(0xFFC3C7CC),
    deckKey = Color(0xFFFBFBFC),
    deckKeyPressed = Color(0xFFE1E4E8),
    deckKeyLabel = Color(0xFF1C1E21),
    deckKeyLabelMuted = Color(0xFF5B6067),
    deckKeyEdge = Color(0xFF63686F),
    deckModLatched = Color(0xFF006A66),
    onDeckModLatched = Color(0xFFFFFFFF),
    deckLedOn = Color(0xFF13864A),
    deckLedOff = Color(0xFFC6CACE),
    deckTrackpad = Color(0xFFE4E6E9),
    deckTrackpadEdge = Color(0xFF6B7077),
    thumbActive = Color(0xFF006A66),
    streamBg = Color(0xFF000000),
    streamDim = Color(0x66000000),
    pill = Color(0xFF2B3231),
    onPill = Color(0xFFECF2F0),
    pointerFill = Color(0xFF000000),
    pointerStroke = Color(0xFFFFFFFF),
    windowClose = Color(0xFFFF5F57),
    onWindowClose = Color(0xFF4D0000),
    windowMinimize = Color(0xFFFEBC2E),
    onWindowMinimize = Color(0xFF7A4500),
    windowZoom = Color(0xFF28C840),
    onWindowZoom = Color(0xFF00480A),
    windowLightEdge = Color(0x59000000),
)

val LocalDeckColors = staticCompositionLocalOf { DeckDark }
```

## Chữ

`fontFamily` để mặc định (font hệ thống: SamsungOne trên Galaxy, Roboto nơi khác).

```kotlin
val SillTypography = Typography(
    displayLarge = TextStyle(fontSize = 57.sp, lineHeight = 64.sp, fontWeight = FontWeight.W400, letterSpacing = -0.25.sp),
    displayMedium = TextStyle(fontSize = 45.sp, lineHeight = 52.sp, fontWeight = FontWeight.W400),
    displaySmall = TextStyle(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.W400),
    headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.W400),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.W400),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.W400),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.W400),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.W500, letterSpacing = 0.15.sp),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.W500, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.W400, letterSpacing = 0.5.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.W400, letterSpacing = 0.25.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.W400, letterSpacing = 0.4.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.W500, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.W500, letterSpacing = 0.5.sp),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.W500, letterSpacing = 0.5.sp),
)

// Nhãn đế và số: không phóng to theo cỡ chữ hệ thống (chia cho fontScale khi vẽ phím).
object DeckType {
    val keyLetter = TextStyle(fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.W500)
    val keyLegend = TextStyle(fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.W500)
    val keyWord = TextStyle(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.W500)
    val keyFn = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.W500)
    val codeDigits = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.W500, letterSpacing = 0.08.em, fontFeatureSettings = "tnum")
    val numpadDigit = TextStyle(fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.W400, fontFeatureSettings = "tnum")
    val stat = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.W400, letterSpacing = 0.4.sp, fontFeatureSettings = "tnum")
}
```

## Hình dạng

```kotlin
val SillShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),   // radius-xs
    small = RoundedCornerShape(8.dp),        // radius-sm
    medium = RoundedCornerShape(12.dp),      // radius-md
    large = RoundedCornerShape(16.dp),       // radius-lg
    extraLarge = RoundedCornerShape(28.dp),  // radius-xl
)
val KeyShape = RoundedCornerShape(6.dp)      // radius-key
```

## Chuyển động

```kotlin
val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

fun <T> postureSpec() = tween<T>(durationMillis = 300, easing = Emphasized)          // duration-posture
fun <T> panelInSpec() = tween<T>(durationMillis = 300, easing = EmphasizedDecelerate) // duration-panel-in
fun <T> panelOutSpec() = tween<T>(durationMillis = 200, easing = EmphasizedAccelerate) // duration-panel-out
fun <T> aaSpec() = tween<T>(durationMillis = 250, easing = Emphasized)                // duration-aa
```

Khi `Settings.Global.ANIMATOR_DURATION_SCALE` là 0 (Xóa hiệu ứng chuyển động), dùng `snap()`.

## Rung

```kotlin
object SillHaptics {
    val key = if (SDK_INT >= 27) KEYBOARD_PRESS else KEYBOARD_TAP
    val click = VIRTUAL_KEY
    val rightClick = CONTEXT_CLICK
    val drag = if (SDK_INT >= 34) DRAG_START else LONG_PRESS
    val latch = if (SDK_INT >= 34) TOGGLE_ON else CLOCK_TICK
    val unlatch = if (SDK_INT >= 34) TOGGLE_OFF else CLOCK_TICK
    val detent = if (SDK_INT >= 34) SEGMENT_TICK else CLOCK_TICK
    val longPress = LONG_PRESS
    val reject = if (SDK_INT >= 30) REJECT else LONG_PRESS
    val confirm = if (SDK_INT >= 30) CONFIRM else NO_HAPTICS
}
// view.performHapticFeedback(SillHaptics.key)
```
