# Trackpad

Trackpad kính giữa hai chỗ kê tay ở nửa dưới của đế.

**Cần cung cấp:** vùng trackpad (280 × 174 ở Fold8, lớn hơn theo tỉ lệ ở Ultra), tốc độ con trỏ, và trạng thái modifier để áp lên click.

- `deck-trackpad`, viền trong 1 dp `deck-trackpad-edge`, bo `radius-md`, không chữ (trừ gợi ý lần đầu).
- Một ngón di: di chuột. Chạm: click (`haptic-click`). Chạm hai ngón: click phải (`haptic-right-click`). Hai ngón di: cuộn có quán tính. Giữ rồi kéo: kéo-thả (`haptic-drag`). Ba ngón: dành cho sau này.
- Chỗ kê tay hai bên là `deck-palm`: không viền, không nhận chạm.
- Gợi ý lần đầu ở giữa: "One finger to move / Tap to click / Two fingers to scroll", `deck-key-label-muted`, ở lại `duration-hint` rồi mờ trong `duration-hint-fade`; chỉ vài lần đầu.
- TalkBack: một vùng có gợi ý cách dùng.

Không bắt chước lưới loa của MacBook.
