# assistant-core 独立 JAR 拆分设计

**Assistant Core** 是独立的 NeoForge 模组，模组 ID 为 `assistant_core`。System 和 Psychic 都通过 `AssistantCore-MC` Git 子模块锁定源码版本，并将其作为 Gradle 独立构建引入。Psychic 通过 NeoForge Jar-in-Jar 把 Assistant Core 打入模组 JAR，客户端和服务端安装 Psychic 时会一并加载。两边都可以使用离线路由，并按需接入文字模型、TTS 和 ASR。

```mermaid
flowchart LR
    S["System<br/>玩家绑定、存档、命令与客户端语音"] --> A["assistant-core.jar<br/>传输、路由、执行、AI 权限、TTS、ASR"]
    P["Psychic<br/>伙伴、聊天入口与本地行为"] --> A
    A --> M["DeepSeek 等文字与语音服务"]
```

## 依赖边界

`assistant-core` 使用 Java 25 和 ModDevGradle，包名是 `com.iafenvoy.assistant`。核心用 NeoForge 建立动作、凭据、Agent 请求和响应类型注册表。路由、预算、模型和语音使用普通 Java 类型、JSON 和音频接口。

`Codec`、`MapCodec` 和 `JsonOps` 来自 Mojang DataFixerUpper。模型和语音供应商使用这套 Codec 与 Gson 处理协议 JSON，数值校验由核心代码负责。各模组用自己的 Codec 读取配置和数据包，System 的工具继续由 Saturn 的 `SchemaMapCodec` 提供 JSON Schema。 [模型协议](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/src/main/java/com/iafenvoy/assistant/model/ChatCompletion.java) · [ReActContext](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/src/main/java/com/iafenvoy/assistant/react/ReActContext.java)

## Agent 共用模块

| 能力 | Assistant Core 与宿主的接入方式 |
| --- | --- |
| 传输 | `AssistantChannel` 注册 NeoForge 请求与响应，`ConnectionSessions` 保留连接代次。宿主传入频道命名空间和可选附件 Codec。System 在原频道内传输物品检索附件，网络协议版本为 `7`。 |
| 协议 | `AgentRequest`、`AgentResponse` 和 `AgentResult` 提供公共契约。System 为回复和通知绑定自己的卡片 Codec，并登记页面、绑定和历史消息。 |
| 执行 | 交互请求排队、取消与重放，工作流和工具注册与授权，持久化事件、模型预算、并发限制及 ReAct 在 Core 执行。System 提供存档事务、提示词、业务工具和结果展示。 |
| AI 模式 | Core 定义离线、标准、扩展和自由四档，提供权限继承、每日额度、状态同步和管理员命令。System 在 `/system ai` 下注册命令，保存至原世界数据 ID `system:ai_access`。 |
| 模型 | HTTP、OpenAI 兼容请求、结构化工具返回和用量回调均可复用。宿主传入模型、端点和凭据。 |

客户端发送前的文本标注可作为独立入口复用。Assistant Core 提供区间标注和 Minecraft 客户端名称索引，宿主提供发送入口与业务词表。 [客户端指令预处理设计](CLIENT-COMMAND-PREPROCESSING.md)

## 本地语义直达

沿用 System 的文本规范化、同义词和稀疏 TF-IDF 匹配。调用方提供分语种的词表、意图例句、本次可用的行为和参数解析规则。例句可以用于直达、仅提示候选或识别应当回退的表达。核心库先取每个意图得分最高的例句，再检查意图之间的分差和文本覆盖率。结合否定、条件、复合请求等规则，以及能否从本次请求独立解析所需参数，返回**可直达的意图和参数、待澄清的候选或无匹配**。这条入口可独立调用，完全离线。 [System 本地意图路由](E:/Java/System/docs/semantic-routing.md:9)

