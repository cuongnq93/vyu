# SillBar

Thanh điều khiển Sill trên đế, ở chỗ hàng phím chức năng của MacBook, theo cách hoạt động của Touch Bar.

**Cần cung cấp:** danh sách cửa sổ (thumbnail, icon app, tiêu đề), cửa sổ đang xem, giá trị Aa, và trạng thái fn.

- Nền `deck-bar`, cao `size-sill-bar`, nút `deck-key` cao 32 dp bo `radius-sm`. Thứ tự: esc (luôn có), Desktop, thumbnail (cuộn ngang), Apps, Aa, Settings.
- Cửa sổ đang xem: viền 2 dp `thumb-active` và vạch dưới. TalkBack đọc "Safari — getsill.app, đang xem".
- **Giữ fn:** esc và F1–F12 chia đều phần còn lại. Thả fn thì trở lại.
- **Aa:** chạm thì mở thành thanh trượt 5 nấc (0.5×, 0.75×, 1×, 1.25×, 1.5×) chiếm chỗ thumbnail, `duration-aa`, `easing-emphasized`; các nút khác `opacity-disabled`; mỗi nấc rung `haptic-detent`; áp dụng khi nhấc tay. Trước lần chạm đầu, Aa hiện "1×" và Sill không đổi cỡ cửa sổ.
- **Nhấn giữ thumbnail:** ba nút cửa sổ (`WindowLights`); giữ tiếp rồi kéo thì thumbnail nhấc lên và đổi chỗ.
- Settings mở panel ở nửa trên; esc đóng panel khi panel đang mở.
- Không có chỉ báo kết nối trên thanh (README, Quyết định).
