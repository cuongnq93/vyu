# Chuyển động và rung

Chuyển động ngắn và có lý do: nó cho thấy cái gì đi đâu khi máy đổi tư thế, hoặc một lớp mở ra từ đâu. Gập, mở, xoay không bao giờ ngắt phiên.

## Chuyển động

| Sự kiện | Thời lượng | Đường cong | Mô tả |
|---|---|---|---|
| Book → laptop | `duration-posture` | `easing-emphasized` | Hình trượt lên nửa trên; đế trồi lên từ đường gập (dịch từ đường gập xuống, đồng thời hiện dần). Thanh Sill của book thu vào thanh Sill của đế |
| Laptop → book | `duration-posture` | `easing-emphasized` | Ngược lại: đế lún vào đường gập, hình giãn ra cả màn |
| Sang hoặc rời màn ngoài | `duration-crossfade` | `easing-linear` | Chuyển mờ |
| Panel Settings, ngăn Apps mở | `duration-panel-in` | `easing-emphasized-decelerate` | Trượt 24 dp từ nút đã mở nó và hiện dần |
| Panel, ngăn Apps đóng | `duration-panel-out` | `easing-emphasized-accelerate` | Ngược lại |
| Aa mở thành thanh trượt | `duration-aa` | `easing-emphasized` | Nút giãn ngang thành thanh trượt; các nút khác mờ tới `opacity-disabled` |
| Nhấn giữ thumbnail | `duration-thumb-lift` | `easing-standard` | Thumbnail nhấc 4 dp, `elevation-2`; ba nút cửa sổ hiện (`easing-standard-decelerate`) |
| Phím bấm | 0 ms xuống, `duration-key-up` lên | `easing-standard` | Đổi màu và bóng ngay khi chạm; trở về khi nhấc |
| Viên thuốc trạng thái | `duration-panel-in` / `duration-panel-out` | decelerate / accelerate | Trượt lên 8 dp và hiện dần |
| Gợi ý lần đầu | ở lại `duration-hint`, mờ `duration-hint-fade` | `easing-linear` | |
| Đang kết nối lại | `duration-panel-in` | `easing-linear` | `stream-dim` phủ dần lên khung cuối; đế mờ tới `opacity-disabled` |

**Xóa hiệu ứng chuyển động** (Remove animations): mọi thời lượng coi như 0. Đổi bố cục ngay, panel hiện ngay, không trượt.

## Kịch bản đổi tư thế (T1)

Chuỗi cần vẽ thành storyboard, mỗi bước một khung, phiên không ngắt:

1. **Màn ngoài dọc**: hình trên, hàng 1, thumbnail, hàng phím, trackpad.
2. Mở máy → **book**: chuyển mờ; thanh Sill nằm ngang trên cùng, hình lớn.
3. Gập một nửa, xoay cho đường gập nằm ngang → **laptop**: hình trượt lên nửa trên; đế trồi lên từ đường gập: thanh Sill trước, rồi bàn phím, rồi trackpad (lệch nhau 30 ms trong cùng `duration-posture`).
4. Mở phẳng, xoay lại → **book**: đế lún vào đường gập, hình giãn ra.
5. Gập lại → **màn ngoài**: chuyển mờ.

## Rung

Rung nhẹ, chỉ khi người dùng vừa làm một việc. Không có tiếng gõ phím. "Rung khi gõ" trong Settings chỉ tắt `haptic-key`; các rung khác vẫn còn.

| Sự kiện | Token | Hằng số `HapticFeedbackConstants` | Dự phòng |
|---|---|---|---|
| Chạm phím (bàn phím Mac, bàn phím số, thanh Sill) | `haptic-key` | `KEYBOARD_PRESS` | `KEYBOARD_TAP` dưới API 27 |
| Click trackpad | `haptic-click` | `VIRTUAL_KEY` | |
| Click phải trackpad | `haptic-right-click` | `CONTEXT_CLICK` | |
| Bắt đầu kéo-thả, bắt đầu kéo thumbnail | `haptic-drag` | `DRAG_START` | `LONG_PRESS` dưới API 34 |
| Modifier chốt hoặc khóa | `haptic-latch` | `TOGGLE_ON` | `CLOCK_TICK` dưới API 34 |
| Modifier nhả | `haptic-unlatch` | `TOGGLE_OFF` | `CLOCK_TICK` dưới API 34 |
| Mỗi nấc Aa | `haptic-detent` | `SEGMENT_TICK` | `CLOCK_TICK` dưới API 34 |
| Nhấn giữ thumbnail | `haptic-long-press` | `LONG_PRESS` | |
| Mac từ chối một lựa chọn | `haptic-reject` | `REJECT` | `LONG_PRESS` dưới API 30 |
| Ghép đôi thành công | `haptic-confirm` | `CONFIRM` | không rung dưới API 30 |
