# Psychic

Psychic turns tools, weapons, and machines into companions. Give them names and put a `!` before your orders in
Minecraft chat to send them to work or call them back to you.

## Features

- **Flying companions.** Awakened tools can hover beside you, fly freely nearby, or ride on your back.
- **Combat and tool work.** Swords can fight alongside you and bring back drops from mobs they kill. Pickaxes can mine
  blocks, and tools can fetch materials from nearby containers.
- **Workshop automation.** Furnaces can collect ingredients and fuel, smelt incoming materials, and return the output
  to the source container. Containers can hand over supplies, some blocks can report redstone signals, and bells can
  ring on command.
- **Mana and progression.** Flight and tasks can spend mana, which recovers over time. Some tasks award experience,
  and leveling up increases mana capacity and recovery.
- **Data Driven.** Everything can be configured via datapack, with various [built-in behaviors](https://docs.iafenvoy.com/docs/mod/psychic/behaviors).

## Quick Start

### Awaken your first companion

1. Hold a sword in your main hand and run `/psychic awaken`. The command requires cheats in single-player or operator
   permissions on a server. The player who awakens the sword becomes its owner and can give it orders.
2. Run `/psychic name Blade` to name your sword. Press **Q** while holding it to make it hover beside you. You can also
   type `!Blade hover` in chat.
3. Type `!Blade back` to call it back to your back. Once it has landed, empty your main hand and run `/psychic equip`
   to pick the sword up again.

### Give a furnace an order

1. Look at a furnace within reach and run `/psychic awaken block`.
2. Put at least eight raw iron and some coal in an ordinary barrel next to the furnace.
3. Look at the furnace again and type `!this smelt 8 minecraft:raw_iron` in chat. It collects the raw iron and fuel, then
   leaves the ingots in its output slot.

To keep smelting future batches, look at the furnace and send `!this watch smelt minecraft:barrel minecraft:raw_iron`.
It checks nearby barrels for raw iron and puts the ingots back in the source barrel.

Use `/psychic list` to see your companions and `/psychic select <number or name>` to switch between them.

[Player guide](https://docs.iafenvoy.com/docs/mod/psychic/play)

## Developer Guide

- **Data packs** define which items and block entities can awaken, bind task modules, and configure mana and growth.
  Modpacks can set up survival awakening rules with Saturn actions and conditions.
- **Resource packs** configure item models and their poses while hovering, flying, or riding on a player's back.
- **Java and KubeJS** let you add custom actions, including tasks that run over multiple ticks.

[Extension guide and examples](https://docs.iafenvoy.com/docs/mod/psychic/extensions)

## Notes & FAQ

- **Why is my companion ignoring me?** Only its owner can give it orders. In chat, use `!` followed by its name and the
  order. To command an awakened block you own, look at it within reach and use `!this` followed by the order.
- **Why did my tool drop when I pressed Q?** Launching on drop is enabled by default and can be turned off by the server.
  Up to four companions can be flying or riding on your back at once. A tool that cannot take off drops normally.
- **Why can't the furnace find materials or fuel?** Put them in a loaded, ordinary container within eight blocks of the
  furnace with the default settings. Awakened containers supply items only when ordered to give them out.
- **Do I need an AI API key?** Built-in orders work offline. Free chat and AI fallback use a server-configured model,
  which requires an API key by default. [Chat and AI settings](https://docs.iafenvoy.com/docs/mod/psychic/chat)
