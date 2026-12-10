# 万物通灵 · 伙伴成长与交互扩展设计稿

玩家给青锋起名后，可以在轮盘里让它起飞或回背。青锋第一次协击命中时，达成「初次配合」，并说一句「刚才那下，配合得不错」。随着委托经验积累，它学会警戒。后来玩家换上钻石剑，可以把青锋和它的成就记录一起迁过去。

## 通灵物品成就

成就是单件通灵物品的经历，进度归该伙伴 UUID。主人有两把通灵剑时，各自记录自己的第一次协击。玩家可以从伙伴状态查看已达成项和进行中的进度。首次达成时可执行面向主人的 Saturn 动作，例如发送一句符合场景的伙伴台词。熔炉缺燃料、任务超时和主手占用仍走各自的状态提醒。

### 一个成就一个对象

每个成就都是 `psychic:spirit_achievement` 注册表里的一个对象，定义在 `data/<命名空间>/psychic/spirit_achievement/<名称>.json`。一个对象配置标题、说明、达成条件，以及可选的 `entity_action` 和 `bi_entity_action`。首版条件支持指定成果出现一次或累计多次，以及达到指定等级。可以给剑配置「初次配合」，给镐配置「第一次采到矿」，也可以让不同物品共用「达到 3 级」。成就 ID 也用于存档。下面是 `data/psychic/psychic/spirit_achievement/first_assist.json`。

```json
{
  "title": "achievement.psychic.first_assist.title",
  "description": "achievement.psychic.first_assist.description",
  "criterion": {
    "type": "psychic:task_result",
    "behavior": "psychic:assist",
    "result": "psychic:hit",
    "count": 1
  },
  "entity_action": {
    "type": "psychic:spirit_message",
    "target": "self",
    "message": "achievement.psychic.first_assist.message"
  }
}
```

### 达成时执行 Saturn 动作

| 字段 | Saturn 类型 | 服务端执行上下文 |
| --- | --- | --- |
| `entity_action` | `EntityAction.CODEC` | `entity` 是在线主人。伙伴在手中、背包里或以实体存在时都可执行。 |
| `bi_entity_action` | `BiEntityAction.CODEC` | `actor` 是该伙伴当前存在的 `SpiritEntity`，`target` 是同维度的在线主人。伙伴在背上或飞行时可执行。 |

两个字段都接受 Saturn 的单个动作对象或动作数组，可以直接用已有的动作、条件和组合方式。内置动作 `psychic:spirit_message` 会在主人的聊天栏显示 `[伙伴名] 台词`。若要让消息只在通灵实体在场时发送，可把示例里的 `entity_action` 换成下面的 `bi_entity_action`，动作会把消息发给双实体上下文里的主人。

```json
{
  "bi_entity_action": {
    "type": "psychic:spirit_message",
    "message": "achievement.psychic.first_assist.message"
  }
}
```

`title` 和 `description` 用于成就列表。台词由 `psychic:spirit_message` 的 `message` 决定，可用翻译键或 Minecraft 文本组件。整合包仍可配置 `saturn:send_message`、声音、效果或其他 Saturn 动作。省略两个动作字段时，达成项直接记入成就列表。原任务的数量和结果仍走现有反馈。

服务端先将该成就标记为达成，再执行动作。两个字段都配置时，先执行 `entity_action`，再检查双实体上下文并执行 `bi_entity_action`。主人不在线时跳过达成动作。伙伴尚无实体、实体已移除或与主人不同维度时，跳过双实体动作。动作跳过或执行报错后保留达成记录，登录、起飞或任务重试时不补跑。

### 通灵定义通过标签选用

成就标签定义在 `data/<命名空间>/tags/psychic/spirit_achievement/<名称>.json`。例如 `data/psychic/tags/psychic/spirit_achievement/sword.json`。

```json
{
  "values": ["psychic:first_assist"]
}
```

在 `data/psychic/psychic/spirit/sword.json` 的通灵定义中，用可选的 `achievement_tags` 挂载标签。

```json
{
  "item_tag": "psychic:sword",
  "material_search_range": 8,
  "render": "psychic:sword",
  "achievement_tags": ["#psychic:sword"]
}
```

