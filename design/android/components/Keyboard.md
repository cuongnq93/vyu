# Keyboard

Bàn phím Mac US (ANSI) 5 hàng trên đế, thay cho hàng phím chức năng là thanh Sill.

**Cần cung cấp:** chiều rộng vùng phím (672 dp ở Fold8, 827 dp ở Fold8 Ultra), trạng thái modifier, phím đang bấm, và nơi nhận phím (Mac, hoặc ô nhập của app khi một màn khung có tiêu điểm).

- Mỗi hàng đúng 14,5u: hàng số (13 × 1u + delete 1,5u), hàng tab (tab 1,5u + 12 + \\), hàng home (caps lock 1,75u + 11 + return 1,75u), hàng shift (2 × 2,25u + 10), hàng đáy (fn🌐, control, option, command 1,25u, space 5u, command 1,25u, option, ◀, ▲▼ chồng nhau, ▶).
- Bước dọc `size-key-pitch-y`, khe `size-key-gap`. Lề `size-deck-margin` mỗi bên, để phím mép không dính cử chỉ Back.
- Phím gửi sang Mac là mã HID; bộ gõ của Mac (Telex, tiếng Nhật…) tự xử lý dấu.
- fn🌐: giữ thì thanh Sill hiện F1–F12; chạm thì mở bàn phím hệ thống của Android, đè lên đế. fn không gửi sang Mac.
- Không có phiên (đang kết nối, đang kết nối lại): cả đế ở `opacity-disabled`, không nhận phím.
- Ở màn kết nối, khi ô địa chỉ có tiêu điểm, cùng bàn phím này gõ vào ô của app.
