PsychicEvents.task('psychic_test:probe', event => {
  event.blockEntity.setItem(0, Item.of('minecraft:raw_iron', event.tick))
  if (event.tick === 3) event.success()
})

PsychicEvents.task('psychic_test:bounded', event => {
  event.blockEntity.setItem(0, Item.of('minecraft:raw_iron', event.tick))
})

PsychicEvents.task('psychic_test:event_probe', event => {
  event.blockEntity.setItem(1, Item.of('minecraft:stick'))
  event.success()
})