多个通灵定义可以引用同一个通用成就标签。整合包可向现有标签追加自己的条目，也可定义专属标签和成就，支持原版的嵌套标签、可选条目与 `replace`。同一成就从多个标签命中时只装配一次。`achievement_tags` 缺省为空，仍可照常通灵和做任务。缺失的标签视为空，并在加载检查中给出定义 ID 和标签 ID，便于排查。

### 成果与存档

服务端在实际成果确认后记进度。协击按伙伴实际命中算，采掘按成功破坏并结算掉落算，取料按实际交付算。同一次成果只记一次，暂停、恢复和重试沿用已有操作的结算点。成果上报独立于经验发放，经验配置为零的动作同样可以推进成就。Java 和 KubeJS 扩展通过服务端成果接口报告指定结果，数据包可用同一种条件匹配这些结果。挡刀、传承及复原玩法接入后，可在各自成功结算时报告对应的成就事件。

按伙伴 UUID 保存成就 ID、累计进度及是否已达成。旧存档从空记录开始，首次协击一类的事件从安装后开始统计。等级成就可以按已有等级静默标记达成，迁移时跳过达成动作。换载体时按新通灵定义的标签计算可用成就，原有记录随伙伴保留。被移除的成就或标签暂不推进，重新装回时按原 ID 接续，已达成项也不会再次执行动作。调整计数门槛后保留既有达成结果和未达成累积值。

## 成长解锁行为

继续按现有工作成果给经验，等级由 `growth_profile` 算出。首版先给剑、镐和熔炉各加一个解锁。剑可在 3 级学会短时间警戒，在附近出现敌对生物时提示主人。镐可以学习沿相邻矿块采掘，沿用正常工具、掉落和领地检查，并限制单次范围与数量。熔炉可以接受一次性提醒委托，在当前炉次完成后通知主人。

在绑定模块的 `behavior` 中加可选的 `minimum_level`，默认 `1`。整合包可以调整门槛，或通过现有 `module_binding` 给不同载体配置各自的行为。一个动作类型可以由多个行为以不同参数和门槛调用。等级满足时自动可用，状态查询可显示下一项解锁。

```json
{
  "type": "active",
  "target_types": ["carried"],
  "minimum_level": 3,
  "commands": ["警戒", "watch"],
  "action": {"type": "psychic:watch_threats", "duration_ticks": 200}
}
```

聊天、轮盘、事件、Java 和 KubeJS 共用服务端等级检查。判断顺序为载体匹配、模块和权限、等级与能力条件，再结算蓝量。依赖等级的持续行为在恢复或继续推进前重新检查。已有伙伴按当前经验直接获得达标行为，安装时不补发解锁提示。数据包提高门槛或移除行为后，存档经验继续保留。等级配置低于某行为的门槛时，在加载检查中指出对应行为和成长档案。

## 同类载体传承

在传承界面放入自己的通灵物品、未通灵的新载体和媒介，预览新载体将获得的分工，确认后迁移。首版默认允许剑到剑、镐到镐。固定伙伴已有拆下重放的身份保留流程，跨物品和机器的传承留待有实际玩法时扩展。

使用 `/psychic transfer` 打开界面。默认每次消耗一块紫水晶碎片。确认后旧载体、新载体与剩余媒介一并返还。成就可以用 `{"type":"psychic:event","event":"psychic:carrier_transfer","count":1}` 监听传承成功。Java 扩展可订阅 `CarrierTransferEvent` 校验迁移目标，或通过 `copyStorage` 指定随伙伴移动的扩展存储。

迁移保留伙伴 UUID、主人、伙伴名和别名、经验、当前蓝量及成就记录。新载体匹配自己的通灵定义、成长档案、成就标签、模块、能力和渲染，等级按保留的经验计算，蓝量按新上限截断。两件物品分别保有自身的原版耐久和物品组件，旧物品回到普通状态。该伙伴已经被选中时，选中引用仍指向原 UUID。

`data/<命名空间>/psychic/carrier_transfer/<名称>.json` 定义来源与目标物品标签、媒介以及可选的复原材料。同标签可以包含其他模组的物品。多条规则匹配时先取 `priority` 最小的一条，同优先级按规则 ID 排序。首版界面用同一套交互读取这些规则。

