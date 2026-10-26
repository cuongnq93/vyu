# ModifierKey

Phím ⇧ ⌃ ⌥ ⌘ với ba trạng thái tắt, chốt một lần và khóa, cùng phím caps lock có đèn.

**Cần cung cấp:** modifier nào, phía, trạng thái (`off`, `latched`, `locked`), và cho caps lock trạng thái đèn mà máy tự đoán.

- **Chạm một lần:** chốt. Nền `deck-mod-latched`, nhãn `on-deck-mod-latched`, rung `haptic-latch`. Áp lên phím hoặc click kế tiếp (cả click trackpad), rồi tự nhả với `haptic-unlatch`.
- **Chạm đúp:** khóa. Như chốt, thêm vạch 12 × 2 dp màu `on-deck-mod-latched` ở góc trên đối diện ký hiệu. Giữ tới khi chạm lần nữa.
- **Giữ một ngón, bấm phím khác bằng ngón kia:** tổ hợp phím; không đổi trạng thái chốt.
- **Caps lock:** đèn 4 dp ở góc trên trái, `deck-led-on` hoặc `deck-led-off`. Đèn theo trạng thái máy tự đoán và có thể lệch với Mac.
- TalkBack: "Command, đã chốt", "Command, đã khóa", "Caps lock, bật".

Trạng thái không bao giờ chỉ dựa vào màu: khóa khác chốt ở vạch, caps lock có đèn.
