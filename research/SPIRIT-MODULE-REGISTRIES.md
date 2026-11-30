# 通灵功能模块与类型绑定

万物通灵沿用 System 将模块定义与启用列表分开的组织方式。伙伴适用的物品和方块实体、默认称呼、渲染和取料范围由 `psychic:spirit` 定义。整合包可以通过 Saturn 配置唤醒规则。Task 的执行器、事件触发和调度策略由 `psychic:behavior` 定义。

## 功能注册表

在 `data/<命名空间>/psychic/spirit_module/<名称>.json` 定义 `psychic:spirit_module` 条目。`tasks` 包含可复用的 Task ID。`trigger_words` 把 Task 的 `routing.operation` 映射到 Assistant Core 的同义词概念键。`task_mana` 使用 `tasks` 中的 ID 为每项工作或瞬时 Task 配置蓝耗。

`abilities` 引用 Saturn 的 Ability ID。绑定到同一伙伴的模块会合并能力列表，也可以单独绑定一个只有 Ability 的模块。战斗 Task 用动作的 `ability` 字段选中已绑定的 `psychic:strike`，储物直接读取绑定的 `psychic:storage`。 [Ability 配置](../docs/extensions.md#saturn-ability)

```json
{
  "tasks": ["psychic:status", "psychic:fetch"],
  "task_mana": {
    "psychic:fetch": {"mana_per_second": 1, "minimum_mana": 5}
  },
  "trigger_words": {
    "psychic:status": ["status_action", "remaining_time"],
    "psychic:fetch": ["fetch_action"]
  }
}
```

词组和权重定义在 `data/<命名空间>/assistant_core/routing_lexicon/*.json`，使用 `psychic:spirit_call` 作用域。这里引用的是 `concepts` 对象里的键。比如 `smelt_action` 在中文包含「烧」「熔炼」，在英文包含 `smelt`。单批、批量和条件烧炼共用该操作，Task 根据请求里的数量、去向和条件匹配。聊天触发词只参与语义路由。`psychic:hit` 等游戏事件仍走 Task 的 `trigger`。

## 类型绑定注册表

在 `data/<命名空间>/psychic/module_binding/<名称>.json` 定义 `psychic:module_binding` 条目。选择一个 `entity_type` 或 `block_entity_type`，都接受具体类型 ID 或以 `#` 开头的类型标签。实体类型绑定可以加 `item_tag` 限制随身伙伴的物品。`modules` 接受模块 ID 和模块标签。类型匹配到多个条目时，合并启用的模块和 Task。

```json
{
  "entity_type": "psychic:spirit",
  "item_tag": "psychic:pickaxe",
  "modules": ["#psychic:carried", "psychic:mining"]
}
```

```json
{
  "block_entity_type": "#psychic:furnace",
  "modules": ["psychic:status", "psychic:smelting"]
}
```

随身伙伴在背负、库存和飞行状态都按 `psychic:spirit` 查绑定，所以接单时即使还未生成飞行实体，也能调用模块。实体类型绑定 API 可查询其他实体类型；通灵与指令执行仍依赖对应的玩法目标。Java 可用 `SpiritModules.forEntityType`、`forBlockEntityType` 或 `forTarget` 查询模块。

每次接单时查找启用模块中的 `task_mana`。多个模块为同一 Task 提供配置时，按绑定 ID 排序后取模块装配顺序中第一项声明。字段省略时为零，未声明蓝耗的 Task 免费。

伙伴的 Task 列表取自类型绑定启用的模块。修改模块和绑定注册表后重开世界或重启专服。只修改同义词和组合语法可用 `/reload`。
