# AppsDrawer

Ngăn Apps: danh sách app trên Mac có ô tìm kiếm, mở ở nửa trên gióng theo nút Apps.

**Cần cung cấp:** danh sách app (icon, tên), chuỗi tìm kiếm, và hành động mở app trên Mac.

- `surface-container`, rộng `size-panel-width`, bo `radius-lg`, `elevation-3`. Ô tìm `surface-container-highest`, bo `radius-full`, glyph `search`.
- Mỗi hàng: icon app 32 dp và tên; không làm lưới icon. Phần khớp với chuỗi tìm tô `primary-container`.
- Ở tư thế laptop, gõ trên đế thì chữ vào ô tìm (không gửi sang Mac); hàng đầu là đích của return và được đánh dấu `primary-container` với chữ "return"; esc đóng.
- Chạm một hàng: mở app trên Mac, ngăn đóng lại.
