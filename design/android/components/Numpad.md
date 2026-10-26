# Numpad

Bàn phím số 3 × 4 cỡ lớn trên đế khi ghép đôi ở tư thế laptop: nhập ở dưới, xem ô mã ở trên.

**Cần cung cấp:** ô mã đích ở nửa trên, và hai hành động Quét QR, Hủy.

- Hàng trên (chỗ thanh Sill): "Scan QR code" và "Cancel" chia đôi.
- 1–9, rồi ⌫, 0, ⏎. Phím `deck-key`, chữ `numpad-digit` (chữ số cùng độ rộng), cao 64 dp, khe `space-2`. Rung `haptic-key`.
- ⏎ gửi mã khi đủ 12 số; ghép đôi thành công thì rung `haptic-confirm` và chuyển thẳng sang màn stream.
