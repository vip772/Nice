# 固定签名 Release 交付

正式版本 0.4.4（versionCode 8）起，dev/main 的 push 与手动构建使用固定 JKS 签名，R8 混淆与资源压缩保持启用。CI 不生成 Debug APK，仅上传两个产物：

- Nice-release：app-release.apk，固定密钥签名的正式安装包。
- Nice-release-mapping：本次构建对应的 mapping.txt，供错误还原使用，不安装。

四个 Repository Secrets：ANDROID_KEYSTORE_BASE64、ANDROID_KEYSTORE_PASSWORD、ANDROID_KEY_ALIAS、ANDROID_KEY_PASSWORD。CI 不生成替代密钥；缺失、密码错误或密钥无效时构建失败。密钥只恢复到 runner 临时目录，最后清理，不进入缓存、仓库及构建产物。仓库外长期备份原始 JKS、别名与密码。

PR 和非 dev/main 手动构建只做未签名 Release 验证，不恢复签名密钥，不发布产物。正式构建校验 APK 签名有效、签名证书 SHA256 与当前 JKS 对应证书一致、Release 不可调试、R8 mapping 存在及 API102 入口/作用域保留，并记录实际 APK 大小。更换 Secrets 中的密钥会改变签名；不能用它替换原密钥并期待旧安装继续覆盖。

首次由历史 Debug 包切换需先导出配置，再卸载旧签名包，安装正式包后导入并重新确认注入状态。后续保持相同 applicationId 与签名密钥并维护递增 versionCode。实机覆盖安装仍需验证，CI 签名校验不能代替该验收。

本地不运行 Gradle、不构建 APK；本地执行 Python 语法、源码/Java 回归及差异检查，Android Lint/R8 构建与 APK 签名验证由 CI 完成。