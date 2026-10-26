# SettingsPanel

Panel Settings mở ở nửa trên, neo cạnh phải, đè lên hình; ở màn ngoài là sheet từ dưới lên.

**Cần cung cấp:** tên Mac, dòng tóm tắt phiên, các giá trị Mac báo về, đường kết nối và độ trễ, và cài đặt của thiết bị.

- `surface-container`, rộng `size-panel-width`, bo `radius-lg`, `elevation-3`; cao tối đa nửa trên trừ `space-3` trên và dưới, phần giữa cuộn. Mở `duration-panel-in`, đóng `duration-panel-out`; esc trên đế hoặc Back đóng.
- Đầu panel: tên Mac `title-large`, dòng tóm tắt `stat` (`1512×982 · 60 fps · 15 Mbps · Tailscale`).
- Quality: menu thả xuống 7 mức (Low, Efficient, Balanced, High, Pro, Ultra, Extreme). Resolution: Retina hoặc Standard. Frame Rate: 60 hoặc 120 (segmented button).
- Đường kết nối: "Connected through Tailscale · 48 ms" kèm glyph.
- This device: Touch the picture (bật mặc định), Haptics when typing, Pointer speed.
- Lựa chọn đang chờ Mac: hiện ngay giá trị mới kèm vòng chờ 12 dp; bị từ chối thì quay về và rung `haptic-reject`.
- Mac quá cũ: "Update Sill on the Mac to change its settings from here."
- Disconnect ở chân panel, tách bằng đường `outline-variant`.
