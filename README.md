# Psychic

[简体中文](README.zh-CN.md)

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

## Awaken and command a spirit

Only the owner can name, select, or command a spirit. An awakened block retains its owner when dropped and placed again. Datapacks can define how players awaken items and blocks through Saturn actions.

- Operators can hold one supported item in their main hand and run `/psychic awaken`, or look at a supported block entity and run `/psychic awaken block`. The command awakens it immediately and assigns the operator as its owner.
- Use `/psychic list`, `/psychic select <number or name>` and `/psychic name <name>` to manage your stowed and flying spirits and nearby machines. Name a sword `Blade` and send `!Blade hover`. Use `!team back` to recall your companions.
- Look at an awakened furnace you own and name it with `/psychic block name Forge`. Address it by name with `!Forge status`.
- Call companions by their in-game item or block names. `!Furnace smelt 8 minecraft:raw_iron` gives each matching furnace within reach its own order for eight raw iron. Use a unique custom name or look at a furnace and use `!this` to address one.
- Add or remove an alias with `/psychic block alias add Smelter` or `/psychic block alias remove Smelter` while looking at the machine. Use `/psychic alias add <name>` and `/psychic alias remove <name>` for the selected spirit. An alias works in chat and in `/psychic select`. Replies display the primary name.
- Look at an idle awakened furnace and send `!this smelt 8 minecraft:raw_iron`. The furnace looks for ingredients and fuel in nearby containers and can use your main inventory for missing ingredients. The output stays in the furnace. Use `!this cancel` to cancel an incoming load or stop tracking a running order.
- Ask a sword, pickaxe, or axe to fetch materials with `!Blade fetch 8 minecraft:raw_iron` or `!fetch 8 minecraft:raw_iron` for the selected companion. It visits nearby containers and delivers the materials to your inventory.

Use `!hover` to summon the selected companion, `!fly` to let it wander nearby, and `!back` to recall it. Companions fly in an arc between the player's back and the air, holding their original items throughout. Awakened items stow themselves when put away. Up to four companions can be mounted or flying. With an empty main hand, use `/psychic equip` to take the selected companion off your back.

Select a pickaxe companion, aim at a block in reach, and use `!mine` to send it to the block. A sword can assist when you hit a nearby hostile mob in melee. When a spirit sword gets the killing blow on a mob, it carries the loot back. Its storage holds up to nine stacks by default. Excess drops stay at the kill site, and stored loot waits for space in your inventory.

## Tool and block abilities

Use `!this` while looking at an awakened block to address it individually.

| Companion | What to ask it to do |
| --- | --- |
| Axe, hoe, shovel, shears | Aim at a block or animal within reach, then use `!strip log`, `!till`, `!make path`, `!trim`, or `!shear` with the matching companion selected. |
| Chest, trapped chest, barrel, shulker box, hopper, shelf | Use `!this inventory` to check occupied slots, `!this inventory minecraft:iron_ingot` to count ingots, or `!this give me 4 minecraft:iron_ingot` and `!this store 4 minecraft:iron_ingot` to move an exact amount. |
| Dispenser, dropper, crafter | Fill the machine and use `!this pulse` to activate it once. These blocks also accept the inventory commands. |
| Jukebox | Insert a record and use `!this play record`, `!this now playing`, `!this stop playback`, or `!this eject record`. |
| Lectern, ender chest, enchanting table, beacon, daylight detector | Use `!this press` to perform the normal empty-hand interaction. |

Use `!this read redstone` to query the incoming signal from any awakened block in this table.

[Documentation](https://docs.iafenvoy.com/en/docs/mod/psychic/) · [Extension guide](https://docs.iafenvoy.com/en/docs/mod/psychic/extensions)
