
## from script
- **module/impl/visual/FirstPersonAnimations.java**: 1.8 ItemRenderer called the Lua block animation in the Block Anim `default:` branch
  (1.8 net/minecraft/client/renderer/ItemRenderer.java 584-589). Please make `FirstPersonAnimations implements wtf.moonlight.script.ScriptModes.BlockAnimHost`
  (methods `public void transformFirstPersonItem(float equip, float swing)` and `public void doBlockTransformations()`, both already exist, just make them public)
  and change the `default:` branch (~line 297) to
  `if (!wtf.moonlight.script.ScriptModes.blockAnim(this, T.pose, equipProgress, swingProgress, partialTicks)) { this.renderNightXBlock(...); }`.
  The script applies its transforms on `T.pose`; on script error the pose is restored and false is returned.
- **module/impl/visual/Animations.java**: `type` ListValue must stay public (ScriptModes adds script modes to it via ListValue.setModes, requested from gui).
