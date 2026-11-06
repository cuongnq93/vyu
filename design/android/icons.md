# Nhận diện icon

"Sill" là bậu cửa sổ: cái gờ mà ô cửa sổ tựa lên. Ở tư thế laptop, bản lề của chiếc Fold chính là cái bậu mà màn hình Mac tựa lên. Icon mới dùng chung cho Sill.app (thanh menu Mac) và app Android. Icon của app iOS và website giữ nguyên (`design/AppIcon.svg` không bị ghi đè).

## Ba hướng

Mỗi hướng có icon Mac, icon Android và glyph thanh menu (nhóm **Directions**; xem component **IconDirections**).

| Hướng | Dấu hiệu | Mac (máy gửi) | Android (máy nhận) | Ở 16 px |
|---|---|---|---|---|
| **A · Bậu cửa** (khuyến nghị) | Một tấm kính 16:10 và một cái bậu bạc nhô ra hai bên | Tấm kính nhấc khỏi bậu, để lại vệt teal trên bậu: cửa sổ đi ra | Tấm kính tựa trên bậu, bậu là bản lề, dưới bản lề là nửa đế: cửa sổ đến, trên máy gập | Khung chữ nhật trên một vạch: rõ |
| B · Nếp gập | Hai mảnh ghép tại một nếp: mảnh trên là kính, mảnh dưới bạc | Mảnh kính nghiêng tách khỏi mảnh dưới | Hai mảnh liền, mảnh dưới thu nhỏ theo phối cảnh | Rõ, nhưng giống icon "laptop" chung chung |
| C · Mép kính | Tấm kính nhìn từ cạnh, đứng trên bậu, kèm vệt sáng | Tấm kính nghiêng ra | Tấm kính đứng thẳng trên bản lề | Chỉ còn hai nét: dễ lẫn |

**Khuyến nghị A.** Nó nói đúng tên (cửa sổ và bậu), hai thành viên khác nhau đúng một ý (nhấc ra / tựa vào), và hình học đơn giản nhất: ba hình chữ nhật bo góc, vẽ lại được trong `StatusGlyph.swift` và VectorDrawable mà không mất gì.

## Họ icon A

- **Màu:** nền icon Mac là than chì (`deck-surface` của theme tối, gradient hai điểm); nền icon Android là `primary` của theme sáng đậm dần (#00756f → #00423f). Tấm kính luôn là teal sáng (#b7f7f1 → #6cc9c2), cùng họ với `primary`; bậu luôn bạc (#f3f5f7 → #aeb3ba), như đế Silver. Dải tiêu đề của tấm kính #2f9f97.
- **Hình học:** tấm kính 16:10, bo 52/600 cạnh ngắn; bậu rộng hơn tấm kính 1/3, bo bằng nửa chiều cao. Không chữ, không logo Apple, không hình máy cụ thể.
- **Không bóng, không blur** trong icon Android; mỗi gradient tối đa hai điểm dừng.

## Mac

| Tài sản | File | Quy cách |
|---|---|---|
| Master macOS 26+ | `mac_icon.svg` | 1024 × 1024, vuông đầy, không tự bo. Ba nhóm có tên cho Icon Composer: `background`, `sill`, `pane`. Nội dung trong 112–912 ngang |
| macOS 14–15 | `mac_icon_legacy.svg` | Thân squircle 824 trong khung 1024 (bo 185), bóng đổ dy 12, blur 14, 32 % đen; xuất PNG 1024 |
| Cỡ nhỏ 16 và 32 | `mac_icon_small.svg` | Bỏ các dòng chữ giả trong tấm kính và vệt trên bậu; bậu dày hơn. Xuất PNG 16, 32 (@1x, @2x) |
| Thanh menu, 4 trạng thái | `menubar_idle.svg`, `menubar_connected.svg`, `menubar_streaming.svg`, `menubar_attention.svg` | Ảnh template, mực đen trên nền trong, khung 21 × 18 pt, hình cao 16 pt |

**Glyph thanh menu**, toạ độ trên lưới point để vẽ lại trong `StatusGlyph.swift`:

| Phần | Hình học |
|---|---|
| Tấm kính (viền) | Hình chữ nhật bo 1,5 từ (4, 1) tới (17, 12), viền dày 1,5 (khoét bằng even-odd) |
| Bậu | Hình chữ nhật bo 1,5 từ (1, 14) tới (20, 17) |
| idle | Chỉ hai phần trên |
| connected | Thêm chấm tròn bán kính 2 ở (10,5; 6,5) |
| streaming | Thêm ô đặc 6 × 4 bo 0,75 ở (7,5; 4,5) |
| attention | Huy hiệu tròn bán kính 3,25 ở (17,5; 14,5); bậu bị cắt chừa khe quanh huy hiệu |

## Android

| Tài sản | File | Quy cách |
|---|---|---|
| Adaptive, nền | `android_icon_background.svg` | 108 × 108 dp, gradient teal hai điểm |
| Adaptive, hình | `android_icon_foreground.svg` | 108 × 108 dp. Tấm kính (34, 30)–(74, 55), bậu (26, 57)–(82, 64), nửa đế (32, 66)–(76, 78): mọi góc nằm trong vòng tròn an toàn đường kính 66 dp |
| Monochrome | `android_icon_monochrome.svg` | Cùng khung; một màu, nửa đế 55 % độ đậm để vẫn đọc ra hai nửa khi hệ thống tô |
| Xem trước gộp | `android_icon.svg` | Nền + hình, chỉ để làm bảng mặt nạ |
| Icon 512 | xuất từ `android_icon.svg` | PNG 512 × 512, 32-bit, vùng 72 dp ở giữa phóng ra cả khung |
| Splash (Android 12+) | `android_icon_foreground.svg` trên `android_icon_background.svg` | Icon có nền, khung 240 dp, nội dung trong vòng 160 dp. Màu nền splash: `surface` (#0e1514 tối, #f4fbf9 sáng) |
| Thông báo | `android_notification.svg` | 24 × 24 dp, trắng đặc trên nền trong: tấm kính, bậu, nửa đế |

Mọi icon Android đổi được sang VectorDrawable: không filter, không blur, không `<text>`, không mask phức tạp. Lập trình viên chuyển SVG sang VectorDrawable.

## Glyph trong app

Nhóm **Glyphs**: lưới 24 dp, nét 2 dp, đầu và góc bo, mực đen (tô lại khi dùng). Dùng cùng Material Symbols Rounded (weight 400, grade 0, optical size 24).

| Nhóm | Glyph |
|---|---|
| Thanh Sill và hàng 1 | `desktop`, `aa` (Apps, Keyboard, Settings, Disconnect lấy từ Material Symbols: `apps`, `keyboard`, `settings`, `link_off`) |
| Nút cửa sổ | `window_close`, `window_minimize`, `window_zoom` (vẽ trên vòng tròn `size-window-light`, màu `on-window-*`) |
| Mac | `mac` (Material Symbols cho Thêm Mac `add`, Quét QR `qr_code_scanner`, Đã ghép đôi `link`, Chưa ghép đôi `link_off`, Cần cập nhật `system_update`, Wi-Fi `wifi`, ở xa `vpn_lock`, internet `public`) |
| Nhãn phím | `key_command`, `key_option`, `key_control`, `key_shift`, `key_capslock`, `key_delete`, `key_return`, `key_tab`, `key_escape`, `key_globe`, `key_arrow_left`, `key_arrow_up`, `key_arrow_down`, `key_arrow_right` |
| Con trỏ | `pointer`: mũi tên dự phòng, thân `pointer-fill`, viền `pointer-stroke` (glyph duy nhất có hai màu cố định) |
