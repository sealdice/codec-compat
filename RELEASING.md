# 维护 codec-compat

`main` 存放源码，`v0.1.1` 等标签指向发布时的源码。`maven` 是独立的产物分支，根目录下的 `io/github/sealdice/` 保存所有已发布版本。GitHub Raw 通过 HTTPS 提供 Maven 文件。发布新版时不要改写旧提交或已发布的版本目录。

## 验证公开地址

在源码仓库中执行，确保已经拉取 `origin/maven`。在 [README](README.md) 中找到运行 Android 测试的具体步骤。

```bash
git fetch origin --tags
repo="https://raw.githubusercontent.com/sealdice/codec-compat/$(git rev-parse origin/maven)/"
./gradlew :smoke:linkReleaseExecutableAndroidNativeArm64 -PsmokeRepo="$repo" --refresh-dependencies
```

## 发布后续版本

以下以 `0.1.2` 为例。先在 `main` 将根目录 `build.gradle.kts` 的版本号改为 `0.1.2`，提交实现和测试。请在干净的工作树操作。如果本机已有 `maven` 分支，省略创建跟踪分支那一行。

```bash
git fetch origin --tags
git branch --track maven origin/maven
git worktree add ../codec-compat-maven maven
git -C ../codec-compat-maven merge --ff-only origin/maven
repo="$PWD/../codec-compat-maven"
./gradlew clean jvmTest
./gradlew publishAllPublicationsToStagingRepository -PstagingDir="$repo"
./gradlew :smoke:linkReleaseExecutableAndroidNativeArm64 -PsmokeRepo="$repo"
git -C "$repo" status --short
```

按 README 运行 Android 测试和音频回归测试。检查根模块、六个平台变体、POM、Gradle 模块元数据、源码包和校验值。Android 变体必须同时含主 KLIB 和以 `-cinterop-audio.klib` 结尾的原生依赖。核对 Android 源码包里的 FFmpeg 和 SILK 源文件、构建脚本及许可。只有新版本目录和可变的 Maven 索引及其校验值应发生变化。更新产物分支 README 的版本与源码链接，再提交。

```bash
git -C "$repo" add io README.md licenses
git -C "$repo" commit -m "Publish codec-compat 0.1.2"
git rev-parse maven
```

用输出的提交号替换 `main` 分支 README 里的产物链接和 Maven 地址，更新依赖版本并提交。标签应指向包含新文档的源码提交。

```bash
git add README.md
git commit -m "Document codec-compat 0.1.2"
git tag v0.1.2
git push --atomic origin main maven v0.1.2
git worktree remove "$repo"
```

若组织启用了审核、分支保护或签名要求，请按仓库设置发布。完成后再次验证公开地址。可选的 GitHub Release 仅作版本说明，Gradle 不需要下载 Release 附件。
