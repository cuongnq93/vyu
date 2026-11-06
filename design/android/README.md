# Sill Android: design

> Xuất ngày 2026-10-26 từ Design System "Sill Android" (artifact https://claude.ai/artifact/S4pUn4g2U9KeWBJaWU5z1F). Các mục: `layout.md` (tư thế và bố cục), `motion.md` (chuyển động và rung), `icons.md` (nhận diện icon), `compose.md` (ánh xạ sang Compose), `tokens.md` và `tokens.json` (token), `components/` (hướng dẫn từng component; `preview.css` là CSS của các bản xem trước, để đối chiếu số đo). Icon và glyph nằm trong `design/icons/`. Khi Design System đổi, xuất lại các file này.

Sill stream màn hình và từng cửa sổ của Mac sang máy khác, và cho máy đó điều khiển Mac. Hệ thống này là giao diện của app Android trên **Galaxy Z Fold8**: gập máy như một chiếc laptop thì nó thành một chiếc MacBook nhỏ. Nửa trên hiện màn hình Mac, nửa dưới là **đế** có thanh Sill, bàn phím Mac (US, ANSI) và trackpad.

Đọc thêm: **Tư thế và bố cục** (kích thước từng vùng), **Chuyển động và rung**, **Nhận diện icon**, **Ánh xạ sang Compose**.

## Hai lớp

Mọi màn hình thuộc một trong hai lớp. Đừng trộn chúng.

| Lớp | Gồm | Ngôn ngữ |
|---|---|---|
| **Khung** | Kết nối, ghép đôi, quét QR, Thêm Mac, Settings, ngăn Apps | Android thuần, Material 3, cử chỉ Back của Android. Màu `surface`, `primary`… |
| **Đế** | Thanh Sill, bàn phím Mac, trackpad, bàn phím số khi ghép đôi | Gợi cảm giác MacBook: phím rời có bóng nhẹ, trackpad kính, mặt đế liền một khối. Vẽ phẳng, tiết chế. Màu `deck-*` |

Nửa trên ở tư thế laptop là **màn hình**: chỉ có hình của Mac trên `stream-bg`, và những lớp đè lên hình (panel, ngăn Apps, viên thuốc trạng thái). Nửa dưới là **chỗ đặt tay**: mọi thứ người dùng gõ và chạm.

## Nguyên tắc

- **Hình không bao giờ bị cắt, không bao giờ bị đẩy.** Thu hình cho vừa khung, căn giữa, viền đen `stream-bg`. Panel, ngăn Apps, bàn phím hệ thống và viên thuốc đều nằm **đè lên** hình. Khung hình là viewport gửi sang Mac: đổi nó là Mac đổi cỡ cửa sổ.
- **Không gì quan trọng trên nếp gập.** Không nút, phím hay chữ trong `size-fold-half` (12 dp) mỗi bên đường gập.
- **Xem ở trên, nhập ở dưới.** Ở tư thế laptop, thông tin mở ra ở nửa trên (panel Settings, ngăn Apps, ô mã ghép đôi); tay vẫn ở đế (bàn phím, bàn phím số, trackpad).
- **Không blur.** Hình là một SurfaceView. Lớp trên hình dùng màu đặc hoặc phủ bán trong suốt (`stream-dim`, `scrim`), không có kính mờ.
- **Đúng chất Android ở khung, đúng chất Mac ở đế.** Khung dùng thành phần Material 3 nguyên bản. Đế không bắt chước logo Apple, chữ "MacBook", lưới loa hay notch.
- **Không chỉ dựa vào màu.** Modifier khóa có vạch, cửa sổ đang xem có vạch dưới, lỗi có câu, nút cửa sổ có glyph.

## Câu chữ

Câu chữ lấy từ `strings.xml` của app. Viết như người nói: ngắn, rõ, nói việc cần làm tiếp.

- **Sentence case** cho tiêu đề, nút và nhãn: "Macs on this network", "Connect by address", "Add a Mac…". Không viết hoa mọi chữ.
- **Gọi Mac bằng tên thật** của nó. Trong tài liệu, chỗ tên Mac viết là ‹Mac›: "Connecting to ‹Mac›…", "Pair with ‹Mac›".
- **Nói việc tiếp theo** trong câu lỗi: "‹Mac› didn’t answer.", "The code from ‹Mac› expired. Connect again for a new one.", "Unlock ‹Mac›, then try again."
- **Dấu chữ thật:** nháy cong ’ (Mac’s, didn’t), dấu ba chấm một ký tự … ("Looking for Macs on this network…"), dấu nhân × trong độ phân giải (1512×982), chấm giữa · để nối các mẩu ("60 fps · 15 Mbps · Wi-Fi").
- **Không** dấu chấm than, emoji, từ cảm thán, hay "Oops". Không đổ lỗi cho người dùng.
- **"Sill" và "Mac" không dịch.** Tiếng Việt: Desktop → Màn hình nền, Apps → Ứng dụng, Settings → Cài đặt, Disconnect → Ngắt kết nối, Paired / Not paired → Đã ghép đôi / Chưa ghép đôi, Add a Mac… → Thêm Mac…, Reconnecting to ‹Mac›… → Đang kết nối lại với ‹Mac›….
- **Chừa chỗ cho tiếng Việt:** bản tiếng Việt dài hơn 30–40 %. Hàng danh sách, chip và nút ở khung phải xuống dòng được (tối đa hai dòng), không cắt chữ. Nhãn trên đế (phím, thanh Sill) giữ nguyên tiếng Anh như bàn phím thật, chỉ có chữ "esc", "fn", ký hiệu và tên phím.

## Màu

Màu động của Android **tắt**: luôn dùng bảng màu này. Có hai theme theo chế độ hệ thống: **Tối · Graphite** (theme chính, đế than chì) và **Sáng · Silver** (đế bạc, phím trắng chữ tối).

**Thương hiệu.** `primary` là *pane teal*, màu mép một tấm kính: ô cửa sổ tựa lên bậu. Đây cũng là màu tấm kính trong icon mới. Dùng nó cho hành động chính, công tắc bật, vùng được chọn, modifier đang chốt (`deck-mod-latched`) và cửa sổ đang xem (`thumb-active`). Chữ trên nền `primary` luôn là `on-primary`, không phải trắng cố định (ở theme tối `primary` sáng nên chữ tối).

**Khung.** Dùng đúng vai trò Material 3:
- Nền màn: `surface`. Thẻ danh sách Mac: `surface-container-low`. Panel Settings, ngăn Apps: `surface-container`. Sheet ở màn ngoài: `surface-container-high`. Ô nhập: `surface-container-lowest` có viền `outline`.
- Chữ chính `on-surface`, chữ phụ `on-surface-variant`, trên mọi `surface-*`.
- Trạng thái của hàng Mac: Paired và Open dùng chip `secondary-container`; Not paired dùng chip viền `outline`; Update Sill on the Mac dùng `tertiary-container`; Remote dùng chip viền kèm glyph VPN. Mỗi chip luôn có chữ.
- `tertiary` (hổ phách) là "cần chú ý": Mac cần cập nhật, đường truyền không theo kịp, thiếu quyền mạng cục bộ. `error` chỉ cho lỗi thật: mã sai, không tìm thấy Mac.

**Màn stream.** Nền luôn `stream-bg` (đen) ở cả hai theme. Khi đang kết nối lại, phủ `stream-dim` lên khung cuối. Viên thuốc trạng thái là `pill` / `on-pill` (bí danh của `inverse-surface`), vòng chờ trong nó là `inverse-primary`.

**Đế.** Chỉ dùng `deck-*` trên đế, không dùng `surface-*`:
- Mặt đế `deck-surface`; chỗ kê tay `deck-palm` (cùng màu, không viền).
- Thanh Sill: nền `deck-bar`, nút `deck-key`.
- Phím: mặt `deck-key`, viền 1 dp `deck-key-edge`, bóng `key-rest`; đang bấm: `deck-key-pressed` + `key-pressed`. Nhãn `deck-key-label`; ký tự phụ và chữ dưới ký hiệu `deck-key-label-muted`.
- Modifier chốt: nền `deck-mod-latched`, nhãn `on-deck-mod-latched`. Khóa: như chốt, thêm vạch 12 × 2 dp màu `on-deck-mod-latched` ở góc trên đối diện ký hiệu.
- Caps lock: chấm 4 dp `deck-led-on` / `deck-led-off` ở góc trên trái phím.
- Trackpad: `deck-trackpad`, viền trong 1 dp `deck-trackpad-edge`, gợi ý `deck-key-label-muted`.

**Nút cửa sổ.** `window-close`, `window-minimize`, `window-zoom` chỉ dùng cho bộ ba nút cửa sổ, không bao giờ cho trạng thái hay lỗi. Glyph `on-window-*` luôn hiện (máy cảm ứng không có hover), viền `window-light-edge`.

`spec-fold` và `spec-redline` chỉ có trong mockup và redline.

## Chữ

Dùng font hệ thống của Android (`sans`): SamsungOne trên Galaxy, Roboto trên máy khác. Không dùng SF. Không cần font riêng: các ký hiệu phím là glyph vector (nhóm **Glyphs**).

- Màn khung dùng thang Material 3: tiêu đề "Sill" là `headline-medium` (laptop, màn ngoài) hoặc `display-small` (book); tên Mac `title-medium`; câu giới thiệu `body-large`; trạng thái và lỗi `body-medium`; chú thích dưới ô `body-small`; nút `label-large`; chip `label-medium`. Thang này phóng to theo cỡ chữ hệ thống tới 200 %.
- Đế dùng nhóm **Đế**: chữ cái `key-letter` (in hoa, căn giữa), phím hai ký tự `key-legend` (ký tự trên màu `deck-key-label-muted`), chữ dưới ký hiệu `key-word`, F1–F12 và esc `key-fn`. Nhãn đế **không** phóng to.
- Mã và số dùng nhóm **Số**, luôn với chữ số cùng độ rộng (`tnum`): ô mã `code-digits` chia ba nhóm `4829 1355 7208`; bàn phím số `numpad-digit`; dòng tóm tắt `stat`.

## Khoảng cách, kích thước, hình dạng

- Đơn vị là dp (sp cho chữ). Trong preview web, 1 px = 1 dp.
- Lưới 4 dp: `space-1` … `space-12`. Lề màn khung và lề đế là `space-4` (`size-deck-margin`).
- Kích thước bố cục ở nhóm **Size**: dựng theo tỉ lệ từng vùng, số dp chỉ là điểm xuất phát ở mật độ 2,625. Phím `size-key-height` × 1u (`size-key-unit`), khe `size-key-gap`.
- Bo góc: phím `radius-key`, thumbnail `radius-xs`, nút thanh Sill `radius-sm`, trackpad và thẻ `radius-md`, panel ở nửa trên `radius-lg`, sheet và dialog `radius-xl`, nút Material 3, viên thuốc và nút cửa sổ `radius-full`.
- Độ nổi: mọi lớp đè lên hình (panel, ngăn Apps, nút cửa sổ) là `elevation-3`; viên thuốc và thumbnail đang nhấc `elevation-2`; thẻ ở khung `elevation-1`. Phím có bóng riêng `key-rest` / `key-pressed`.

## Trạng thái

| Thành phần | Trạng thái | Thể hiện |
|---|---|---|
| Phím | Đang bấm | `deck-key-pressed` + `key-pressed`, đổi ngay lúc chạm; trở về trong `duration-key-up`. Không phóng to phím |
| Modifier ⇧ ⌃ ⌥ ⌘ | Tắt / Chốt / Khóa | Mặt phím thường / tô `deck-mod-latched` / tô + vạch ở góc trên |
| Caps lock | Bật / Tắt | Chấm `deck-led-on` / `deck-led-off` |
| Thumbnail | Cửa sổ đang xem | Viền 2 dp `thumb-active` + vạch 3 dp dưới thumbnail |
| Đế | Không có phiên | Toàn đế ở `opacity-disabled`, không nhận chạm |
| Aa | Đang mở | Các nút khác của thanh ở `opacity-disabled` |
| Lựa chọn trong Settings | Chờ Mac trả lời | Hiện ngay giá trị mới + vòng chờ 16 dp; bị từ chối thì quay về giá trị cũ và rung `haptic-reject` |
| Hình | Đang kết nối lại | Giữ khung cuối, phủ `stream-dim`, viên thuốc "Reconnecting to ‹Mac›…" |
| Màn khung | Focus bàn phím | `focus-ring` |

## Biểu tượng

- Glyph trong app là **Material Symbols Rounded**, weight 400, grade 0, optical size 24, kích thước `size-glyph`. Đó là nguồn cho Apps, Keyboard, Settings, Disconnect, Wi-Fi, VPN, internet, Thêm Mac, Quét QR, Đã ghép đôi, Chưa ghép đôi, Cần cập nhật.
- Những gì Material Symbols không có thì tự vẽ trên cùng lưới 24 dp, nét 2 dp, đầu bo: nhóm **Glyphs** (ký hiệu phím ⌘ ⌥ ⌃ ⇧ ⇪ ⌫ ⏎ ⇥ ⎋ 🌐, mũi tên phím, Aa, Desktop, Mac, nút cửa sổ, con trỏ dự phòng). Glyph được vẽ một màu đen; khi dùng, tô bằng màu của chỗ đặt (`deck-key-label` trên phím, `on-surface-variant` ở khung).
- Ký hiệu trên phím vẽ ở `size-key-glyph`, không dùng ký tự Unicode trong font (font Android không chắc có đủ).
- Không emoji. 🌐 trên phím fn là glyph quả địa cầu vẽ tay, không phải emoji.
- Nhận diện icon app (Mac và Android) ở mục **Nhận diện icon** và nhóm **Brand**.

## Trợ năng

- **TalkBack:** mọi nút, phím, thumbnail có nhãn. Phím đọc kèm trạng thái: "Command, đã chốt", "Command, đã khóa", "Caps lock, bật". Thumbnail đọc tên app và tiêu đề cửa sổ, kèm "đang xem". Trackpad là một vùng có gợi ý: "Trackpad. Một ngón để di, chạm để click, hai ngón để cuộn".
- **Tương phản:** chữ 4,5:1 trên nền của nó ở cả hai theme; viền phím (`deck-key-edge`), viền trackpad (`deck-trackpad-edge`), viền ô nhập (`outline`), vòng focus và glyph mang nghĩa đạt 3:1.
- **Vùng chạm:** `size-touch-min` (48 dp) ở màn khung, kể cả nút cửa sổ. Phím được nhỏ hơn, tối thiểu `size-key-height`.
- **Cỡ chữ lớn** tới 200 % ở màn khung; nhãn đế và thanh Sill giữ cỡ.
- **Giảm chuyển động:** khi bật Xóa hiệu ứng chuyển động, đổi bố cục ngay, không trượt, không mờ dần.

## Quyết định cho các câu hỏi mở

Các mặc định của brief được giữ; dưới đây là các quyết định Design Agent được giao, và hai điểm lệch.

- **Hướng hình ảnh của đế: A ở theme tối, B ở theme sáng.** Graphite (đế than chì, phím tối chữ sáng) và Silver (đế bạc, phím trắng chữ tối). Hướng C (phím là mặt tông màu Material 3) không chọn: nó làm đế giống màn khung, và màu thương hiệu phải dành cho modifier đang chốt và cửa sổ đang xem.

- **Chỉ báo kết nối trên thanh Sill (câu hỏi 9): không có.** Thanh Sill để dành chỗ cho thumbnail. Đường kết nối và độ trễ nằm ở dòng tóm tắt đầu panel Settings; khi có chuyện (đang kết nối lại, đường truyền chậm), viên thuốc trên hình nói ra bằng chữ.
- **Glyph trên nút cửa sổ luôn hiện**, không chỉ khi chạm: máy cảm ứng không có hover, và màu đỏ, vàng, xanh không đủ tương phản trên nền sáng.
