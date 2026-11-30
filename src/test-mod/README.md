# Psychic Test Mod

The `psychic_test` mod loads the fixtures in `resources/data/psychic_test`. The regular client, server and data generation runs use the base Psychic data. The test client, test server and GameTest server load both mods.

- **Growth.** As an operator, look at a furnace and run `/psychic awaken block`. The new spirit uses `psychic_test:fast`, which starts with 40 mana, recovers 1 mana per second and requires 2 XP for level 2. The test definition applies to newly awakened furnaces.
- **Module bindings.** A binding gives zombies the default status module.
- **Routing and quantities.** The Chinese lexicon adds `熔试` and `还余几刻`. The Chinese material dictionary adds `试验份` for eight items. The language-neutral dictionary maps `crate` to two items and intentionally makes `shared ore` ambiguous.
- **KubeJS Tasks.** Install KubeJS in the test instance and copy `kubejs/server_scripts/psychic_smoke.js` into its `kubejs/server_scripts` directory. Use `/psychic awaken block` on a blast furnace, then run `!this probe` or `!this bounded`. Its bound module sets different mana costs and starting thresholds for these Tasks. The same spirit has an event Task bound to `psychic_test:probe_event` for testing custom triggers.
