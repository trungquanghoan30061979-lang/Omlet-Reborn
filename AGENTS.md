# AGENTS.md — Omlet Reborn

## Môi trường build & git
- Sandbox KHÔNG chạy được JVM/Gradle (lỗi "Failed to mark memory page as executable" — giới hạn proot). Không thể build Android tại đây.
- Terminal KHÔNG có git. Chỉ dùng `git_commit` (commit + push vào branch đang active: `rebuild/clean-android-starter`). Không tạo/đổi branch được.
- Repository công khai: `trungquanghoan30061979-lang/Omlet-Reborn`. Có thể đọc GitHub API không cần token (ví dụ: `/actions/runs`, `/actions/runs/{id}/artifacts`).

## CI/CD
- Workflow `.github/workflows/build-apk.yml` build debug APK (Java 17, Android SDK 35). Tự kích hoạt khi push vào `main` hoặc `rebuild/clean-android-starter`. Chạy tay qua `workflow_dispatch`.

## Hồ sơ người dùng
- Avatar công khai lưu trong Firestore `userProfiles/{uid}` (avatarUrl, username, bio). Avatar riêng tư trong `users/{uid}`. Upload qua Cloudinary.
- Trang cá nhân toàn màn hình: `viewingProfile` (ChatFriend?) trong ChatPage; dữ liệu đọc từ `userProfiles/{uid}` qua snapshot listener. BackHandler ưu tiên đóng profile trước hội thoại.
