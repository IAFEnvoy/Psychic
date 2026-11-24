# Psychic 扩展指南

代码按 System 的习惯分包。`registry` 声明注册表，`data` 定义可序列化数据，`module/builtin` 提供默认能力，`spirit` 管理通灵和执行权限，`event`、`command` 接入 Minecraft。Saturn 提供 Codec 校验和可翻译文本，Assistant Core 提供离线意图匹配。

通灵组件和方块附件共用 `SpiritState`。它的 `owner` 是可选的 `EntityReference<LivingEntity>`，服务端按引用中的 UUID 校验命令和任务权限。玩家通过游戏内操作唤醒对象时会成为主人。Java 扩展可以用 `SpiritState.dormant().awaken(definitionId, autoAssist)` 创建无主伙伴，或用 `withOwner(Optional.empty())` 清除主人。已唤醒的无主伙伴不接收指令，方块掉落成物品并重新放置时保留原主人状态。

## 数据包与资源包

- 在 `data/<namespace>/psychic/spirit/<name>.json` 定义伙伴。用 `item_tag` 或 `block_entity_tag` 选择通灵对象，`condition` 决定唤醒条件。多个伙伴定义匹配时选 `priority` 较大的定义，同优先级按 ID 排序。
- 在 `spirit_module` 注册表组合 Task、Ability 和 Assistant Core 触发词，在 `module_binding` 注册表按实体或方块实体类型启用模块。[模块与绑定示例](../research/SPIRIT-MODULE-REGISTRIES.md)
- 在功能模块的 `task_mana` 中按 Task ID 配置每秒蓝耗 `mana_per_second`、开工门槛 `minimum_mana`、瞬时蓝耗 `instant_mana` 或离散物品传输的 `transfer_mana`。蓝量耗尽会让任务保留当前阶段并暂停，恢复后继续。熔炉在取料和送回产物时结算 `transfer_mana`。Task 的 `growth.experience_per_result` 设置每个成果的经验。[蓝量与成长](../research/SPIRIT-MANA-AND-PROGRESSION.md)
- 可选的 `address_aliases` 为该定义提供额外称呼。聊天点名同时匹配游戏内物品或方块名称、这些称呼以及玩家设置的主名和别名。取最长匹配，所有同等匹配的可操作伙伴各自接单。`/psychic select` 仍用于选择单个伙伴。
- `material_search_range` 设置容器搜索半径，单位为方块，取值 0 到 16。缺省为 0，剑、镐、斧和熔炉的内置定义设为 8。固定伙伴以方块中心为原点，随身伙伴以接单时玩家的位置为原点。方块容器通过已加载区块的方块实体 Map 查找，箱船、矿车等移动容器通过实体物品自动化 capability 接入。熔炉会在同一范围内寻找可装入燃料槽的燃料，按本单缺少的燃烧时间取用。随身伙伴需要配置 `psychic:fetch` 行为。
- 在 `data/<namespace>/psychic/behavior/<name>.json` 定义 Task，必须用 `type` 指定 `active`（委托）、`passive`（被动）、`triggered`（事件触发）或 `instant`（瞬时）。`target_types` 可填 `carried`、`fixed`，`requires` 可填注册过的能力 ID，例如 `psychic:flight`。Task 的 `priority` 数值越小越先运行，还可指定 `interruptible`、`resume`、`timeout_ticks` 和 `cooldown_ticks`。瞬时 Task 直接返回结果，被动飞行 Goal 和持续任务使用优先级。
- 使用 `commands` 声明明确口令，`examples` 提供按语种分类的无参数例句，`arguments: true` 启用口令后的参数。`trigger` 绑定事件，`action.type` 指定执行器。动作实现负责解析和验证参数。
- 可选的 `tool_description` 描述 Task 的效果和参数格式。AI 路由会把当前伙伴可调用的主动和瞬时 Task 导出为函数。带参数的 Task 接收 `{"arguments":"..."}`，无参数的 Task 接收 `{}`。Java 执行器可覆盖 `parsesArguments` 校验参数，也可用 `compactCommand` 启用中文口令和参数之间省略空格的写法。
- 在 `assets/<namespace>/psychic/spirit_render/<name>.json` 设置随身伙伴的 `back`、`hover`、`free`。可选的 `work` 用于飞往工作目标，缺省时沿用 `free`。每个姿态可设 `offset`、`rotation`、`pivot`、`scale`，旋转单位为度。`item_model` 可指定资源包中的物品模型。伙伴定义通过 `render` 指向该配置。背负以玩家躯干为基准。空中姿态先把模型包围盒中心对齐实体碰撞箱中心，再应用资源包变换。
- 默认进度事件为 `psychic:kill`、`psychic:mine`、`psychic:smelt`。把其中一个填入 `progress_event`，并使用 `psychic:progress` 条件设置 `minimum`。采掘进度认可 `#psychic:attunement_ores` 中的方块。内置协击由 `psychic:hit` 触发，护主由 `psychic:hurt` 触发。
- 通灵剑接近目标后会围绕目标飞行，按攻击间隔持续命中。与怪物和动物交战时，接战后由剑检查自己到目标的视线。战斗 Ability 的 `attack_interval_ticks` 默认是 20 Tick。玩家之间需要在 5 秒内由同一人对同一目标造成两次伤害才触发。剑的资源包配置用 `align_attack` 启用战斗转向，使用剑尖向下的 `work` 或 `free` 姿态作为基准。
  控制飞行的 Task 可以通过 `TaskExecution.poseDirection()` 提供世界坐标中的目标朝向。客户端每 Tick 向该姿态插值。持续飞行使用原版飞行寻路绕开障碍物，并以实际位移更新朝向。
