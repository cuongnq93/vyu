# WindowLights

Ba nút cửa sổ của macOS (đóng, thu nhỏ, toàn màn hình) hiện trên một thumbnail khi nhấn giữ.

**Cần cung cấp:** cửa sổ đích, và vị trí thumbnail để neo thẻ.

- Thẻ nền `deck-key`, viền `deck-key-edge`, `elevation-3`, bo `radius-full`, nổi ngay phía trên thumbnail; hiện trong `duration-thumb-lift` với rung `haptic-long-press`.
- Mỗi nút là vòng tròn `size-window-light` màu `window-close`, `window-minimize`, `window-zoom`, viền `window-light-edge`, trong vùng chạm 48 dp. Glyph `window_close`, `window_minimize`, `window_zoom` màu `on-window-*` **luôn hiện**.
- Ở màn ngoài, thẻ hiện dưới dải thumbnail.
- TalkBack: "Close window", "Minimize window", "Full screen".

Ba màu này chỉ dùng cho ba nút cửa sổ, không bao giờ cho trạng thái hay lỗi.
