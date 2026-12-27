# lx-music-mobile 进度条音乐律动（云端编译）

基于 lyswhut/lx-music-mobile v1.9.4（commit c7ea485）。本仓库只放律动 overlay 文件，
GitHub Actions 运行时拉取上游源码、覆盖 5 个新文件、打 4 处补丁（patch.py，含
ProgressBar.tsx 整文件替换共 10 个文件改动），编译 arm64-v8a Release APK 并发布到 Release。

推送到 master/main 或在 Actions 页手动 Run workflow「Build Custom APK」即可触发。
