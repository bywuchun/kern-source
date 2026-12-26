# Responses 多轮工具（实验）
依据 OpenAI 官方 [Function calling](https://developers.openai.com/api/docs/guides/function-calling)、[Reasoning models](https://developers.openai.com/api/docs/guides/reasoning) 与 [Responses API](https://developers.openai.com/api/reference/resources/responses/methods/create) 实现现有 KERN 统一工具循环的第二种传输适配。兼容服务可能不完全支持同一协议，失败时明确报错，不自动切换供应商、重试或生成额外费用。
- 仅在纯文字、模型声明工具能力且已授权能力范围内启用。Chat Completions 路径保留，已选联网搜索和图片请求继续原兼容流程。
- 使用 stateless `store:false` 请求，工具定义采用 flat function schema、`strict:false` 和 `max_output_tokens` 限制。仅执行 completed 响应中与固定票据对应的 `function_call`；严格验证 call_id、工具名、对象参数、数量和状态。
- 下一轮追加服务返回的原始 output 项目（消息、function_call、reasoning 续接元数据）及同 ID、仅获授权的 function_call_output。不使用 previous_response_id 自动开启远端会话，不把私有 reasoning 或原始续接数据写入聊天历史/审计或显示给用户。拒绝未知项和超限内容；撤回此前已成功结果时停止不透明续接，避免再次传递可能携带已撤回数据的元数据。
- 沿用本轮固定能力、逐次实际调用确认、结果外发审核、每轮请求授权和费用预算，以及协作暂停/继续/停止。
- 主机协议测试以模拟响应验证格式、顺序、关联及异常拒绝。尚未调用真实供应商、不能保证所有兼容服务成功，未产生实际模型费用。

## 通用发现与调用（UI07）
实际模型请求由统一入口 `list_tools` 与 `invoke_tool` 取代每个能力单独暴露的函数名。目录仅包含本轮获授权且仍有效的真实能力票据（支持分页，并对过大元数据明确标注）；调用复制目录里的 address 与 generation，传入符合工具声明的 arguments 对象。宿主仍统一检查本轮选择、权限、实际调用与结果外发预算、实时撤销和停用；未知、已撤销或过期票据不能执行。插件安装后在下一次经授权的 Agent 轮次可被发现，不需要重新编译主 App。旧直接传输适配保留用于兼容与回归测试，不是绕过权限的替代入口。
