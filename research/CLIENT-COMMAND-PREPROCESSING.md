# Psychic · 自然语言指令的客户端预处理

## 处理流程

客户端发送 `!` 或 `！` 指令前查当前语言和资源包，用 `psychic:spirit_call` 把原文和查到的引用一并发送。服务端沿用现有的伙伴选择、本地路由、AI 回退和 Task 执行入口。

```mermaid
flowchart LR
    A[玩家输入指令] --> B[客户端查名称和数量词]
    B --> C[发送原文和带位置的引用]
    C --> D[服务端校验并选择伙伴]
    D --> E[本地解析 Task]
    E -->|本地未命中| F[AI 选择可用工具]
    E --> G[校验参数并执行]
    F --> G
```

客户端从当前语言、资源包和已同步的注册表建立名称索引。游戏语言、资源包、连接的注册表或宿主词表变化时重建相应的索引。原版同步群系、附魔等动态注册表及维度 ID，Psychic 另外同步结构与结构 Tag 的 ID。客户端只在区间内标注自己识别出的内容，保留原句的词序、否定、条件和未知词。名称相同但对应多个 ID 时提交候选，服务端按 Task 参数类型和当前对象收窄。仍有歧义时提示玩家指定对象或使用 ID。

## Assistant Core 的客户端预处理接口

Assistant Core 提供可由宿主在发送前直接调用的文本标注器。输入是原文和宿主提供的名称来源、数量规则，输出是原文及带区间的标注。通用实现负责保留归一化到原文的区间映射、在同一位置优先匹配最长名称、归并同名候选，以及为标注提供公共 `StreamCodec`。未命中的片段留在原文。现有 `LexicalIndex` 的归一化只返回处理后的字符串，区间映射需要单独实现。

Assistant Core 的 Minecraft 客户端适配用注册表和当前 `Language` 提供条目名称及翻译键。宿主选择名称来源并为条目提供一个或多个翻译键，也可以追加词表。名称索引只在客户端构建，标注数据结构和 Codec 供两端使用，专服解码时无需加载客户端类或语言文件。Psychic 支持的注册表和译名约定见[扩展指南](../docs/extensions.md)。

Psychic 在发送指令前调用标注器，从 `material_language` 提供口语别名和数量规则，例如「一组」按词表解释为 64。Psychic 管理发送时机、协议协商和伙伴主名、别名的匹配规则。服务端用标注辅助确定句首指向的伙伴，并解释条件、数量和材料在 Task 里的用途。

System 可在自然语言发送入口复用名称索引和区间标注。现有 `ClientItemSearch` 从已成形的查询参数提取搜索词，`ItemSearchBatch` 用于返回带物品变体的分页候选。未来若用 `AssistantChannel` 同时传两种数据，System 可用一个附件包装分页结果和标注，因为频道目前接受一个可选的有类型附件。Psychic 的专用包可直接用公共标注 Codec。

### 注册处理器

其他模组可以用自己的命名空间创建 `DeferredRegister<TextAnnotationProcessor>`，注册表键为 `AssistantResourceKeys.ANNOTATION_PROCESSOR`，再把它绑定到模组事件总线。处理器收到作用域、原文和客户端语言。Psychic 的作用域为 `psychic:spirit_call`，内置注册表和数量标注由 `psychic:materials` 处理器提供。

```java
private static final DeferredRegister<TextAnnotationProcessor> PROCESSORS =
        DeferredRegister.create(AssistantResourceKeys.ANNOTATION_PROCESSOR, MOD_ID);

static {
    PROCESSORS.register("my_processor", MyProcessor::new);
}

// In the mod constructor.
PROCESSORS.register(modBus);
```

实现 `annotate` 时按原文 UTF-16 区间返回引用和数量。可通过 `supports` 限定作用域。注册对象可在两端创建，客户端专用查询放在回调内。Core 按注册 ID 运行处理器并合并同一区间的引用，保留同名候选。若处理器对同一区间给出不同数量，则跳过该数量。Psychic 服务端使用其能验证的物品、方块引用和 1–64 的数量。

### 语义同义词和权重

在数据包的 `data/<命名空间>/assistant_core/routing_lexicon/*.json` 添加文件，执行 `/reload` 后生效。每个文件定义一个作用域和一种路由语言。例句与玩家文本共用同义词表，同一概念的词组会映射到 TF-IDF 向量的同一维。`weights` 可选，乘在概念维度的 TF-IDF 权重上，有效范围为 0.1–5.0，默认 1.0。

