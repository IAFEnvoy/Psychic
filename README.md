# Psychic

Psychic is a mod that turns tools, weapons, and machines into companions. Players can name companions and give
them orders through chat.

## Features

- **Flight and controls.** Carried companions can hover nearby, fly freely, or return to the owner's back. Common
  commands are available from the companion wheel.
- **Tool work.** Pickaxes mine blocks, and carried companions can fetch supplies from nearby containers.
- **Block companions.** Furnaces fetch ingredients and fuel. When set to smelt automatically, they return the output to
  the source container. Awakened containers can hand over supplies, and bells can ring on command.
- **Combat.** Spirit swords can attack alongside their owner, intercept a fatal hit when eligible, and carry back drops
  from mobs they kill.
- **Progression and achievements.** Some tasks award experience. Higher levels increase mana capacity and recovery and
  unlock certain tasks. Individual companions track their own achievements.
- **Transfer and recovery.** A spirit can move to a compatible new tool with its name, experience, and achievements. If
  an eligible tool breaks, a Spirit Fragment can be used to recover it.
- **Team coordination (experimental).** A team order can be assigned to one companion. Eligible mining and fetching
  orders can be reassigned once if the first attempt fails before any work is committed.

## Quick start

### Awaken your first companion

1. Put one sword in the left anvil slot and a Nether Star in the right slot. Taking the result costs one Nether Star
   and one experience level and makes you the companion's owner. Anvil awakening is enabled by default and can be
   turned off by the server. Operators can also hold a sword and run `/psychic awaken`.
2. Run `/psychic name Blade` to name it. Press **Q** while holding it or send `!Blade hover` to make it hover nearby.
3. Press **G** to open its companion wheel. To take the sword back in hand, send `!Blade back`, wait for it to land on
   your back, then run `/psychic equip` with an empty main hand.

Use `/psychic list` to see your companions and `/psychic select <number or name>` to select one. Run
`/psychic achievements` to view its achievements and hover over a title to see how to earn it.

### Put a furnace to work

Look at a furnace within reach and run `/psychic awaken block`. Put eight raw iron and some coal in a nearby ordinary
barrel. Look at the furnace again and send `!this smelt 8 minecraft:raw_iron` to have it gather the materials. Pick up
the ingots from the output slot.

To smelt future batches automatically, look at the furnace and send
`!this watch smelt minecraft:barrel minecraft:raw_iron`. It checks nearby barrels and returns the ingots to the barrel
it took the raw iron from.

## Customize your game with packs

- **Awakening.** Data packs can add compatible tools and blocks as companions. Modpacks can use Saturn to define their
  own way to awaken companions in survival.
- **Tasks and controls.** Data packs can assign existing tasks to more companions and change chat phrases, wheel
  entries, and required levels.
- **Progression.** Data packs can adjust mana costs, recovery, and experience requirements and add achievements with
  custom unlock dialogue.
- **Appearance.** Resource packs can change a companion's item model and its poses while hovering, flying, or riding on
  its owner's back.

## Common questions

- **Why does my companion ignore an order?** Only its owner can give orders. Include its name after `!`, as in
  `!Blade hover`. For your own awakened block, look at it within reach and use `!this`.
- **Why did the tool drop when I pressed Q?** Launching on drop is enabled by default and can be turned off by the
  server. Up to four companions can be deployed at once, counting those already on your back. A tool that cannot take
  off drops normally.
- **Why can't the furnace find supplies?** By default it looks in loaded containers within eight blocks. Use an ordinary
  container for the ingredients and fuel. An awakened container hands out items when its owner asks.
- **Do I need AI to give orders?** Built-in orders work offline. Free chat and AI interpretation of unfamiliar orders
  use a model configured by the server.

## Related links

[Documentation](https://docs.iafenvoy.com/docs/mod/psychic) · [Player guide](https://docs.iafenvoy.com/docs/mod/psychic/play) · [Companion orders](https://docs.iafenvoy.com/docs/mod/psychic/behaviors) · [Extension guide](https://docs.iafenvoy.com/docs/mod/psychic/extensions) · [Chat guide](https://docs.iafenvoy.com/docs/mod/psychic/chat)
