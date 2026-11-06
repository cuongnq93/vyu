# LaptopLayout

Màn chính (L1): Fold8 gập kiểu laptop, nửa trên chỉ có hình của Mac, nửa dưới là đế với thanh Sill, bàn phím và trackpad.

**Cần cung cấp:** vị trí đường gập từ Jetpack WindowManager, vùng khoét camera, khung hình của Mac và hình dạng con trỏ.

- Nửa trên 704 × 466: 14 dp dư ở mép trên (đen, cho vùng khoét), hình 16:10 704 × 440 sát trên dải nếp gập, 12 dp nửa dải gập.
- Nửa dưới 704 × 466: 12 gập · 40 thanh · 8 · 206 phím · 14 · 174 trackpad · 12 lề (xem DeckRedline).
- Con trỏ Mac luôn hiện ở tư thế này.
- Panel Settings, ngăn Apps và viên thuốc nằm đè lên hình; hình không bao giờ co hay dịch.
- Đổi sang book và ngược lại theo `duration-posture`, `easing-emphasized` (mục Chuyển động và rung).
