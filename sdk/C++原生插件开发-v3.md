# C++ 源码 → KERN 原生可信插件 · API 3

适用于 Android ARM64 兼容的 C/C++ 功能。用户将源码目录、单个源码或 ZIP 导入工作区，通过聊天输入框加号发送源码文本，或把源码放入普通工作区，在对话里指示 Agent 使用真实工具链编译并封装。没有专门的制作入口。KERN 不预装编译器/SDK/NDK，不把原始 C++ 源文件当作已安装工具。

## 完整流程
1. 阅读源项目、依赖、许可证和工具接口，确认 Android ARM64 兼容性。CLI 的 main、退出进程、信号、阻塞 I/O、全局状态不能直接当作进程内 JNI 调用；必要时重构可重入函数或用用户已配置的独立 Linux 执行方案。涉及系统特殊权限的部分仍需对应插件和设备环境。
2. 在用户选定的真实工具链中生成 ARM64 ELF64 ET_DYN 共享库（非 PIE 可执行文件）。16 KiB LOAD 对齐，最多 8 个、每个 8 MiB、总体 24 MiB，完整压缩包 16 MiB。对于 C++ 标准库，优先按项目条件采用静态链接，或按需分发并明确加载依赖库；系统与 ABI 不兼容不能静默回退。
3. 编译实现 TrustedPluginEntrypoint 及 TrustedPluginNativeReceiver 的 Kotlin/Java 适配器。适配器在显式完全信任启用后收到宿主校验并保存的绝对只读文件路径，通过 System.load 明确加载选定库；宿主不会自动加载原生库。对外登记 JSON object 工具接口，参数必须校验。SDK 仅用于编译，不打入插件 DEX。
4. 真正生成单 classes.dex；创建 ZIP（.kern）根 manifest.json、classes.dex、dependencies.json（没有共享 DEX 为 []）、以及 native/arm64-v8a/lib*.so。manifest runtime=trusted-dex、api=3。包内其他文件拒绝。静态检查不代表真实运行通过。
5. 自己生成的插件用功能插件管理导入；SHA-256 只核对包一致性。安装保持停用，启用需对精确摘要确认完全信任，发布 Agent 工具还需明确选择。可信插件和原生代码共享宿主 UID/权限；不是安全沙箱，停用不能撤销已发生的任意修改或强行卸载原生库。

示例清单（示例不是预装业务插件）：
{"id":"example.nativecalc","name":"C++ 示例","publisher":"本地开发","version":"1.0.0","runtime":"trusted-dex","api":"3","entry":"example.nativecalc.Entry"}

宿主提供：
- TrustedPluginNativeReceiver.setNativeLibraries(Map<String,File>)，键名为 lib*.so 文件名。先于 attach 调用；适配器仅存储映射，再在 attach 按需加载。
- TrustedPluginEntrypoint.capabilities() 登记可被 Agent 审核调用的 CapabilityBinding；可选 TrustedPluginPageProvider 提供原生页面。
- 页内直接使用和 Agent 调用遵循原有发布、审核与数据外发边界。源码不自动发送；用户可在工作区选择、预览并发送开发任务。

## 最小 JNI 适配示意
以下是一个无害的加法样例，具体工具需要适配自己的接口，并做实际编译、输入验证和运行测试。

    #include <jni.h>
    extern "C" JNIEXPORT jlong JNICALL
    Java_example_nativecalc_Entry_sumNative(JNIEnv*, jobject, jint a, jint b) {
        return static_cast<jlong>(a) + static_cast<jlong>(b);
    }

NDK 例（根据当前已安装工具链设置路径；手机端工具链必须确实兼容当前 CPU/目标 Android）：

    aarch64-linux-android26-clang++ -shared -fPIC -O2 -static-libstdc++ -Wl,-z,max-page-size=16384 source.cpp -o libcalc.so

Kotlin 入口的关键部分：

    package example.nativecalc
    import android.content.Context
    import java.io.File
    import org.json.JSONObject
    import com.kern.agent.*
    class Entry : TrustedPluginEntrypoint, TrustedPluginNativeReceiver {
        private lateinit var library: File
        override fun setNativeLibraries(libraries: Map<String, File>) {
            library = requireNotNull(libraries["libcalc.so"])
        }
        override fun attach(context: Context, dataDirectory: File) {
            System.load(library.absolutePath)
        }
        private external fun sumNative(a: Int, b: Int): Long
        override fun capabilities() = listOf(
            CapabilityBinding(CapabilitySpec("sum", "两个整数相加",
                """{"type":"object","properties":{"a":{"type":"integer"},"b":{"type":"integer"}},"required":["a","b"],"additionalProperties":false}""")) {
                val args=JSONObject(it)
                sumNative(args.getInt("a"),args.getInt("b")).toString()
            }
        )
        override fun detach() {}
    }

按 SDK 的正常 Kotlin/D8 命令生成真实 DEX；不要将 Android SDK、compile-only SDK 或 Kotlin 运行库打入 DEX。
需要更多本地原生依赖时，清单和实际加载顺序仍要由源适配器负责。测试夹具仅验证真实 ARM64 编译、静态封装、摘要、路径和 ABI，只有在支持的实体 Android 上实际启用及调用后才能声称 native 方法运行通过。