```json
{
  "scope": "psychic:spirit_call",
  "language": "zh",
  "concepts": {
    "remaining_time": ["还要多久", "还余几刻"]
  },
  "weights": {
    "remaining_time": 1.2
  }
}
```

同资源 ID 由数据包优先级决定，其他文件会合并。重复的别名或概念权重取资源 ID 排序靠后的文件。命令、行为例句和材料别名继续由对应的 Psychic 数据文件管理。

## 请求格式

NeoForge 协商频道版本。每条请求包含连接内递增的请求 ID、原文、注册表引用和数量。区间采用 UTF-16 左闭右开下标，始终指向原文。客户端归一化全角数字、大小写和空格时保留到原文的位置映射。

`!熔炉 烧八个铁锭` 的请求示例。

```json
{
  "id": 1,
  "text": "!熔炉 烧八个铁锭",
  "references": [
    {"span": [1, 3], "candidates": [{"registry": "minecraft:block", "id": "minecraft:furnace", "translation_key": "block.minecraft.furnace"}]},
    {"span": [7, 9], "candidates": [{"registry": "minecraft:item", "id": "minecraft:iron_ingot", "translation_key": "item.minecraft.iron_ingot"}]}
  ],
  "quantities": [
    {"span": [5, 7], "value": 8}
  ]
}
```

注册表 ID 用于查找对象。翻译键可选，作为显示或诊断信息。唯一性由服务端按用途判定。同一个木桶名称用在句首可以指伙伴，用在「木桶里有粗铁」的条件里可以指容器种类。名称索引提供 `minecraft:barrel`，具体角色由路由决定。`八个` 可以提交数值 `8`，而「全部」「有……就……」留给 Task 解析器解释。

## 服务端怎样执行

1. 从网络连接取得发送者，在服务端线程检查请求大小、区间边界、标注类型、数量和注册表 ID。同一连接的重复请求只处理一次。客户端的 ID 和数量按玩家直接输入相同参数处理，继续走任务与权限校验。
2. 用服务器里的主名、别名、已选伙伴和当前位置确定目标。句首的 `minecraft:furnace` 只用于缩小候选范围。多个同名伙伴按现有规则匹配，服务端逐个检查归属和操作距离。「这台」仍由服务端射线确定实际方块。
3. 本地路由读原文和标注，生成 Task ID 与已验证的参数。例子里的 `minecraft:iron_ingot` 是否为目标产物、要从什么原料得到 8 个铁锭，由熔炉 Task 查服务端配方和可用材料决定。
4. 本地解析不了时，把原文和已识别的引用交给 AI，并提供当前伙伴可调用的工具。模型输出的 Task、对象 ID 和数量照常验证。任务队列与持久化规则保存注册表 ID 和数量。

服务端主路径只需要注册表、数据包 Task 定义、配方和当前世界状态。`MaterialSources` 接收已经解析的物品及数量，再做搜索和库存事务。回复继续发原版可翻译文本，由接收者客户端显示。

## 数据包与兼容

- 注册表显示名和 `material_language` 词表取自客户端资源包，重载客户端资源后刷新。服务端在登录和数据包同步时通过 `psychic:structure_references` 发送当前世界的结构和非空结构标签 ID。
- Psychic 指令统一走专用包，继续接受明确的注册表 ID、数字和服务端数据包别名。服务端限流，经过 NeoForge 的聊天取消钩子，再执行伙伴和 Task 权限检查。
- 普通聊天走原版通道。客户端只在远端声明支持 `psychic:spirit_call` 时拦截指令。

## 验收

- 专用服务端只加载模组与数据包。中文和其他语言客户端各用自己的显示名发出同一条指令，服务端生成相同的 Task 参数。
- 客户端资源包改名后无需重启服务端。新的名称能用于取物、烧炼及指定触发式烧炼的容器。
- 自定义伙伴别名、多个同名伙伴、同名物品、带空格的名称和全角数字分别有用例。同名物品标在同一区间，重复出现的同一名称各自有区间。归一化后仍能用区间从原文截取完整名称，条目名称里的代理对或组合字符保持完整。
- 未识别的词保留原文。越界标注、未知 ID 和未授权的目标无法执行任务。
- 结构化客户端发一次只执行一次。普通聊天继续在聊天栏显示。