```json
{
  "source_item_tag": "psychic:sword",
  "target_item_tag": "psychic:sword",
  "priority": 0,
  "medium": {"ingredient": "minecraft:amethyst_shard", "count": 1},
  "recovery": {"ingredient": "minecraft:amethyst_shard", "count": 3}
}
```

确认时服务端重验所有输入、归属、目标适用性和操作权限。源伙伴须已收回为物品，并已交付在途货物和伙伴库存内的战利品。仍有任务或对话蓝量预留时，先完成或取消。转移与扣除媒介在一次操作里结算，重复点按只成功一次。默认只搬运明确定义的伙伴记录，其他模组可以注册可迁移的伙伴数据及目标校验。任务、槽位、机器订单和运行中的路线由各自载体管理。

## 挡刀与破碎复原

现有护主是在主人受击后反击。新增挡刀作为独立能力，由提供该能力的高等级随身伙伴在主人将要死亡时触发。持有、回背或在身边飞行时可参与，最终由服务端核对实际在手或在场状态。原版死亡保护先结算。每次只选择一个满足条件的伙伴，优先使用选中的伙伴，其余按能力配置的优先级和 UUID 排序。主人共用冷却。成功时主人保留 1 点生命，伙伴消耗蓝量和耐久，以短音反馈。首次挡刀可以通过成就播放专属台词。

用 Saturn Ability 配置 `psychic:guard`，放在 `data/<命名空间>/saturn/ability/` 下，通过 `spirit_module.abilities` 绑定。最低等级、蓝耗、耐久消耗、冷却、优先级、`damage_condition`、`allow_pvp` 和 `allow_break` 均可配置。内置剑在 5 级解锁，消耗 40 蓝量，主人共用 60 秒冷却，在场飞行伙伴须处于主人 16 格内。先扣 8 点耐久，如果载体仍完好，再用 `surviving_durability` 将剩余耐久限制为最多 1 点。省略该字段时仅扣除配置的耐久。PvP 默认关闭，绕过无敌的伤害始终排除。`allow_break` 默认为假，内置剑开启并要求存在复原规则。判定在原版死亡保护失败后、调用 `die` 前完成。成就用事件 `psychic:guard` 监听挡刀成功。

符合复原规则的载体在主人使用时耗尽耐久，可以留下绑定原主人的残片。普通使用破损和挡刀破损共用一次结算，残片在背包已满时落在主人脚边。用 `/psychic recover` 打开复原界面，放入残片、符合标签的未通灵载体和材料。默认需要 3 个紫水晶碎片。复原保留 UUID、主人、名字、经验、成就和未交付的货物及战利品，蓝量为新上限的 10%。`/psychic recover list` 可查看待复原的伙伴。成就用事件 `psychic:carrier_recovery` 监听复原成功。

复原凭证按伙伴 UUID 和本次破碎标识核销。复原记录已被领取时，重复残片失效。载体与飞行实体退场后才生成记录。待复原记录与玩家背包一起保存，残片发放前重启会在玩家上线后继续发放。复原要求背包有空位，确认时一起扣除媒介、写入新载体并核销记录。数据包撤掉匹配规则时保留已有记录和残片，恢复兼容规则后可以继续复原。