- 协击和护主在距主人 6 格内接战。接战后战斗 Ability 的 `pursuit_range` 决定目标最多可离主人多远，默认为 16 格，可设为 6 到 32 格。
- 生物满足装备的击杀通灵条件后会唤醒装备，并可触发同一套协击和护主。战斗结束后伙伴回到生物的原装备槽。两次命中的判定用于玩家之间的 PvP。

伙伴和行为是数据包注册表，修改后重新进入世界或重启服务端加载。资源包可通过客户端资源重载刷新。可从内置的 [伙伴定义](../src/main/resources/data/psychic/psychic/spirit) 和 [行为定义](../src/main/resources/data/psychic/psychic/behavior) 开始改。

## Saturn Ability

功能模块在 `abilities` 中引用 `data/<namespace>/saturn/ability/<name>.json` 的 Ability ID。模块可以只提供 Ability。Java 可用 `SpiritModules.abilities(level, target)` 查询目标已绑定的能力。

### 方块交互

给方块实体的模块绑定一个 `psychic:block_interaction` 类型的 Ability，再按需加入 `psychic:block_press`、`psychic:block_hold` 和 `psychic:block_release` 三个 Task。点按调用方块的原生空手交互。长按按 `repeat_interval_ticks` 重复交互，打开界面后结束。主人要能触及方块，视线也要通畅。交互经过 NeoForge 右键事件和 `SpiritAccessEvent`。

`max_hold_ticks` 省略或为 0 时只允许点按。长按上限可设为 1 到 600 Tick，省略指令时长时取 40 Tick 与上限中的较小值。可用 Saturn 的 `BlockAction` 配置 `on_press`、`on_hold`、`on_release`，公式可读取 `hold_ticks` 和 `elapsed_ticks`。自定义 `on_press` 后，持续阶段只有配置了 `on_hold` 才会重复触发动作。支持暂停的 Task 暂停时会松开，恢复时重新按下。

内置示例为钟。潜行空手右键唤醒后，站在能正常敲钟的一侧，可发送 `!钟 点按`、`!钟 长按3秒` 或 `!钟 松开`。钟默认每秒敲一次，单次最多持续 10 秒。

### 协击与护主

协击和护主的 `psychic:assist` 动作通过必填的 `ability` 引用目标已绑定的 `psychic:strike` Ability。伤害 `damage` 支持 Saturn 数值公式，`condition` 检测飞行伙伴，`target_condition` 检测飞行伙伴和目标。成功命中后可以运行 `on_hit` 双实体动作，动作的 actor 为飞行伙伴。追击、返航和蓝耗按 Psychic Task 调度。

### 储物与击杀掉落

默认战斗模块还引用 `psychic:combat_storage`。`psychic:storage` 的 `slots` 支持 1 到 27，可选的 Saturn `condition` 以飞行伙伴为检测对象。

```json
{
  "type": "psychic:storage",
  "slots": 9,
  "hidden": true
}
```

飞行伙伴打出最后一击后，从 NeoForge 的生物掉落事件中收走能装下的物品。储物内容使用 Saturn 的容器数据格式，存到原物品的 `psychic:storage` 组件，随伙伴飞行、回背和存档。装不下的掉落留在原地。玩家背包空间不足时，未交付部分留在伙伴身上，伙伴靠近玩家或回背后继续尝试交付。生物伙伴把捡到的物品放到主人脚边。

领地模组可取消 `psychic:capture_loot` 的 `SpiritAccessEvent`，`source()` 为被击杀生物所在位置。已收进储物的掉落会通过 Saturn 发布 `psychic:loot_captured`，信号包含主人、猎物、伙伴物品和成功收集的物品列表（`TriggerPayload.ITEMS`）。Saturn 的触发规则、Ability 或脚本可监听该信号。

## 聊天路由

