# 第三方许可说明 / Third-party license notes

此文件记录本源码快照实际保留的许可文本及直接依赖。不是最终 APK 的完整软件物料清单（SBOM），也不代替第三方完整原始许可文本。

## 保留的原许可文件

- `app/src/main/assets/Haze.LICENSE`：Apache-2.0。
- `app/src/main/assets/Vosk.NOTICE`：现有项目声明；APK 的实际传递依赖仍需核对。
- `app/src/main/assets/licenses/DejaVuSansMono.txt`：字体版权和许可说明。另附官方 DejaVu 2.37 LICENSE 与 AUTHORS，字体二进制为与原项目完全匹配的 DejaVu Sans Mono 2.37（非 KERN 自有代码）。
- `app/src/main/assets/proot.LICENSE`、`libtalloc.LICENSE`、`libandroid-shmem.LICENSE`：保留历史运行库的许可文本；本快照不包含相应旧预编译运行库。保留原始通知不代表对应二进制已获再分发许可。

## 直接依赖的来源和许可核对事项

AndroidX、Kotlin 协程、Haze 的 Gradle 坐标见 `app/build.gradle.kts`。项目保留 Gradle 依赖声明，不直接分发 AAR/JAR 缓存。实际 APK 分发时，应按固定版本检查依赖包内原始许可、通知和传递依赖。

- [Haze](https://github.com/chrisbanes/haze) 1.1.1；Apache-2.0（保留现有许可）。
- [Shizuku API](https://github.com/RikkaApps/Shizuku-API) API/provider 13.1.5；仓库 MIT 许可，实际打包版本和依赖仍需核对。独立 Shizuku 应用不是本项目的预装内容。
- [Vosk](https://github.com/alphacep/vosk-api) 0.3.75；上游 Apache-2.0，原生依赖另行核实。模型不随此快照分发。
- [JNA](https://github.com/java-native-access/jna/tree/5.18.1) 5.18.1；上游双许可，实际选用及内含依赖仍需核实。
- [DejaVu fonts](https://dejavu-fonts.github.io/License.html)；见原版权说明，保留适用许可。

- [Dear ImGui](https://github.com/ocornut/imgui/blob/master/LICENSE.txt)：示例外部依赖，保留上游 MIT 许可参考文件 `examples/imgui-native/ImGui.MIT.txt`。没有捆绑 ImGui 第三方源码或预编译库；实际构建时必须选择并核对固定版本的许可。

## 未纳入的旧二进制与系统镜像

- PRoot 与 loader：上游 GPL-2.0-or-later；原 Termux 构建及本项目重包装的确切对应源、补丁和构建脚本尚需核实。参见 [PRoot](https://github.com/termux/proot) 与 [Termux packages](https://github.com/termux/termux-packages)。
- talloc：上游库许可与具体分发版本、包装配方及修改需要逐项核对；参见 [Samba talloc](https://github.com/samba-team/samba/tree/talloc-2.5.0/lib/talloc)。
- libandroid-shmem：上游 BSD 3-Clause；参见 [Termux libandroid-shmem](https://github.com/termux/libandroid-shmem)。
- Alpine 系统镜像：各内部软件包遵循各自许可；尚未经完整分发审查，未纳入。参见 [Alpine Linux](https://alpinelinux.org/)。

上述旧库不是普通 KERN 源码许可证的授权范围。其后续引入和 APK 分发须满足实际组件适用的完整许可要求，不能仅以仓库公开或附上一份通用许可证替代。
