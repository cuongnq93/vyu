# Tư thế và bố cục

Kích thước lấy ở Fold8 với mật độ giả định 2,625 (420 dpi). Samsung cho người dùng đổi "Display size", nên **dựng theo tỉ lệ của từng vùng**; số dp là điểm xuất phát để vẽ mockup. Đo lại trên máy thật bằng `adb shell wm size` và `adb shell wm density`.

## Chọn bố cục

| Tư thế (Jetpack WindowManager) | Bố cục |
|---|---|
| `HALF_OPENED`, đường gập nằm ngang | **Laptop**: màn chính |
| `FLAT`, đường gập nằm ngang | **Laptop** (máy nằm phẳng trên bàn) |
| Mở phẳng hoặc mở nửa, đường gập nằm dọc | **Book** |
| Gập, màn ngoài cầm dọc | **Màn ngoài dọc** |
| Gập, màn ngoài cầm ngang | **Màn ngoài ngang** |

Nửa nằm trên đường gập luôn là nửa hiện hình, dù máy xoay chiều nào.

| Màn | dp (giả định) | Tỉ lệ |
|---|---|---|
| Fold8, màn trong, book | 933 × 704 | 4:3 |
| Fold8, laptop, mỗi nửa | 704 × 466 | 1,51:1 |
| Fold8, màn ngoài | 475 × 751 | 10:16 |
| Fold8 Ultra, laptop, mỗi nửa | 859 × 477 | 1,80:1 |
| Fold8 Ultra, màn ngoài | 411 × 960 | 9:21 |

## Quy tắc chung của màn stream

1. Hình thu cho vừa khung (letterbox), căn giữa, viền `stream-bg`. Không bao giờ cắt.
2. Khung hình là viewport gửi sang Mac. Panel, ngăn Apps, bàn phím hệ thống, thông báo **đè lên** hình; không đẩy hình, không co hình.
3. Hình là SurfaceView: không blur. Lớp trên hình dùng màu đặc hoặc `stream-dim`.
4. Con trỏ Mac là sprite vẽ lên hình; ở tư thế laptop nó luôn hiện. Khi Mac chưa gửi hình con trỏ, dùng glyph `pointer` (`pointer-fill`, viền `pointer-stroke`).
5. Nền màn stream luôn đen; đế theo chế độ sáng hoặc tối của hệ thống.
6. Dải nếp gập: không có gì chạm được và không có chữ trong `size-fold-half` mỗi bên đường gập. Camera màn trong và vùng khoét được tôn trọng ở mọi hướng.
7. Giữ phím và nút ở mép cách mép màn ít nhất `size-deck-margin`, ngoài vùng vuốt Back.

## Laptop

```
┌──────────────────────────── 704 ───────────────────────────┐
│ 14  phần dư (vùng khoét camera nếu có), đen                 │
│                                                             │
│      Hình của Mac, 16:10, 704 × 440                         │  NỬA TRÊN 466
│      panel / ngăn Apps / viên thuốc đè lên ở đây            │
│ 12  dải nếp gập (nửa trên), chỉ có hình                     │
╞═════════════════════════ đường gập ═════════════════════════╡
│ 12  dải nếp gập (nửa dưới), trống                           │
│ 40  [esc][Desktop][▭ ▭ ▭ thumbnail ▭ ▭ ▭][Apps][Aa][⚙]      │  thanh Sill
│  8                                                          │
│210  bàn phím ANSI, 5 hàng × 42                              │  NỬA DƯỚI 466
│ 10                                                          │
│174  kê tay │      trackpad 280 × 174      │ kê tay          │
│ 12  lề dưới                                                 │
└─────────────────────────────────────────────────────────────┘
```

