# 可组合的 Task 路由

客户端仍提交原文、注册表引用和数量。服务端在选好伙伴后解析指令，用物品、容器等类型查找注册表候选，并留下每个成分的语义。整句必须由成分覆盖。同一句话若能得到多份不同的参数，提示玩家消歧。

Assistant Core 的 `DirectiveGrammar` 接受文字成分和宿主提供的类型解析器。 `DirectiveContract` 校验 Task 是否接收完整的语义字段，再生成其现有执行参数。万物通灵在执行前继续检查动作、Task 能力、目标权限和参数。无法用语法完整识别的请求继续尝试明确口令、无参数例句和 AI 回退。

## 数据包语句成分

内置动作词由已启用的功能模块从 Assistant Core 词表引用。语法文件继续定义数量、来源、去向和条件等可组合成分。[通灵功能模块与类型绑定](SPIRIT-MODULE-REGISTRIES.md)

将规则写入 `data/<命名空间>/assistant_core/routing_grammar/<名称>.json`。使用 `psychic:spirit_call` 作用域及 `zh` 或 `en` 语言键。相同作用域和语言的不同文件会合并，`/reload` 重新加载。

```json
{
  "scope": "psychic:spirit_call",
  "language": "zh",
  "phrases": [
    {"pattern": ["分拣"], "set": {"operation": "example:sort"}},
    {"pattern": ["放进", "<destination_container@container>"], "phase": 2, "set": {"destination": "container"}}
  ]
}
```

- `pattern` 是固定词组或类型参数的有序列表。`<item>` 捕获物品 ID，`<count>` 捕获 1–64 的整数，`<container>` 捕获可承载方块实体的方块 ID。
- `<字段@类型>` 使用同一个类型解析多个角色。例如来源和去向都可以用 `container` 解析，并分别写入 `source_container` 和 `destination_container`。
- `set` 写入固定字段，动作使用 `operation`。`phase` 的值按顺序递增，内置规则用阶段 0 处理前置条件，1 处理动作和参数，2 处理去向。同阶段可以组合多段，重复赋值的候选会被淘汰。

## Task 声明

在 Task 定义中设置 `routing`。例如，一个分拣动作要求物品和指定去向，可以将下面的声明加入已绑定相应执行器的 Task。

```json
{
  "operation": "example:sort",
  "fields": {
    "item": {"required": true},
    "destination": {"required": true, "value": "container"},
    "destination_container": {"required": true}
  },
  "arguments": ["$item", "$destination_container"]
}
```

`fields` 列出 Task 能接受的字段。`required` 要求请求显式提供该字段，`value` 限定已出现字段的值，`default` 在生成参数时提供默认值。`arguments` 使用 `$字段` 引用解析结果。改动 Task 注册表定义后重新进入世界或重启专服。

取物、单批烧炼、批量烧炼、条件烧炼和状态查询已使用这套声明。比如批量烧炼接收「附近容器」「全部」「放回原处」，如果明确要求只用木桶里的原料，现有 Task 会提示无法满足该约束。

Java 可以用 `SpiritDirectiveRouting.registerSlot(id, resolver)` 注册带命名空间的新类型。KubeJS 可以订阅 `PsychicEvents.routingSlot`，读取 `event.text`，通过 `event.addCandidate` 返回匹配的值。回调可能收到同一条指令里的多个候选片段，应保持只读。
