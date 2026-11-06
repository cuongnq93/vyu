# Sill Android: token

Sinh từ `tokens.json` của Design System "Sill Android" (artifact https://claude.ai/artifact/S4pUn4g2U9KeWBJaWU5z1F), 2026-10-26. Theo §8 và §11.2 của `docs/superpowers/specs/2026-10-26-android-redesign-icons-design-brief.md`.

Đơn vị: dp cho kích thước, sp cho chữ. Theme theo chế độ hệ thống: **Tối · Graphite** (theme chính) và **Sáng · Silver**. Màu động của Android tắt. Giá trị ghi `= tên` là bí danh của token khác.

## Màu

| Token | Sáng | Tối | Vai trò Material 3 / Compose | Dùng cho |
|---|---|---|---|---|
| `primary` | `#006a66` | `#80d5cf` | `ColorScheme.primary` | Màu thương hiệu (pane teal, màu mép tấm kính). Nút chính, công tắc bật, thanh tiến trình, chữ nhấn trên `surface` và mọi `surface-container-*`. Cùng màu tấm kính trong icon mới. |
| `on-primary` | `#ffffff` | `#003735` | `ColorScheme.onPrimary` | Chữ và glyph trên nền `primary` (nút Filled, công tắc). |
| `primary-container` | `#9cf2eb` | `#00504c` | `ColorScheme.primaryContainer` | Nền nhạt của vùng được chọn: hàng Mac đang kết nối, chip đang chọn, nút Tonal. |
| `on-primary-container` | `#00504c` | `#9cf2eb` | `ColorScheme.onPrimaryContainer` | Chữ và glyph trên `primary-container`. |
| `secondary` | `#4a6361` | `#b0ccc9` | `ColorScheme.secondary` | Nhấn phụ: glyph trong hàng danh sách, nhãn phụ có màu. Chữ trên `surface`. |
| `on-secondary` | `#ffffff` | `#1c3533` | `ColorScheme.onSecondary` | Chữ trên nền `secondary`. |
| `secondary-container` | `#cce8e5` | `#324b49` | `ColorScheme.secondaryContainer` | Nền chip trạng thái trung tính (Paired, Open), nút Tonal phụ. |
| `on-secondary-container` | `#324b49` | `#cce8e5` | `ColorScheme.onSecondaryContainer` | Chữ và glyph trên `secondary-container`. |
| `tertiary` | `#7c5800` | `#f0be50` | `ColorScheme.tertiary` | Cần chú ý nhưng không phải lỗi: Mac cần cập nhật Sill, đường truyền không theo kịp. Luôn đi kèm chữ hoặc glyph. Chữ trên `surface`. |
| `on-tertiary` | `#ffffff` | `#412d00` | `ColorScheme.onTertiary` | Chữ trên nền `tertiary`. |
| `tertiary-container` | `#ffdea6` | `#5e4200` | `ColorScheme.tertiaryContainer` | Nền chip và thẻ cần chú ý (Update Sill on the Mac, thẻ thiếu quyền mạng cục bộ). |
| `on-tertiary-container` | `#5e4200` | `#ffdea6` | `ColorScheme.onTertiaryContainer` | Chữ và glyph trên `tertiary-container`. |
| `error` | `#ba1a1a` | `#ffb4ab` | `ColorScheme.error` | Lỗi: mã ghép đôi sai, không tìm thấy Mac, dòng lỗi dưới ô nhập. Chữ trên `surface` và `surface-container-*`; luôn có câu giải thích. |
| `on-error` | `#ffffff` | `#690005` | `ColorScheme.onError` | Chữ trên nền `error`. |
| `error-container` | `#ffdad6` | `#93000a` | `ColorScheme.errorContainer` | Nền thẻ lỗi. |
| `on-error-container` | `#93000a` | `#ffdad6` | `ColorScheme.onErrorContainer` | Chữ trên `error-container`. |
| `surface` | `#f4fbf9` | `#0e1514` | `ColorScheme.surface` | Nền các màn khung: kết nối, ghép đôi, Thêm Mac. Không dùng cho màn stream (xem `stream-bg`). |
| `surface-dim` | `#d5dbda` | `#0e1514` | `ColorScheme.surfaceDim` | Nền mờ nhất của khung, sau sheet và dialog. |
| `surface-bright` | `#f4fbf9` | `#343b3a` | `ColorScheme.surfaceBright` | Nền sáng nhất của khung. |
| `surface-container-lowest` | `#ffffff` | `#090f0f` | `ColorScheme.surfaceContainerLowest` | Ô nhập (ô mã 12 số, ô địa chỉ) trên `surface-container`. |
| `surface-container-low` | `#eef5f3` | `#161d1c` | `ColorScheme.surfaceContainerLow` | Thẻ danh sách Mac trên `surface`. |
| `surface-container` | `#e9efee` | `#1a2120` | `ColorScheme.surfaceContainer` | Panel Settings và ngăn Apps (đè lên hình ở nửa trên). |
| `surface-container-high` | `#e3eae8` | `#252b2a` | `ColorScheme.surfaceContainerHigh` | Sheet từ dưới lên ở màn ngoài; hàng đang nhấn trong danh sách. |
| `surface-container-highest` | `#dde4e2` | `#2f3635` | `ColorScheme.surfaceContainerHighest` | Ô tìm kiếm trong ngăn Apps, track của thanh trượt. |
| `on-surface` | `#161d1c` | `#dde4e2` | `ColorScheme.onSurface` | Chữ chính trên `surface` và mọi `surface-container-*`. |
| `on-surface-variant` | `#3f4948` | `#bec9c7` | `ColorScheme.onSurfaceVariant` | Chữ phụ (tên địa chỉ, dòng tóm tắt `1512×982 · 60 fps`), glyph trong hàng. Trên `surface` và mọi `surface-container-*`. |
| `outline` | `#6f7978` | `#899391` | `ColorScheme.outline` | Viền ô nhập, nút Outlined, đường chia có nghĩa. Đạt 3:1 trên `surface` và `surface-container-highest`. |
| `outline-variant` | `#bec9c7` | `#3f4948` | `ColorScheme.outlineVariant` | Đường chia trang trí giữa các hàng (không mang nghĩa, không cần 3:1). |
| `inverse-surface` | `#2b3231` | `#dde4e2` | `ColorScheme.inverseSurface` | Nền viên thuốc trạng thái trên hình và Snackbar. |
| `inverse-on-surface` | `#ecf2f0` | `#2b3231` | `ColorScheme.inverseOnSurface` | Chữ trên `inverse-surface`. |
| `inverse-primary` | `#80d5cf` | `#006a66` | `ColorScheme.inversePrimary` | Vòng chờ và nút hành động trong viên thuốc và Snackbar (trên `inverse-surface`). |
| `scrim` | `#000000` | `#000000` | `ColorScheme.scrim` | Lớp phủ sau dialog (dùng với alpha 32 %). |
| `stream-bg` | `#000000` | `#000000` | `DeckColors.streamBg` (riêng của Sill) | Nền màn stream và viền letterbox, ở cả hai theme. Nửa trên ở tư thế laptop luôn đen. |
| `stream-dim` | `#00000066` | `#00000066` | `DeckColors.streamDim` (riêng của Sill) | Phủ lên khung hình cuối khi đang kết nối lại (40 % đen). |
| `pointer-fill` | `#000000` | `#000000` | `DeckColors.pointerFill` (riêng của Sill) | Thân mũi tên con trỏ dự phòng, khi Mac chưa gửi hình con trỏ. |
| `pointer-stroke` | `#ffffff` | `#ffffff` | `DeckColors.pointerStroke` (riêng của Sill) | Viền 1,5 dp của mũi tên con trỏ dự phòng, để thấy trên mọi nội dung. |
| `pill` | = `inverse-surface` (#2b3231) | = `inverse-surface` (#dde4e2) | `DeckColors.pill` (riêng của Sill) | Viên thuốc trạng thái đè lên hình (Reconnecting to ‹Mac›…). Bí danh của `inverse-surface`. |
| `on-pill` | = `inverse-on-surface` (#ecf2f0) | = `inverse-on-surface` (#2b3231) | `DeckColors.onPill` (riêng của Sill) | Chữ trong viên thuốc trạng thái. Bí danh của `inverse-on-surface`. |
| `deck-surface` | `#d4d7db` | `#16171a` | `DeckColors.deckSurface` (riêng của Sill) | Mặt đế: nền nửa dưới ở tư thế laptop và nền bàn phím Mac neo đáy ở tư thế book. Than chì ở theme tối, bạc ở theme sáng. |
| `deck-palm` | = `deck-surface` (#d4d7db) | = `deck-surface` (#16171a) | `DeckColors.deckPalm` (riêng của Sill) | Chỗ kê tay hai bên trackpad. Cùng màu mặt đế, không viền, không nhận chạm: trông là bề mặt, không phải nút. |
| `deck-bar` | `#c3c7cc` | `#0b0c0e` | `DeckColors.deckBar` (riêng của Sill) | Nền thanh Sill (dải lõm ở chỗ hàng phím chức năng). |
| `deck-key` | `#fbfbfc` | `#2b2d31` | `DeckColors.deckKey` (riêng của Sill) | Mặt phím của bàn phím Mac, nút trên thanh Sill, phím bàn phím số khi ghép đôi. |
| `deck-key-pressed` | `#e1e4e8` | `#3a3d42` | `DeckColors.deckKeyPressed` (riêng của Sill) | Mặt phím trong lúc ngón tay đang chạm (kèm `key-pressed`). |
| `deck-key-label` | `#1c1e21` | `#eceef1` | `DeckColors.deckKeyLabel` (riêng của Sill) | Nhãn phím (chữ cái, ký hiệu ⌘ ⌥ ⌃ ⇧) trên `deck-key`, `deck-key-pressed` và `deck-bar`. |
| `deck-key-label-muted` | `#5b6067` | `#a3a8b0` | `DeckColors.deckKeyLabelMuted` (riêng của Sill) | Nhãn phụ: ký tự trên của phím hai ký tự (! trên 1), chữ 'command' dưới ⌘, gợi ý trên trackpad. Trên `deck-key`, `deck-key-pressed` và `deck-trackpad`. |
| `deck-key-edge` | `#63686f` | `#6a6f77` | `DeckColors.deckKeyEdge` (riêng của Sill) | Viền 1 dp của phím và nút trên thanh Sill. Đạt 3:1 so với `deck-surface` và `deck-bar`. |
| `deck-mod-latched` | = `primary` (#006a66) | = `primary` (#80d5cf) | `DeckColors.deckModLatched` (riêng của Sill) | Modifier đang chốt hoặc khóa (⇧ ⌃ ⌥ ⌘): tô kín mặt phím. Bí danh của `primary`. |
| `on-deck-mod-latched` | = `on-primary` (#ffffff) | = `on-primary` (#003735) | `DeckColors.onDeckModLatched` (riêng của Sill) | Nhãn của modifier đang chốt, và vạch khóa 2 dp dưới nhãn. Bí danh của `on-primary`. |
| `deck-led-on` | `#13864a` | `#4cd889` | `DeckColors.deckLedOn` (riêng của Sill) | Đèn caps lock bật (chấm 4 dp góc trên trái phím). Đạt 3:1 trên `deck-key`. |
| `deck-led-off` | `#c6cace` | `#45484e` | `DeckColors.deckLedOff` (riêng của Sill) | Đèn caps lock tắt. |
| `deck-trackpad` | `#e4e6e9` | `#202226` | `DeckColors.deckTrackpad` (riêng của Sill) | Mặt kính trackpad, sáng hơn (tối) hoặc nhạt hơn (sáng) mặt đế một chút. |
| `deck-trackpad-edge` | `#6b7077` | `#6a6f77` | `DeckColors.deckTrackpadEdge` (riêng của Sill) | Viền trong 1 dp của trackpad. Đạt 3:1 so với `deck-surface` và `deck-trackpad`. |
| `thumb-active` | = `primary` (#006a66) | = `primary` (#80d5cf) | `DeckColors.thumbActive` (riêng của Sill) | Viền 2 dp quanh thumbnail của cửa sổ đang xem trên thanh Sill. Bí danh của `primary`; luôn kèm vạch dưới (không chỉ dựa vào màu). |
| `window-close` | `#ff5f57` | `#ff5f57` | `DeckColors.windowClose` (riêng của Sill) | Nút đóng cửa sổ (đỏ), chỉ trong bộ ba nút cửa sổ. |
| `on-window-close` | `#4d0000` | `#4d0000` | `DeckColors.onWindowClose` (riêng của Sill) | Glyph × trên `window-close`. |
| `window-minimize` | `#febc2e` | `#febc2e` | `DeckColors.windowMinimize` (riêng của Sill) | Nút thu nhỏ (vàng), chỉ trong bộ ba nút cửa sổ. |
| `on-window-minimize` | `#7a4500` | `#7a4500` | `DeckColors.onWindowMinimize` (riêng của Sill) | Glyph − trên `window-minimize`. |
| `window-zoom` | `#28c840` | `#28c840` | `DeckColors.windowZoom` (riêng của Sill) | Nút toàn màn hình (xanh), chỉ trong bộ ba nút cửa sổ. |
| `on-window-zoom` | `#00480a` | `#00480a` | `DeckColors.onWindowZoom` (riêng của Sill) | Glyph mở rộng trên `window-zoom`. |
| `window-light-edge` | `#00000059` | `#ffffff1f` | `DeckColors.windowLightEdge` (riêng của Sill) | Viền 1 dp quanh mỗi nút cửa sổ, để vòng tròn tách khỏi nền sáng. Nghĩa của nút nằm ở glyph (luôn hiện), không ở màu. |
| `spec-fold` | `#ff4d8d` | `#ff4d8d` | Không (chỉ mockup, redline) | Chỉ dùng trong mockup và redline: tô gạch dải nếp gập 24 dp. Không bao giờ xuất hiện trong app. |
| `spec-redline` | `#ff3b30` | `#ff3b30` | Không (chỉ mockup, redline) | Chỉ dùng trong redline: đường kích thước và số đo. |

## Chữ

Họ chữ `sans`: `SamsungOne, "Roboto Flex", Roboto, sans-serif` (font hệ thống; không dùng SF). Nhóm **Số** bật `fontFeatureSettings = "tnum"`.

### Material 3

Thang chữ Material 3 cho các màn khung, đơn vị sp. Phóng to theo cỡ chữ hệ thống (tới 200 %).

| Token | Cỡ / dòng | Độ đậm | Giãn chữ | Compose | Dùng cho |
|---|---|---|---|---|---|
| `display-large` | 57 / 64 sp | 400 | -0.25px | `Typography.displayLarge` | Không dùng ở màn nào hiện nay; giữ cho đủ thang Compose. |
| `display-medium` | 45 / 52 sp | 400 | 0 | `Typography.displayMedium` | Không dùng ở màn nào hiện nay. |
| `display-small` | 36 / 44 sp | 400 | 0 | `Typography.displaySmall` | Tiêu đề 'Sill' ở màn kết nối, tư thế book. |
| `headline-large` | 32 / 40 sp | 400 | 0 | `Typography.headlineLarge` | Ít dùng; tiêu đề màn khung khi có nhiều chỗ. |
| `headline-medium` | 28 / 36 sp | 400 | 0 | `Typography.headlineMedium` | Tiêu đề 'Sill' ở màn kết nối, tư thế laptop và màn ngoài. |
| `headline-small` | 24 / 32 sp | 400 | 0 | `Typography.headlineSmall` | Tiêu đề thẻ ghép đôi, dialog. |
| `title-large` | 22 / 28 sp | 400 | 0 | `Typography.titleLarge` | Tiêu đề panel Settings, ngăn Apps, sheet. |
| `title-medium` | 16 / 24 sp | 500 | 0.15px | `Typography.titleMedium` | Tên Mac trong hàng danh sách; tiêu đề nhóm trong Settings. |
| `title-small` | 14 / 20 sp | 500 | 0.1px | `Typography.titleSmall` | Tiêu đề danh sách, nhãn nhóm. |
| `body-large` | 16 / 24 sp | 400 | 0.5px | `Typography.bodyLarge` | Câu giới thiệu, nội dung hàng Settings. |
| `body-medium` | 14 / 20 sp | 400 | 0.25px | `Typography.bodyMedium` | Hướng dẫn, dòng trạng thái và lỗi dưới danh sách. |
| `body-small` | 12 / 16 sp | 400 | 0.4px | `Typography.bodySmall` | Chú thích, dòng lỗi dưới ô nhập, footnote. |
| `label-large` | 14 / 20 sp | 500 | 0.1px | `Typography.labelLarge` | Nhãn nút, tab. |
| `label-medium` | 12 / 16 sp | 500 | 0.5px | `Typography.labelMedium` | Nhãn chip trạng thái, nhãn nút trên thanh Sill và hàng 1. |
| `label-small` | 11 / 16 sp | 500 | 0.5px | `Typography.labelSmall` | Huy hiệu, chữ rất ngắn. |

### Đế

Nhãn phím và thanh Sill. Không phóng to theo cỡ chữ hệ thống: phím có kích thước cố định như bàn phím thật.

| Token | Cỡ / dòng | Độ đậm | Giãn chữ | Compose | Dùng cho |
|---|---|---|---|---|---|
| `key-letter` | 15 / 18 sp | 500 | 0 | `DeckType.keyLetter` | Chữ cái in hoa, căn giữa phím; ký tự đơn như ; ' , . /. |
| `key-legend` | 12 / 14 sp | 500 | 0 | `DeckType.keyLegend` | Phím hai ký tự (! trên 1, { trên [): hai dòng, dòng trên `deck-key-label-muted`. |
| `key-word` | 10 / 12 sp | 500 | 0 | `DeckType.keyWord` | Chữ dưới ký hiệu trên phím đặc biệt (command, option, control, shift, return, delete, tab, caps lock), căn trái dưới. |
| `key-fn` | 12 / 16 sp | 500 | 0 | `DeckType.keyFn` | F1–F12 trên thanh Sill khi giữ fn; nhãn esc. |

### Số

Số liệu và mã. Luôn bật chữ số cùng độ rộng (fontFeatureSettings = "tnum").

| Token | Cỡ / dòng | Độ đậm | Giãn chữ | Compose | Dùng cho |
|---|---|---|---|---|---|
| `code-digits` | 28 / 36 sp | 500 | 0.08em | `DeckType.codeDigits` | Ô mã ghép đôi 12 số, ba nhóm bốn số. |
| `numpad-digit` | 28 / 32 sp | 400 | 0 | `DeckType.numpadDigit` | Phím của bàn phím số trên đế khi ghép đôi. |
| `stat` | 12 / 16 sp | 400 | 0.4px | `DeckType.stat` | Dòng tóm tắt phiên trong Settings, số độ trễ. |

## Khoảng cách

Đơn vị dp (px trong preview web = dp trên Android). Lưới 4 dp.

| Token | Giá trị | Material 3 / Compose | Dùng cho |
|---|---|---|---|
| `space-1` | 4 dp | Không | Khe giữa các phím (`size-key-gap`), khe glyph và nhãn. |
| `space-2` | 8 dp | Không | Đệm trong nút thanh Sill; khoảng giữa thanh Sill và bàn phím; lề hình ở màn ngoài. |
| `space-3` | 12 dp | Không | Khoảng giữa các hàng liên quan; lề dưới đế; nửa dải nếp gập. |
| `space-4` | 16 dp | Không | Lề ngang của đế và của mọi màn khung; đệm panel. |
| `space-5` | 20 dp | Không | Đệm trong thẻ lớn (thẻ ghép đôi). |
| `space-6` | 24 dp | Không | Khoảng giữa các nhóm trong Settings và giữa các phần màn kết nối. |
| `space-8` | 32 dp | Không | Khoảng trên tiêu đề màn khung. |
| `space-12` | 48 dp | Không | Khoảng lớn nhất; vùng chạm tối thiểu của màn khung. |

## Kích thước bố cục

Kích thước bố cục ở Fold8 với mật độ giả định 2,625 (420 dpi). Dựng theo tỉ lệ vùng; số dp để vẽ mockup và làm điểm xuất phát.

| Token | Giá trị | Material 3 / Compose | Dùng cho |
|---|---|---|---|
| `size-fold-half` | 12 dp | Không | Nửa dải nếp gập: không có gì chạm được và không có chữ trong 12 dp mỗi bên đường gập. |
| `size-deck-margin` | 16 dp | Không | Lề trái phải của đế; giữ phím ngoài vùng vuốt Back của Android. |
| `size-sill-bar` | 40 dp | Không | Chiều cao thanh Sill trên đế. |
| `size-book-bar` | 56 dp | Không | Chiều cao thanh Sill nằm ngang ở tư thế book. |
| `size-key-height` | 38 dp | Không | Chiều cao mặt phím; cũng là cạnh nhỏ nhất cho phép của một phím. |
| `size-key-gap` | 4 dp | Không | Khe giữa hai phím, ngang và dọc. |
| `size-key-pitch-y` | 42 dp | Không | Bước dọc của hàng phím (phím 38 + khe 4). |
| `size-key-unit` | 46.6 dp | Không | 1u: bước ngang của một phím chữ ở Fold8, (672 + 4) ÷ 14,5. Phím rộng n·u trừ `size-key-gap`. |
| `size-key-unit-ultra` | 57.3 dp | Không | 1u ở Fold8 Ultra, (827 + 4) ÷ 14,5. |
| `size-trackpad-width` | 280 dp | Không | Chiều rộng trackpad ở Fold8 (≈46 mm), căn giữa. |
| `size-trackpad-height` | 174 dp | Không | Chiều cao trackpad ở Fold8 (≈16:10). |
| `size-panel-width` | 360 dp | Không | Chiều rộng panel Settings và ngăn Apps ở nửa trên. |
| `size-thumb-height` | 28 dp | Không | Chiều cao thumbnail cửa sổ trong thanh Sill (rộng 45 dp, 16:10). |
| `size-window-light` | 20 dp | Không | Đường kính một nút cửa sổ (đóng, thu nhỏ, toàn màn hình); vùng chạm 48 dp. |
| `size-pill` | 36 dp | Không | Chiều cao viên thuốc trạng thái trên hình. |
| `size-touch-min` | 48 dp | Không | Vùng chạm tối thiểu ở các màn khung. |
| `size-glyph` | 24 dp | Không | Glyph trong app (lưới Material Symbols). |
| `size-key-glyph` | 14 dp | Không | Ký hiệu vector trên phím (⌘ ⌥ ⌃ ⇧ ⇪ ⌫ ⏎ ⇥ 🌐). |

## Bo góc

Thang hình dạng Material 3 cộng hai bán kính riêng của đế.

| Token | Giá trị | Material 3 / Compose | Dùng cho |
|---|---|---|---|
| `radius-xs` | 4 dp | `Shapes.extraSmall` | Thumbnail cửa sổ, đèn caps lock, huy hiệu icon app trên thumbnail. |
| `radius-sm` | 8 dp | `Shapes.small` | Nút trên thanh Sill, chip, menu. |
| `radius-md` | 12 dp | `Shapes.medium` | Trackpad, thẻ danh sách Mac, ô nhập mã. |
| `radius-lg` | 16 dp | `Shapes.large` | Panel Settings và ngăn Apps ở nửa trên. |
| `radius-xl` | 28 dp | `Shapes.extraLarge` | Sheet từ dưới lên ở màn ngoài, dialog, thẻ ghép đôi. |
| `radius-full` | 9999 dp | `CircleShape` / `RoundedCornerShape(50)` | Nút Material 3, viên thuốc trạng thái, nút cửa sổ, thanh trượt Aa. |
| `radius-key` | 6 dp | `KeyShape` (riêng của Sill) | Mặt phím của bàn phím Mac và bàn phím số. |

## Độ nổi và bóng

Độ nổi Material 3 cho lớp nằm trên hình, và bóng phím riêng của đế. Theme tối dùng bóng đặc hơn.

| Token | Sáng | Tối | Material 3 | Dùng cho |
|---|---|---|---|---|
| `elevation-1` | `0 1px 2px #0000004d, 0 1px 3px 1px #00000026` | `0 1px 2px #0000004d, 0 1px 3px 1px #00000026` | Elevation level 1 | Thẻ danh sách Mac, nút nổi. |
| `elevation-2` | `0 1px 2px #0000004d, 0 2px 6px 2px #00000026` | `0 1px 2px #0000004d, 0 2px 6px 2px #00000026` | Elevation level 2 | Viên thuốc trạng thái trên hình; thumbnail đang nhấc lên. |
| `elevation-3` | `0 1px 3px #0000004d, 0 4px 8px 3px #00000026` | `0 1px 3px #0000004d, 0 4px 8px 3px #00000026` | Elevation level 3 | Panel Settings, ngăn Apps, bộ ba nút cửa sổ: mọi lớp đè lên hình. |
| `key-rest` | `0 1px 1px #0000002e` | `0 1px 0 #000000b3` | Không (riêng của Sill) | Bóng nhẹ dưới mỗi phím đang nghỉ: phím rời, nổi khỏi mặt đế. |
| `key-pressed` | `inset 0 1px 2px #00000033` | `inset 0 1px 2px #00000080` | Không (riêng của Sill) | Phím đang bấm: mất bóng ngoài, lún vào. |
| `focus-ring` | `0 0 0 2px #f4fbf9, 0 0 0 4px #006a66` | `0 0 0 2px #0e1514, 0 0 0 4px #80d5cf` | Không (riêng của Sill) | Vòng focus bàn phím ở màn khung: khe 2 dp màu nền rồi 2 dp `primary` đặc (đạt 3:1 trên mọi `surface`). |

## Độ mờ

Độ mờ của trạng thái (lớp trạng thái Material 3) và của đế khi không có phiên.

| Token | Giá trị | Dùng cho |
|---|---|---|
| `opacity-disabled` | `0.38` | Nội dung bị tắt; đế khi không có phiên (đang kết nối, đang kết nối lại); các nút khác khi Aa mở. |
| `opacity-hover` | `0.08` | Lớp trạng thái hover (chuột hoặc bút trên màn khung). |
| `opacity-pressed` | `0.10` | Lớp trạng thái nhấn và focus ở màn khung. |
| `opacity-dragged` | `0.16` | Thumbnail đang kéo đổi chỗ. |
| `opacity-scrim` | `0.32` | Alpha của `scrim` sau dialog. |

## Thời lượng

Thời lượng chuyển động. Khi bật Xóa hiệu ứng chuyển động: mọi giá trị coi như 0.

| Token | Giá trị | Dùng cho |
|---|---|---|
| `duration-key-up` | `100ms` | Phím trở về sau khi nhấc tay. Lúc chạm xuống thì đổi ngay (0 ms). |
| `duration-thumb-lift` | `150ms` | Thumbnail nhấc lên khi giữ để kéo; nút cửa sổ hiện ra. |
| `duration-panel-out` | `200ms` | Panel và ngăn Apps đóng. |
| `duration-aa` | `250ms` | Nút Aa mở thành thanh trượt và thu lại. |
| `duration-crossfade` | `250ms` | Chuyển mờ sang và rời màn ngoài. |
| `duration-panel-in` | `300ms` | Panel Settings và ngăn Apps mở. |
| `duration-posture` | `300ms` | Đổi tư thế book ↔ laptop: hình trượt lên, đế trồi lên từ đường gập. Không vượt 300 ms. |
| `duration-hint-fade` | `500ms` | Gợi ý trên trackpad và gợi ý tư thế laptop mờ đi. |
| `duration-hint` | `4000ms` | Thời gian một gợi ý lần đầu ở lại trước khi mờ. |

## Đường cong

Đường cong Material 3 (Compose: EmphasizedEasing, EmphasizedDecelerateEasing…).

| Token | Giá trị | Dùng cho |
|---|---|---|
| `easing-emphasized` | `cubic-bezier(0.2, 0, 0, 1)` | Đổi tư thế, nút Aa mở ra: chuyển động lớn có điểm nhấn. |
| `easing-emphasized-decelerate` | `cubic-bezier(0.05, 0.7, 0.1, 1)` | Panel, ngăn Apps, viên thuốc đi vào. |
| `easing-emphasized-accelerate` | `cubic-bezier(0.3, 0, 0.8, 0.15)` | Panel, ngăn Apps, viên thuốc đi ra. |
| `easing-standard` | `cubic-bezier(0.2, 0, 0, 1)` | Chuyển nhỏ: thumbnail nhấc lên, đổi trạng thái chip. |
| `easing-standard-decelerate` | `cubic-bezier(0, 0, 0, 1)` | Thành phần nhỏ đi vào: nút cửa sổ hiện ra. |
| `easing-standard-accelerate` | `cubic-bezier(0.3, 0, 1, 1)` | Thành phần nhỏ đi ra. |
| `easing-linear` | `linear` | Chỉ cho chuyển mờ (crossfade) và vòng chờ. |

## Rung

Hằng số HapticFeedbackConstants gần nhất cho mỗi loại rung. Hằng số từ API 34 có giá trị dự phòng ghi trong cách dùng.

| Token | Giá trị | Dùng cho |
|---|---|---|
| `haptic-key` | `KEYBOARD_PRESS` | Mỗi lần chạm phím trên bàn phím Mac và bàn phím số. Dưới API 27: KEYBOARD_TAP. Tắt được bằng 'Rung khi gõ'. |
| `haptic-click` | `VIRTUAL_KEY` | Chạm một ngón trên trackpad (click). |
| `haptic-right-click` | `CONTEXT_CLICK` | Chạm hai ngón trên trackpad (click phải). |
| `haptic-drag` | `DRAG_START` | Giữ rồi kéo trên trackpad; thumbnail bắt đầu kéo đổi chỗ. Dưới API 34: LONG_PRESS. |
| `haptic-latch` | `TOGGLE_ON` | Modifier chuyển sang chốt hoặc khóa. Dưới API 34: CLOCK_TICK. |
| `haptic-unlatch` | `TOGGLE_OFF` | Modifier tự nhả hoặc được mở khóa. Dưới API 34: CLOCK_TICK. |
| `haptic-detent` | `SEGMENT_TICK` | Mỗi nấc của thanh trượt Aa. Dưới API 34: CLOCK_TICK. |
| `haptic-long-press` | `LONG_PRESS` | Nhấn giữ thumbnail: ba nút cửa sổ hiện ra. |
| `haptic-reject` | `REJECT` | Mac từ chối một lựa chọn trong Settings, giá trị quay về. Dưới API 30: LONG_PRESS. |
| `haptic-confirm` | `CONFIRM` | Ghép đôi thành công. Dưới API 30: không rung. |
