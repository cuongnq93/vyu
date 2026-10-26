# PairingCode

Thẻ ghép đôi với ô mã 12 số, chia ba nhóm bốn số.

**Cần cung cấp:** tên Mac, các chữ số đã nhập, và trạng thái (đang hỏi Mac, đang gõ, lỗi, đang kiểm tra).

- Thẻ `surface-container-low`, bo `radius-xl`, tiêu đề `headline-small` "Pair with ‹Mac›". Lúc đầu "Asking ‹Mac› to show its code…", rồi "Enter the 12-digit code ‹Mac› shows."
- Ô: `surface-container-lowest`, viền `outline`; có tiêu điểm thì viền 2 dp `primary`; lỗi thì viền 2 dp `error` và dòng lỗi `error` có glyph `error`. Chữ số `code-digits`, hiện thành `4829 1355 7208`.
- Lỗi báo ngay dưới ô bằng câu trong `strings.xml`: "That code has a typo. Check it against your Mac.", "Wrong code. 2 tries left.", "Unlock ‹Mac›, then try again.", "The code from ‹Mac› expired. Connect again for a new one."
- Đang kiểm tra (khoảng 1 s): vòng chờ và "Checking…".
- Hành động: "Scan QR code" (Outlined) và "Cancel" (Text). Ở tư thế laptop, nhập bằng `Numpad` trên đế.
