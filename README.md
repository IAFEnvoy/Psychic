# Psychic

Psychic brings weapons, tools and machines to life. Awaken several companions, give each a name, and send private orders through ordinary chat.

## Install and build

- Minecraft 26.1.2 and NeoForge 26.1.2.129
- Saturn 1.4-beta.1 on the client and server
- Jupiter 2.4.2 on the client and server
- KubeJS 26.1.2-8.0.8 for optional server scripts

Install the Psychic, Saturn, and Jupiter JARs in `mods/` on both the client and server. The Psychic JAR includes Assistant Core 1.0-beta.1 through NeoForge Jar-in-Jar.

To build from source, clone with `--recurse-submodules` or run `git submodule update --init --recursive` in an existing checkout. Build with Java 25 and `./gradlew build`. The bundled Psychic JAR is in `build/libs/`.

## Development test mod

Run `./gradlew runTestClient` or `./gradlew runTestServer` to load `psychic_test` alongside Psychic in a dedicated run directory. Use `./gradlew testModJar` to build the test mod for another NeoForge instance. [Test data and scenarios](src/test-mod/README.md)

## Awaken a spirit

Only the owner can name, select, or command a spirit. An awakened block retains its owner when dropped and placed again. Datapacks can define how players awaken items and blocks through Saturn actions. [Awakening actions and conditions](docs/extensions.md#saturn-通灵动作与条件)

- Operators can hold one supported item in their main hand and run `/psychic awaken`, or look at a supported block entity and run `/psychic awaken block`. The command awakens it immediately and assigns the operator as its owner.
- Use `/psychic list`, `/psychic select <number or name>` and `/psychic name <name>` to manage your stowed and flying spirits and nearby machines. For example, name a sword `青锋` and send `!青锋 悬停`. You can also send `!全队 回背`.
- Look at an awakened furnace you own and run `/psychic block name 一号炉` to name it. The name is saved on that block entity. Address it by name with `!一号炉 状态`.
- Call companions by their in-game item or block names. `!熔炉 烧 8 个粗铁` gives each matching furnace within reach its own order for eight raw iron. Use a unique custom name or look at a furnace and use `!这台` to address one.
- Add or remove a nickname with `/psychic block alias add 铁炉` or `/psychic block alias remove 铁炉` while looking at the machine. Use `/psychic alias add <name>` and `/psychic alias remove <name>` for the selected spirit. An alias works in chat and in `/psychic select`. Replies display the primary name.
- Put fuel in an idle awakened furnace and look at it. Send `!这台 烧 8 个粗铁` or `!this smelt 8 minecraft:raw_iron`. Materials fly in from nearby containers. The furnace uses your main inventory for any shortfall and leaves the output in its own slot. Use `!这台 取消` to cancel an incoming load or stop tracking a running order.
- Ask a sword, pickaxe, or axe to fetch materials with `!青锋 取 8 个粗铁` or `!fetch 8 minecraft:raw_iron`. It visits nearby containers and delivers the materials to your inventory.

Use `!悬停` to summon the selected companion, `!自由飞行` to let it wander nearby, and `!回背` to recall it. Companions fly in an arc between the player's back and the air, holding their original items throughout. Awakened items stow themselves when put away. Up to four companions can be mounted or flying. With an empty main hand, use `/psychic equip` to take the selected companion off your back. Select a pickaxe companion, aim at a block in reach, and use `!采掘` to send it to the block. Sword assistance flies to a nearby hostile mob after the player's melee hit.

When a spirit sword gets the killing blow on a mob, it carries the loot back. Its storage holds up to nine stacks by default. Excess drops stay at the kill site, and stored loot waits for space in your inventory.

## Tool and block abilities

Use `!this` or `!这台` while looking at an awakened block to address it individually.

| Companion | What to ask it to do |
| --- | --- |
| Axe, hoe, shovel, shears | Aim at a block or animal within reach, then use `!strip log`, `!till`, `!make path`, `!trim`, or `!shear` with the matching companion selected. |
| Chest, trapped chest, barrel, shulker box, hopper, shelf | Use `!this inventory` to check occupied slots, `!this inventory minecraft:iron_ingot` to count ingots, or `!this give me 4 minecraft:iron_ingot` and `!this store 4 minecraft:iron_ingot` to move an exact amount. |
| Dispenser, dropper, crafter | Fill the machine and use `!this pulse` to activate it once. These blocks also accept the inventory commands. |
| Jukebox | Insert a record and use `!this play record`, `!this now playing`, `!this stop playback`, or `!this eject record`. |
| Lectern, ender chest, enchanting table, beacon, daylight detector | Use `!this press` to perform the normal empty-hand interaction. |

Use `!this read redstone` to query the incoming signal from any awakened block in this table.

[Extension guide](docs/extensions.md) · [Design](research/DESIGN.md)
