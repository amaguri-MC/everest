# API_CHECK（rescue が使う 26.2 / Fabric API の裏取り）

`/home/claude/apidump`（javap 出力）で宣言を確認した。

- ServerLivingEntityEvents#ALLOW_DEATH / ALLOW_DAMAGE
- UseItemCallback / UseBlockCallback / UseEntityCallback / AttackBlockCallback / AttackEntityCallback / PlayerBlockBreakEvents#BEFORE
- Event#addPhaseOrdering(Identifier, Identifier) / register(Identifier, T) / DEFAULT_PHASE
- AttachmentRegistry#create、persistent / syncWith、AttachmentSyncPredicate#all、AttachmentTarget#removeAttached
- Player#updatePlayerPose / isImmobile（mixin 先）、ServerPlayer#tickRegeneration（mixin 先）、FoodData#tick(ServerPlayer)（mixin 先）
- FoodData#getFoodLevel / setFoodLevel / setSaturation / addExhaustion / getSaturationLevel
- Entity#setPose / stopRiding / resetFallDistance / invulnerableTime、LivingEntity#stopUsingItem / setHealth / getMaxHealth
- ServerPlayer#closeContainer / sendSystemMessage(Component, boolean) / connection
- DamageSource#is(TagKey)、DamageTypeTags#BYPASSES_INVULNERABILITY、DamageSources#fall / genericKill
- Item.Properties#setId / stacksTo

## ビルドで確認が必要
- Player#containerMenu / inventoryMenu、SoundEvents#PLAYER_LEVELUP / WOOL_PLACE、BackpackBlock / TentPartBlock の参照
- mixin の適用（fabric.mod.json に everest_rescue.mixins.json を足すこと）