**Nửa trên.** Chỉ có hình, đặt sát trên dải nếp gập; phần dư (≈14 dp ở Fold8) nằm ở mép trên. Panel Settings mở ở cạnh phải, ngăn Apps gióng theo nút Apps, cả hai rộng `size-panel-width`, cao tối đa nửa trên trừ `space-3` trên và dưới, bo `radius-lg`, `elevation-3`. Viên thuốc trạng thái ở giữa phía dưới, cách dải nếp gập `space-4`. Chạm trực tiếp lên hình mặc định bật (tắt được trong Settings).

**Nửa dưới (đế), ngân sách chiều cao ở Fold8:**

| Vùng | dp | Token |
|---|---|---|
| Dải nếp gập (nửa dưới) | 12 | `size-fold-half` |
| Thanh Sill | 40 | `size-sill-bar` |
| Khoảng cách | 8 | `space-2` |
| Bàn phím, 5 hàng | 210 | 5 × `size-key-pitch-y` |
| Khoảng cách | 10 | |
| Trackpad | 174 | `size-trackpad-height` |
| Lề dưới | 12 | `space-3` |
| **Tổng** | **466** | |

**Chiều ngang.** Lề `size-deck-margin` mỗi bên, còn 672 dp cho 14,5u. Một phím rộng n·u trừ `size-key-gap`, nên 1u = (672 + 4) ÷ 14,5 ≈ 46,6 dp (`size-key-unit`): phím chữ ≈ 42,6 dp, cao `size-key-height`.

### Bàn phím (US, ANSI)

Mỗi hàng đúng 14,5u. Caps lock và return là 1,75u, hai shift là 2,25u (brief ghi tròn 1,8 và 2,3; hai số này làm mỗi hàng khớp 14,5u).

