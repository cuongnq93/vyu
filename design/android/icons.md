# Nhận diện icon

Dấu hiệu của Vyu là **hai cửa sổ**: một cửa sổ ở sau, cửa sổ bạn đang xem ở trước, và con trỏ của chiếc Mac đó nằm trong cửa sổ trước, trên nền gradient san hô (#FF8A5C xuống #D92E62). Cùng một dấu hiệu dùng cho Vyu.app (icon và thanh menu trên Mac), app iOS, app Android và website.

Không file nào ở đây vẽ tay. `Scripts/make-icon-art.py` giữ hình học một lần và sinh ra tất cả; `--check` báo nếu có file lệch, và giữ luôn `Sources/VyuMenuBar/StatusGlyph.swift` đúng theo các con số đó.

## Hình học

- **Màu:** nền là gradient hai điểm #FF8A5C → #D92E62 cho cả Mac, iOS và Android. Hai cửa sổ màu trắng: cửa sổ sau 42 % độ đục, cửa sổ trước đặc. Con trỏ màu #D92E62, cùng màu với điểm cuối của gradient.
- **Lưới 1024:** cửa sổ sau (150, 226) 560 × 430 bo 84; cửa sổ trước (314, 368) cùng cỡ; con trỏ là đa giác (500, 478) (590, 712) (634, 612) (734, 568), nét 34 bo tròn ở góc nối. Cả dấu hiệu rộng 724 × 572, nằm giữa khung.
- **Không bóng, không blur** trong icon Android; mỗi gradient tối đa hai điểm dừng.

## Mac

| Tài sản | File | Quy cách |
|---|---|---|
| Master macOS 26+ | `mac_icon.svg` | 1024 × 1024, vuông đầy, không tự bo. Bốn nhóm có tên cho Icon Composer: `background`, `back`, `front`, `pointer` |
| macOS 14–15 | `mac_icon_legacy.svg` | Thân squircle 824 trong khung 1024 (bo 185), bóng đổ dy 12, blur 14, 32 % đen; xuất PNG 1024 |
| Cỡ nhỏ 16 và 32 | `mac_icon_small.svg` | Hai cửa sổ to hơn và lệch ít hơn, cửa sổ sau đậm hơn (55 %), con trỏ dày hơn; đã bo sẵn squircle. Xuất PNG 16, 32 (@1x, @2x) |
| Thanh menu, 4 trạng thái | `menubar_idle.svg`, `menubar_connected.svg`, `menubar_streaming.svg`, `menubar_attention.svg` | Ảnh template, mực đen trên nền trong, khung 21 × 18 pt, hình cao 15 pt |

**Glyph thanh menu**, toạ độ trên lưới point để vẽ lại trong `StatusGlyph.swift` (dấu hiệu thu về bề ngang 19 pt, đặt giữa khung 21 × 18):

| Phần | Hình học |
|---|---|
| Cửa sổ sau (viền) | Hình chữ nhật bo 2,2 tại (1; 1,49), cỡ 14,7 × 11,28, viền dày 1,5 (khoét bằng even-odd) |
| Cửa sổ trước (đặc) | Hình chữ nhật bo 2,2 tại (5,3; 5,22), cùng cỡ |
| idle | Chỉ hai phần trên |
| connected | Khoét chấm tròn bán kính 1,9 ở tâm cửa sổ trước |
| streaming | Khoét ô 7 × 4,6 bo 1 ở tâm cửa sổ trước |
| attention | Huy hiệu tròn bán kính 3 ở (17; 14,2); cửa sổ trước bị khoét chừa khe 1 pt quanh huy hiệu |

Con trỏ của icon không dùng ở cỡ này: ở 18 pt nó chỉ rộng sáu pixel và trông như nhiễu.

## Android

| Tài sản | File | Quy cách |
|---|---|---|
| Adaptive, nền | `android_icon_background.svg` | 108 × 108 dp, gradient san hô hai điểm |
| Adaptive, hình | `android_icon_foreground.svg` | 108 × 108 dp. Dấu hiệu rộng 50 dp đặt giữa: mọi góc nằm trong vòng tròn an toàn đường kính 66 dp |
| Monochrome | `android_icon_monochrome.svg` | Cùng khung; một màu, cửa sổ sau 45 % độ đậm, con trỏ khoét khỏi cửa sổ trước (even-odd) để vẫn đọc ra ba phần |
| Xem trước gộp | `android_icon.svg` | Nền + hình, chỉ để làm bảng mặt nạ |
| Icon 512 | xuất từ `android_icon.svg` | PNG 512 × 512 |
| Bảng mặt nạ | `android_icon_masks.png` | Ba mặt nạ launcher hay dùng: tròn, squircle, vuông bo |
| Splash (Android 12+) | `android_icon_foreground.svg` trên `android_icon_background.svg` | Icon có nền, khung 240 dp, nội dung trong vòng 160 dp. Màu nền splash: `surface` (#0e1514 tối, #f4fbf9 sáng) |
| Thông báo | `android_notification.svg` | 24 × 24 dp, trắng đặc trên nền trong: glyph thanh menu thu nhỏ |

Mọi icon Android đổi được sang VectorDrawable: không filter, không blur, không `<text>`, không mask phức tạp. `make-icon-art.py` sinh thẳng cả VectorDrawable trong `AndroidClient/app/src/main/res/drawable/`.

## Glyph trong app

Nhóm **Glyphs**: lưới 24 dp, nét 2 dp, đầu và góc bo, mực đen (tô lại khi dùng). Dùng cùng Material Symbols Rounded (weight 400, grade 0, optical size 24).

| Nhóm | Glyph |
|---|---|
| Thanh Vyu và hàng 1 | `desktop`, `aa` (Apps, Keyboard, Settings, Disconnect lấy từ Material Symbols: `apps`, `keyboard`, `settings`, `link_off`) |
| Nút cửa sổ | `window_close`, `window_minimize`, `window_zoom` (vẽ trên vòng tròn `size-window-light`, màu `on-window-*`) |
| Mac | `mac` (Material Symbols cho Thêm Mac `add`, Quét QR `qr_code_scanner`, Đã ghép đôi `link`, Chưa ghép đôi `link_off`, Cần cập nhật `system_update`, Wi-Fi `wifi`, ở xa `vpn_lock`, internet `public`) |
| Nhãn phím | `key_command`, `key_option`, `key_control`, `key_shift`, `key_capslock`, `key_delete`, `key_return`, `key_tab`, `key_escape`, `key_globe`, `key_arrow_left`, `key_arrow_up`, `key_arrow_down`, `key_arrow_right` |
| Con trỏ | `pointer`: mũi tên dự phòng, thân `pointer-fill`, viền `pointer-stroke` (glyph duy nhất có hai màu cố định) |