能否直达由调用方声明和核验。System 沿用现有的只读规则、领域词表和卡片交互。Psychic 按本次选中的伙伴、当前可用行为和数据包声明筛选。例如首版拟让「在我身边飘着吧」匹配到悬停，直接走与 `!悬停` 相同的游戏入口。实际接单时由 Psychic 检查伙伴归属、当前姿态和目标是否有效。 [System 直达权限](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/src/main/java/com/iafenvoy/assistant/module/ModuleRegistry.java)

精确意图缓存由调用方选择启用，复用容量和过期机制。缓存只保存规范化文本的哈希到意图 ID 的映射，命中时按当前文本重新解析参数，重查可用性。System 沿用玩家与会话作用域，以及模型结果和本地参数解析一致且执行成功才入缓存的规则。Psychic 可按玩家、伙伴或队伍及行为定义版本隔离，数据包重载时更新索引和缓存作用域。 [System 缓存规则](E:/Java/System/docs/semantic-routing.md:78)

## TTS 与 ASR

Assistant Core 的 `AssistantServices.TTS` 和 `AssistantServices.ASR` 按凭据类型创建供应商。Core 注册 DeepSeek 的合成和识别、DashScope 合成和阿里云 NLS 识别。System 的语音注册入口指向同一组工厂，并继续支持已有的 System 凭据与设置页。新供应商可以向 Core 注册凭据类及对应工厂。 [语音供应商注册](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/src/main/java/com/iafenvoy/assistant/registry/AssistantServices.java) · [System 语音接入](E:/Java/System/src/main/java/com/iafenvoy/system/registry/SystemServices.java)

| 能力 | 首版抽取内容 | 源码依据 |
| --- | --- | --- |
| TTS | 输入文本、语言、模型及音色。支持返回完整 WAV，也支持分块返回带采样率和声道数的 PCM。保留 DeepSeek 的 HTTP 音频流和阿里云百炼的 SSE 解析。 | [DeepSeek TTS](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/src/main/java/com/iafenvoy/assistant/speech/deepseek/DeepSeekTtsProvider.java) · [阿里云 TTS](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/src/main/java/com/iafenvoy/assistant/speech/aliyun/AliyunTtsProvider.java) |
| ASR | 接收 16 kHz、16 位小端单声道 PCM 音频源。阿里云 NLS 经 WebSocket 识别，回传中间文本和最终结果。DeepSeek 收完音频后封装 WAV 上传，回传最终文本。复用 NLS 临时 Token 的获取、缓存与刷新，缓存按凭据隔离。 | [阿里云 ASR](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/src/main/java/com/iafenvoy/assistant/speech/aliyun/AliyunAsrProvider.java) · [DeepSeek ASR](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/src/main/java/com/iafenvoy/assistant/speech/deepseek/DeepSeekAsrProvider.java) · [NLS Token](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/src/main/java/com/iafenvoy/assistant/speech/aliyun/AliyunNlsToken.java) |
| 音频处理 | 复用 `PcmWav` 的 WAV 封装，以及 `SpeechAudio` 中的 WAV 解码、有界 PCM 缓冲和帧对齐。播放时的静音补帧由客户端播放适配决定。 | [WAV 封装](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/src/main/java/com/iafenvoy/assistant/speech/PcmWav.java) · [PCM 缓冲](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/src/main/java/com/iafenvoy/assistant/speech/SpeechAudio.java) |
| 请求生命周期与计量 | 复用限长传输、超时、取消和用量回调。结束录音后识别剩余音频并等待最终文本。取消时结束当前会话，调用方丢弃迟到的音频和文字，并按发起账号记录已收到的用量。TTS 保留字符或 Token 计量，ASR 保留请求开始和时长计量。 | [TTS 用量契约](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/src/main/java/com/iafenvoy/assistant/speech/tts/TtsProvider.java) · [ASR 用量契约](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/src/main/java/com/iafenvoy/assistant/speech/asr/AsrProvider.java) |