带参数的自然语言可由公共语法成分解析，并按 Task 的 `routing` 声明检查完整约束。中英文语法位于 `assistant_core/routing_grammar`，支持 Java 和 KubeJS 提供新的类型解析器。[可组合的 Task 路由](../research/COMPOSABLE-TASK-ROUTING.md)

本地先匹配口令和无参数例句。取物和烧炼会单独解析数量与物品，例如 `取八个铁锭`、`铁锭烧8个`、`烧一组铁锭`、`smelt 8 Raw Iron`。聊天支持注册表 ID、数据包别名，以及客户端当前语言和资源包显示的物品名、容器名。单批烧炼也可以指定目标产物，熔炉会按当前配方查找能凑齐整批的原料。内置的「组」和「半组」分别表示 64 和 32 件。

在 `data/<namespace>/psychic/material_language/<name>.json` 新增材料词表。`language` 使用 Minecraft 语言代码，省略时对所有语言生效。内置中英文词表可作为回退。`items` 和 `blocks` 按注册表 ID 配置别名，`units` 配数量倍数，`quantities` 配固定数量。可用 `digits` 和 `ten` 定义中文这类数字写法。多个资源共用别名时可直接用带命名空间的 ID 指定。以下示例让 `取 2捆粗铁` 解析成 16 个粗铁。

客户端使用 NeoForge 的 `Tags.getTagTranslationKey` 读取物品和方块 Tag 在当前语言资源中的名称。NeoForge 的 `Raw Meats` 对应 `#c:foods/raw_meat`，`Cooked Meats` 对应 `#c:foods/cooked_meat`。取料可用 `!青锋 fetch 4 Raw Meats` 或 `!青锋 fetch 4 #c:foods/raw_meat`。服务端按当前 Tag 成员从附近容器凑足数量，允许混合不同成员。

```json
{
  "language": "zh_cn",
  "items": {"minecraft:raw_iron": ["原铁"]},
  "blocks": {"minecraft:barrel": ["储料桶"]},
  "units": {"捆": 8},
  "quantities": {"半捆": 4}
}
```

配置模型后，本地无法解析的聊天指令会发给 AI。游戏进程读取 `PSYCHIC_MODEL_API_KEY`，使用 DeepSeek 端点时也可读取 `DEEPSEEK_API_KEY`。在 `config/psychic-ai.toml` 中修改 `enabled`、`endpoint` 和 `model`，重启后生效。默认端点为 DeepSeek Chat Completions。使用无需密钥的本地兼容模型时可设 `api_key_required = false`。模型返回的函数仍由服务端校验目标、权限和参数。

AI 路由可以用 `lookup_registry` 查当前服务端的注册表及注册项，用 `lookup_tag` 查 Tag、成员样本或某注册项所属的 Tag，用 `lookup_recipe` 按 ID、类型、输入或产物查已加载的配方。配方的产物来自配方公开的展示数据。每条指令最多两次只读查询，同名伙伴共用额度。查询与最终决策合计限时 12 秒。每次查询最多返回 6 条结果，查询额度用完后模型只能选任务或报告无匹配。

AI 无法确定指令时，可以在同一轮返回最多三个候选任务。玩家可在 30 秒内直接在聊天栏回复候选编号。服务端在执行前重新检查目标、权限和参数，同一份候选只能确认一次。发出新的 `!` 指令会清除上一份候选。

批量烧炼可以用 `!熔炉 全烧 minecraft:raw_iron` 发起。熔炉在定义范围内逐批从同一个容器取料，补足所需燃料，完成后将该批产物送回原容器。原容器装不下或失去访问权限时，任务结束，产物留在输出槽。服务器重启后，炉内已投入的原料仍按原版烧炼，批量任务需要重新发起。

`!熔炉 木桶里面有粗铁就帮我烧一下` 给指定熔炉设置一条持续规则。它会在已加载的搜索范围内检查指定类型的容器，使用相同的批量流程，并继续处理后续放入的原料。配置者在线且与熔炉处于同一维度时，规则可以在玩家离开交互距离后运行。`!熔炉 停止自动烧炼` 移除规则，已开始的批次可以完成。重新设置会替换原规则。

通灵方块掉落为方块物品时，物品组件 `psychic:block_spirit` 携带伙伴的身份、归属、进度、主名和别名，以及已设置的自动烧炼规则。重新放置时恢复这些数据。中断的批次由原版方块掉落流程处理炉内物品。

以下 Task 可以加入两种伙伴的 `tasks`。

```json
{
  "type": "instant",
  "target_types": ["carried", "fixed"],
  "commands": ["打个招呼", "greet"],
  "action": {
    "type": "psychic:say",
    "text": { "text": "你好！" }
  }
}
```

## Java API

