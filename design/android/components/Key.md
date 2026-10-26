# Key

Một phím rời của bàn phím Mac trên đế: chữ cái, phím hai ký tự, phím đặc biệt hoặc mũi tên.

**Cần cung cấp:** mã phím HID (không phải ký tự), nhãn, độ rộng tính bằng u, phía (trái hay phải, cho phím đặc biệt), và trạng thái đang bấm.

- Mặt `deck-key`, viền 1 dp `deck-key-edge`, bóng `key-rest`, bo `radius-key`, cao `size-key-height`. Rộng n·u (`size-key-unit`) trừ `size-key-gap`.
- Chữ cái: `key-letter`, in hoa, căn giữa. Phím hai ký tự: `key-legend`, ký tự trên màu `deck-key-label-muted`.
- Phím đặc biệt: ký hiệu vector `size-key-glyph` ở góc trên ngoài, chữ `key-word` ở góc dưới; phím bên phải bàn phím thì lật hai góc (`sl-key--right`).
- Đang bấm: đổi ngay sang `deck-key-pressed` và `key-pressed` khi ngón chạm, rung `haptic-key`; trở về trong `duration-key-up`. Không phóng to phím, không có bóng chữ nổi lên.
- delete, mũi tên, space, return lặp khi giữ; chữ cái thì không.
- TalkBack đọc tên phím: "Q", "Delete", "Left arrow".

Không: dùng ký tự Unicode trong font cho ⌘ ⌥ ⌃ ⇧ (font Android không chắc có), đổi nhãn theo bộ gõ trên Mac (nhãn luôn là US), cho nhãn phóng to theo cỡ chữ hệ thống.