**API Key 由宿主管理并注入供应商。** 账号选择、配置保存和长期凭据属于 System、Psychic 或其他调用应用。库负责请求鉴权，包括使用宿主传入的阿里云凭据获取 NLS 临时 Token。System 的文字模型使用服务端配置，ASR/TTS 使用客户端配置及本地用量账本。Psychic 首版拟沿用这种部署方式。 [System 凭据管理](E:/Java/System/docs/api-management.md:3) · [语音本地用量](E:/Java/System/src/main/java/com/iafenvoy/system/speech/LocalSpeechUsage.java:29)

客户端负责按键、录音会话、播放队列、音量和草稿填充。Assistant Core 提供 Java Sound 和 Simple Voice Chat 两种录音后端。System 可继续用原版声音引擎播放，必要时在同一 OpenAL 上下文中切换播放。Psychic 可选用 TTS 播一条伙伴的短回复，ASR 的最终文本先填入聊天草稿，再由玩家发送到已有的 `!` 路由。 [Assistant Core 录音接入](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/src/main/java/com/iafenvoy/assistant/speech/asr/RecognitionRecording.java) · [System 播放路径](E:/Java/System/docs/tts.md:60)

## Minecraft 类型带来的扩展能力

Assistant Core 使用 Minecraft 注册表、网络 Codec、Brigadier 和 SavedData 提供共用的接入能力。System 和 Psychic 各自装配玩法数据和客户端播放。

| 类型 | 对扩展的实际收益和使用位置 |
| --- | --- |
| `Identifier`、`ResourceKey`、`Holder`、`TagKey`、`RegistryAccess` | 在模组侧定义带命名空间的动作、音色或语义配置，解析条目及标签引用。System 已用这套结构从数据包装配模块。Psychic 可让数据包增加伙伴行为和路由例句，解析后给库一个可用行为目录。 [模块配置引用](E:/Java/System/src/main/java/com/iafenvoy/system/data/module/ModuleDefinition.java:20) · [数据包注册表](E:/Java/System/src/main/java/com/iafenvoy/system/registry/SystemDataPackRegistries.java:20) |
| `ResourceManager`、`SimplePreparableReloadListener` | 复用资源覆盖与重载流程。模组在加载时校验提示词、例句或语音配置，成功后整体替换对应快照，需要时重建本地语义索引。System 已用重载监听器加载提示词。 [提示词重载](E:/Java/System/src/main/java/com/iafenvoy/system/data/prompt/PromptReloadListener.java:21) |
| `Component` | 模组可沿用原版翻译键、格式和交互文本来展示结果。TTS 接收客户端按当前语言整理出的朗读文本，模型提示词也由调用方提供纯文本。 [System 回复文本](E:/Java/System/src/main/java/com/iafenvoy/system/agent/SystemResults.java) |
| `SoundManager`、`AudioStream`、`SoundSource` | 在客户端把同一段 PCM 接入原版音量、暂停和声音生命周期。System 播报和 Psychic 的伙伴语音都走到这里时，可以共用 PCM 播放适配。 [System 音频流接入](E:/Java/System/src/main/java/com/iafenvoy/system/speech/tts/SpeechSound.java:25) |
| `StreamCodec`、`SavedData`、NBT | 适合模组网络同步和随存档保存。Core 提供 Agent 消息 Codec 和 AI 策略 SavedData。宿主登记自己的消息类型与额外字段，并指定策略存档 ID。 [Agent 回复协议](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/src/main/java/com/iafenvoy/assistant/response/ResultResponses.java) · [System 服务端用量](E:/Java/System/src/main/java/com/iafenvoy/system/assistant/usage/TokenUsageData.java:20) |
| `MinecraftServer`、`ServerPlayer`、`ServerLevel`、`ItemStack` | 模组工具在游戏主线程读取目标、检查权限和提交动作。后台接收玩家 ID 和所需的状态快照，同一套模型与语音接口可供客户端、专服和普通 JVM 应用调用。 [System 游戏线程入口](E:/Java/System/src/main/java/com/iafenvoy/system/assistant/MinecraftTools.java:29) |