实现 `SpiritAction` 或 `AttunementCondition` 并提供 `MapCodec`。使用自己模组的 `DeferredRegister`，分别向 `PsychicResourceKeys.ACTION_TYPE` 或 `PsychicResourceKeys.CONDITION_TYPE` 注册 Codec，数据包通过 `type` 引用。使用 `SpiritContext.target()` 区分 `SpiritTarget.Carried` 与 `SpiritTarget.Fixed`。机器模组可以用自己的接口实现状态查询、切换配方和启停。

支持生物发起的动作可覆盖 `SpiritAction.supportsActor`，通过 `SpiritContext.actor()` 获取发起者。`SpiritService.awakenEquipped` 可按数据包条件唤醒生物装备。

使用 `SpiritTarget.names()` 和 `names(SpiritNames)` 统一读写命名数据。`SpiritNames` 封装有序名称列表，第一项为主名，其余为别名。方块伙伴用 `psychic:block_spirit_names` attachment 保存，物品伙伴用 `psychic:spirit_names` 数据组件保存。

服务端线程可以通过 `SpiritService.progress` 上报扩展进度事件，或用 `SpiritService.execute` 发起伙伴已配置的行为。执行时检查归属、目标能力和距离。领地模组可订阅 `SpiritAccessEvent` 并取消通灵或具体操作。自定义动作应在回调内检查自身参数与机器状态。

自定义执行器可以声明 `targets()`、`kinds()` 和 `supports(target)`。持续操作用 `SpiritTasks.submit(context, execution)` 接入调度，`TaskExecution.tick()` 返回 `true` 时结束。`started(resuming)` 在取得控制后调用，`paused()` 在让出控制时调用，`stopped(reason)` 负责清理。运行实例可通过 `valid()` 检查目标，通过 `interruptible()` 声明当前阶段是否允许被抢占，并用 `progress()` 提供状态摘要。`channel()` 声明固定机器的工作位，飞行任务使用共享的 `WORK` 控制位。被动飞行执行器可以实现 `createGoal(entity)`。用 `SpiritTasks.registerRequirement` 注册能力判定，用 `SpiritTasks.trigger` 分发自定义触发事件。

容器取料会发送 `psychic:extract_material` 操作的 `SpiritAccessEvent`。`source()` 给出容器的位置，接入领地模组时可用它判断权限。其他机器可以用 `MaterialSources.forMachine(context, request)` 获取取料计划，再在同一笔 NeoForge 事务中调用计划的 `extract` 并投料。熔炉在飞行结束时提交事务。随身伙伴抵达各容器后分别提交取料，取出的物品作为待交付货物保存在伙伴的物品组件上，返程后再提交背包入库。

已通灵的方块容器由自身的行为主动出料。自动取料在查看库存和实际扣料前都会跳过它。双箱任一半已通灵时，整个双箱也会跳过。

`SpiritContext.entity()` 返回当前在空中的伙伴，`origin()` 返回实体的位置、固定伙伴的方块中心或玩家位置。物品切换到实体模式后，由实体持有原始 Stack，`SpiritTarget.Carried.stack()` 仍可访问它。持续任务可使用 `SpiritEntity.flyTo(context, ...)` 发起单段飞行，或在同一个 `TaskExecution` 中推进多段 `flightLeg`。召回、退出游戏或切换维度会中止飞行任务，已经取得的材料随原始 Stack 保存，靠近主人或返回背包后继续交付。

## KubeJS

在 `kubejs/server_scripts` 中按 ID 注册条件和动作，再在对应 JSON 中使用 `{"type":"psychic:script","callback":"mypack:ready"}` 或 `{"type":"psychic:script","callback":"mypack:greet"}`。回调通过 `event.player`、`event.arguments`、`event.item`、`event.blockEntity` 读取上下文。`event.entity` 提供空中的伙伴实体，`event.origin` 提供行为位置。动作调用 `event.success()` 完成并可用 `event.setReply()` 给出短回复，条件用 `success()` 表示通过。脚本能力停用或未返回成功时，通灵条件判为未通过，动作返回失败。

```js
PsychicEvents.condition('mypack:ready', event => {
  if (event.player.experienceLevel >= 5) event.success()
})

PsychicEvents.action('mypack:greet', event => {
  event.setReply('在，随时可以开始。')
  event.success()
})
```

持续任务可以使用 `{"type":"psychic:script_task","callback":"mypack:work"}` 作为 `action`，并监听 `PsychicEvents.task('mypack:work', event => { ... })`。回调只在该 Task 获得控制的 Tick 内推进，`event.tick` 从 1 开始按实际运行的 Tick 计数，暂停期间停计。调用 `event.success()` 结束，留空则继续运行。脚本可以在完成时设置回复，并通过 Task 定义配置超时。

