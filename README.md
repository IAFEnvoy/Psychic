# Psychic

Psychic brings weapons, tools and machines to life. Awaken several companions, give each a name, and send private orders through ordinary chat.

## Install and build

- Minecraft 26.1.2 and NeoForge 26.1.2.129
- Saturn 1.4-beta.1 on the client and server
- KubeJS 26.1.2-8.0.8 for optional server scripts

Install the Psychic and Saturn JARs in `mods/` on both the client and server. The Psychic JAR includes Assistant Core 1.0-beta.1 through NeoForge Jar-in-Jar.

To build from source, clone with `--recurse-submodules` or run `git submodule update --init --recursive` in an existing checkout. Build with Java 25 and `./gradlew build`. The bundled Psychic JAR is in `build/libs/`.

## Development test mod

Run `./gradlew runTestClient` or `./gradlew runTestServer` to load `psychic_test` alongside Psychic in a dedicated run directory. Use `./gradlew testModJar` to build the test mod for another NeoForge instance. [Test data and scenarios](src/test-mod/README.md)

## Awaken a spirit

The player who awakens an item or a block becomes its owner. Only the owner can name, select, or command the spirit, including through chat and furnace rules. A spirit created without an owner accepts no commands. A furnace retains its owner when dropped and placed again.

- Defeat a hostile mob with a sword or mine a tagged ore with a suitable pickaxe. Hold the item and sneak-right-click in the air, or run `/psychic awaken`. Axes can be awakened immediately as pickup companions.
- Place a furnace yourself and let it finish one smelt. Look at it and sneak-right-click with an empty main hand, or run `/psychic awaken block`.
- Use `/psychic list`, `/psychic select <number or name>` and `/psychic name <name>` to manage your stowed and flying spirits and nearby machines. For example, name a sword `青锋` and send `!青锋 悬停`. You can also send `!全队 回背`.
- Look at an awakened furnace you own and run `/psychic block name 一号炉` to name it. The name is saved on that block entity. Address it by name with `!一号炉 状态`.
- Call companions by their in-game item or block names. `!熔炉 烧 8 个粗铁` gives each matching furnace within reach its own order for eight raw iron. Use a unique custom name or look at a furnace and use `!这台` to address one.
- Add or remove a nickname with `/psychic block alias add 铁炉` or `/psychic block alias remove 铁炉` while looking at the machine. Use `/psychic alias add <name>` and `/psychic alias remove <name>` for the selected spirit. An alias works in chat and in `/psychic select`. Replies display the primary name.
- Put fuel in an idle awakened furnace and look at it. Send `!这台 烧 8 个粗铁` or `!this smelt 8 minecraft:raw_iron`. Materials fly in from nearby containers. The furnace uses your main inventory for any shortfall and leaves the output in its own slot. Use `!这台 取消` to cancel an incoming load or stop tracking a running order.
- Ask a sword, pickaxe, or axe to fetch materials with `!青锋 取 8 个粗铁` or `!fetch 8 minecraft:raw_iron`. It visits nearby containers and delivers the materials to your inventory.

Use `!悬停` to summon the selected companion, `!自由飞行` to let it wander nearby, and `!回背` to recall it. The companion holds the original item while flying and can return it to its original slot or another free inventory slot. Up to four companions can fly at once. Select a pickaxe companion, aim at a block in reach, and use `!采掘` to send it to the block. Sword assistance flies to a nearby hostile mob after the player's melee hit.

When a spirit sword gets the killing blow on a mob, it carries the loot back. Its storage holds up to nine stacks by default. Excess drops stay at the kill site, and stored loot waits for space in your inventory.

[Extension guide](docs/extensions.md) · [Design](research/DESIGN.md)