按实际伤害、对手和伙伴代价选挡刀者的后续规则见 [伙伴协同设计](SPIRIT-COORDINATION.md#挡刀怎么选)。

## Saturn 伙伴轮盘

伙伴轮盘用 Saturn 的 `WheelDefinition` 独立注册。默认按 `G` 打开，可在 Minecraft 控制设置重绑，点击扇区即执行。伙伴轮盘不显示 HUD 格。Ability 默认盘继续由 `R` 打开。

| 位置 | 接入方式 |
| --- | --- |
| 公共端 | 用 `WheelSourceTypes.register(source, false)` 注册独立动态页，用 `WheelEntryKinds.register` 注册伙伴行为扇区类型。伙伴动作走 Psychic 的行为与权限服务。 |
| 客户端 | `WheelDefinitions.register` 注册触发式伙伴轮盘。`WheelMenuContent.register` 从本地服务端快照读条目并提供标题、图标、可用状态和冷却。 |
| 上行请求 | 沿用 Saturn 的 `WheelActionC2SPayload`。扇区 ID 包含伙伴 UUID、行为 ID 和轮盘上下文编号。`WheelEntryKind.exists` 检查行为和快捷配置仍存在，服务端 `WheelSource.offers` 核对当前上下文与条目，再由 `WheelEntryKind.trigger` 执行。 |
| 下行状态 | 复用 Psychic 现有选中伙伴 UUID，并同步选中伙伴的快捷行为及可用状态。现有成长包负责名字、等级和蓝量。选中对象、维度或快捷项列表变化时更新轮盘上下文编号，状态和冷却变化只更新显示。 |

首版给选中的随身伙伴显示「起飞」「回背」「取回」，选择对象沿用 `/psychic select` 和唯一可选伙伴的规则。起飞与回背走现有 `psychic:hover`、`psychic:back`。取回与 `/psychic equip` 共用取回逻辑，要求伙伴已在背上且主手空着。不可用项留在原位并提示原因。伙伴掉落、换维度或选中对象变动后，旧条目请求失效。没有可选伙伴时动态页为空。

在 `behavior` 中加可选的 `wheel` 段，例如 `"wheel": {"title": "wheel.psychic.hover", "order": 10}`。只把模块已经绑定、可无参数执行的主动或瞬时行为列进去。动作标题由语言文件提供，可配 Saturn 的图标引用。服务端向客户端同步轮盘需要的摘要，客户端无需加载完整行为注册表。快捷项按 `order` 和行为 ID 排列，冷却和蓝量变化只更新状态。数据包、Java 或 KubeJS 增加的行为也可声明快捷项。首版条目由动态页提供，Saturn 的个人布局继续存放其原有配置。

Saturn 的灰显是显示提示，点击仍可能发请求。服务端按条目 ID 重新检查伙伴是否可访问、动作是否仍可用、冷却和蓝量是否满足。权限和实际交互结果以服务端为准，连续点击走现有任务并发与冷却规则。

## 兼容与验收

- **旧数据。** 现有配置格式新增的字段均可省略。旧行为门槛为 1，旧自定义通灵定义可按需添加成就标签。成就记录通过现有 Saturn `DataStorage` 体系保存，残片的单次复原记录由服务端存档统一管理。沿用当前动态注册表的生效时机，修改成就、行为、模块和成长配置后重进世界或重启专服，语言资源可通过资源重载更新。
- **成就。** 在关闭 AI 的游戏里验证两把同名剑各自达成「初次配合」，以及暂停、恢复、重登和传承后的进度。用数据包验证两种 Saturn 动作分别定位到主人、伙伴与主人这一对实体，以及主人离线或伙伴没有实体时的处理。向内置标签追加成就，并从另一个标签重复引用同一 ID，确认只计一次。移除标签再恢复，检查原进度与达成状态。
- **现有入口。** 用聊天、轮盘和 KubeJS 分别请求等级锁定的同一行为，确认都在执行前拒绝。用自定义物品标签和 Saturn 模块配置重跑一次成长与传承。
- **身份与物品。** 覆盖重复确认、背包已满、重登、死亡掉落与 `keepInventory`、重启后恢复。检查成功后只有一个有效 UUID，原物品与新物品各自的原版属性保持一致。旧配置缺失或输入临时失效时，玩家的载体和材料仍可取回。
- **轮盘与战斗。** 用实际依赖版本检查翻页、提示和三项快捷操作，覆盖同名伙伴、旧快照、主手占用及专用服务端加载。验证原版图腾先触发，多把剑同场只挡一次，禁用的伤害来源和蓝量不足时沿用原版伤害结算。

推荐按通灵物品成就和轮盘、等级解锁、载体传承、挡刀及复原的顺序实现。载体传承先验证身份移动和数据包规则，再由残片复用这套校验。

[基础设计](DESIGN.md) · [任务设计](TASK-DESIGN.md) · [成长设计](SPIRIT-MANA-AND-PROGRESSION.md) · [模块绑定](SPIRIT-MODULE-REGISTRIES.md) · [Weapon Spirit 参考源码](https://github.com/nyxs1814/weapon-spirit/tree/1432cf407c386bf0e660641266eee7d43ca7a2bc)