## 两个模组如何接入

1. 模组创建各自的运行实例。Psychic 和 System 的标准模式都优先处理结构化入口和明确口令，再尝试本地语义匹配。需要模型时，调用方传入请求标识、会话归属、允许的候选和必要上下文，并指定时限及模型调用额度。对话历史和请求回执由模组管理。System 按玩家控制在途交互。Psychic 按具体伙伴管理委托，随身物品和固定机器沿用同一套消息与路由，实际行为由 Psychic 提供。
2. 模型候选提供稳定的标识、简短描述和参数 Schema。模型从本次候选中选择，返回能力和参数，或给出澄清结果。需要工具循环时，库按本次公布的工具定义解码参数并执行受限步骤。子流程沿用本次请求的剩余额度。
3. 网络等待和模型工作在后台执行。涉及世界和实体的操作由模组投递到 Minecraft 主线程，执行时重查有效性。比如 Psychic 在模型返回前收到 `!回背`，对应伙伴的旧回复即失效。若行为已接单，实际成功、失败或交付物品以游戏结果为准。

Psychic 在本地匹配未能确定行为时，可以发起单次模型请求，或用一句短话请玩家补充。System 的标准模式、自由对话和事件工作流按各自策略复用同一个库。联网搜索与抓取流程可在两个模组都有实际需求时再提取到库中。 [Psychic 玩法设计](DESIGN.md) · [System 对话模式](E:/Java/System/docs/free-chat.md:5)

## 迁移与发布

1. HTTP、模型客户端、用量通知和执行预算已迁入 Assistant Core，并通过原有 System 入口接回。模型专属选项沿用现有请求格式。
2. Assistant Core 提供本地语义匹配、直达判定和缓存。System 已接回现有路由及扩展工作流入口。Psychic 的伙伴行为例句和模型回退在玩法实现时接入。
3. TTS、ASR 及现有供应商实现已迁入 Assistant Core。System 通过现有设置、录音、播放和用量入口调用库。
4. System 和 Psychic 各自提交 `AssistantCore-MC` 子模块指针，由 GitHub Actions 递归检出。Psychic 的构建将 Assistant Core JAR 和依赖元数据放入产物的 `META-INF/jarjar/`。Assistant Core 也可从其仓库独立构建。 [Assistant Core 构建说明](https://github.com/IAFEnvoy/AssistantCore-MC/blob/7248fc07ee76324c027a613971fdb5b43ec7724a/README.md)
5. System 的自由聊天、知识推理和网页研究已接入 Core 的 ReAct 执行入口。

## 首版验收

- 构建 Assistant Core 及宿主模组，检查 Gradle 复合构建引用和运行时依赖。检查 Psychic 发布 JAR 内的 Assistant Core 和 Jar-in-Jar 元数据。用模拟模型验证文本回复和候选选择。
- 在未配置模型时验证近义句可以直达。再验证否定句、缺少目标或分数接近的请求得到澄清或回退。用同一句话切换伙伴或重载数据包，确认路由按当前行为定义重新判断。
- 用内存 PCM 音频源、模拟供应商响应和音频回调验证 ASR 流式与整段识别，以及 TTS 流式 PCM 和完整 WAV。检查取消、无效音频、鉴权失败和流式用量累计。System 客户端再验证麦克风、播放和草稿填充。
- 在模拟请求中验证无效参数、候选外工具、预算耗尽和取消后迟到的模型结果。检查计费结果仍传给调用方，且迟到的结果没有触发游戏动作。
- 用已有 System 存档验证结构化命令、扩展工作流和事件回执。用内嵌 Assistant Core 的 Psychic 验证明确口令和 DeepSeek 辅助委托，再验证两个宿主共存时各自的会话和配置。

游戏内加载、真实语音请求和双模组联动列入运行验收。