| Hàng | Phím (u) |
|---|---|
| Số | `` ` `` 1 2 3 4 5 6 7 8 9 0 - = (mỗi phím 1) · delete 1,5 |
| Tab | tab 1,5 · Q W E R T Y U I O P [ ] (1) · \ 1 |
| Home | caps lock 1,75 · A S D F G H J K L ; ' (1) · return 1,75 |
| Shift | shift 2,25 · Z X C V B N M , . / (1) · shift 2,25 |
| Đáy | fn🌐 1 · control 1 · option 1 · command 1,25 · space 5 · command 1,25 · option 1 · ◀ 1 · ▲▼ 1 (hai nửa cao chồng nhau) · ▶ 1 |

Nhãn: chữ cái in hoa căn giữa (`key-letter`). Phím số và dấu hiện hai ký tự (`key-legend`, ký tự trên màu `deck-key-label-muted`). Phím đặc biệt có ký hiệu vector ở góc trên phải và chữ ở góc dưới trái (`key-word`), như MacBook: ⌘ command, ⌥ option, ⌃ control, ⇧ shift, ⇪ caps lock, ⌫ delete, ⏎ return, ⇥ tab. fn🌐: chữ "fn" góc trên phải, quả địa cầu góc dưới trái. Mũi tên chỉ có ký hiệu.

### Thanh Sill

Từ trái sang phải trong 672 dp, cao 40, nút cao 32 (`radius-sm`, `deck-key`), khe `space-2`:

| Thành phần | Rộng | Ghi chú |
|---|---|---|
| esc | 42 | Luôn ở đó. `key-fn` |
| Desktop | 48 | Glyph `desktop` |
| Thumbnail cửa sổ | phần còn lại, cuộn ngang | Mỗi cái `size-thumb-height` × 45, `radius-xs`, khe `space-2`, huy hiệu icon app 14 dp ở góc dưới phải |
| Apps | 48 | Material Symbols `apps` |
| Aa | 48 | Glyph `aa`; mở thành thanh trượt chiếm cả phần thumbnail |
| Settings | 48 | Material Symbols `settings` |

Giữ fn: các nút từ Desktop tới Settings đổi thành F1–F12, mỗi phím rộng như nhau trong phần còn lại; esc giữ nguyên. Nhấn giữ thumbnail: ba nút cửa sổ hiện trên một thẻ `elevation-3` ngay phía trên thumbnail (đè lên dải nếp gập là được, vì thẻ nằm ở nửa dưới và chỉ hiện khi đang giữ).

### Trackpad

280 × 174, căn giữa, `deck-trackpad`, viền trong `deck-trackpad-edge`, bo `radius-md`, không chữ. Hai bên là chỗ kê tay (`deck-palm`), không nhận chạm. Gợi ý lần đầu: "One finger to move · Tap to click · Two fingers to scroll", `body-small`, `deck-key-label-muted`, ở giữa trackpad, mờ đi sau `duration-hint`.

| Thao tác | Kết quả trên Mac | Rung |
|---|---|---|
| Một ngón di | Di chuột | |
| Chạm một ngón | Click | `haptic-click` |
| Chạm hai ngón | Click phải | `haptic-right-click` |
| Hai ngón di | Cuộn, có quán tính | |
| Giữ rồi kéo | Kéo-thả | `haptic-drag` |

Modifier đang chốt áp cả lên trackpad (⌘ chốt rồi chạm là ⌘-click).

### Ghép đôi ở tư thế laptop

Nửa trên: thẻ ghép đôi với ô mã 12 số. Đế: bàn phím số 3 × 4 cỡ lớn (1 2 3 / 4 5 6 / 7 8 9 / ⌫ 0 ⏎), phím `numpad-digit`, cùng hai nút "Scan QR code" và "Cancel" ở hàng trên (chỗ thanh Sill).

## Book

- Màn trong 933 × 704. Thanh Sill nằm ngang ở trên, cao `size-book-bar`; hình 16:10 chiếm phần còn lại (≈ 933 × 583), dư ≈ 65 dp đen ở đáy.
- Đường gập dọc giữa màn (x ≈ 466). Hình được nằm vắt qua đường gập (chỉ để xem). Không nút nào của thanh trong dải 24 dp quanh đường gập: nhóm thumbnail bên trái, nhóm Apps · Aa · Keyboard · Settings bên phải.
- Nhập liệu: chạm trực tiếp (chạm là click, giữ là click phải, hai ngón cuộn, một ngón kéo là kéo-thả). Nút Keyboard mở **cùng bàn phím Mac** của đế, neo ở đáy màn, đè lên phần dưới của hình. Không có trackpad.
- Gợi ý vài lần đầu, một dòng trên thanh: "Fold it like a laptop for a keyboard and trackpad" ("Gập máy như laptop để có bàn phím và trackpad").

## Màn ngoài

**Dọc** (475 × 751), bố cục điện thoại như app iOS trên iPhone:

| Vùng | dp |
|---|---|
| Hình 16:10, lề `space-2` | 459 × 287 |
| Hàng 1: Apps, Aa, Keyboard, Desktop, Settings | 50 |
| Dải thumbnail | 62 |
| Hàng phím gọn: esc, tab, ⌃, ⌥, ⌘, ⇧ | 44 |
| Trackpad lấp phần còn lại | ≈ 260 |

Bàn phím hệ thống của Android hiện lên che trackpad, không làm xê dịch gì. Ba nút cửa sổ hiện dưới dải thumbnail. Settings là sheet từ dưới lên (`surface-container-high`, `radius-xl`).

**Ngang** (751 × 475): một thanh gọn ở trên (thumbnail, Apps, Aa, Keyboard, Settings), hình chiếm phần còn lại, chạm trực tiếp.

## Fold8 Ultra

- Laptop: nửa trên rộng hơn 16:10, hình có viền đen hai bên (≈ 48 dp mỗi bên). Bàn phím giãn ngang trong 827 dp, 1u = `size-key-unit-ultra`; trackpad lớn theo cùng tỉ lệ.
- Màn ngoài dọc rất hẹp và cao (9:21): trackpad dài hơn.
- Mỗi bố cục có một artboard Ultra để chứng minh co giãn.
