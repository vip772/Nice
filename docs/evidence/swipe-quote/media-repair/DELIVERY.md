# Nice 1.0.52（61）右划复读媒体修复交付核对

当前固定源码清单：①定位与原生依据、②生产修复与资源边界、③最终检查完成3/4；④以包含本文的统一中文提交、实际origin/dev同哈希、干净工作区和提交差异检查闭环后计源码交付4/4。本文不预填未知提交哈希，Git结果以实际核对为准。

- 基准：Nice dev `78f939807204e8d37eccc757720503ab5f23c350`；pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc`只读。版本由1.0.51（60）递增为1.0.52（61）。
- 修复：视频保留原生记录标识；语音新增原消息新版路径并保留旧路径回退；Looper相关请求构造使用同一代受管主线程回调，磁盘／编解码／网络留worker；拒绝、超时、中断及关闭保留取消和回滚。文字／图片现有链路保留。
- 最终四组检查全部退出0：[命令与返回码](final/results.json)。运行前后881个源码及验证输入SHA256一致，见[前快照](final/inputs-before.json)和[后快照](final/inputs-after.json)。8/8精确宿主声明、方法体依据、失败基线及替身边界见[审查](REVIEW.md)。
- 提交前`delivery-input-check.json`绑定当前输入与最终快照、工作区diff检查、实际分支／HEAD、pl状态及证据清单；提交后`git show --check`和`git ls-remote origin refs/heads/dev`再次确认。所有历史失败日志按原样保留，不能把`fixture-compile-attempt/`当作修复后结果。
- 用户已确认1.0.51 N转发基本实机4/4，见[确认范围](../../message-forward/voice-picker/USER_ACCEPTANCE.md)。本轮1.0.52视频／语音实机仍0/2，需要统一复测发送、播放、语音时长并抽查文字／图片。
- 未运行Gradle、构建APK、操作手机或追踪CI。Android/R8、ART／真实上传／宿主异步读取及至少60分钟同条件内存与滚动流畅度待验收；本地SDK/JVM通过不代替这些结果。
