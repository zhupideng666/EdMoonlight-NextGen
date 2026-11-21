p = 'src/client/java/wtf/moonlight/script/ScriptEvents.java'
s = open(p, encoding='utf-8').read()
pairs = [
 ('new Object[]{screen == null ? null : (screen), old == null ? null : (old)));', 'new Object[]{screen, old});'),
 ('new Object[]{(old), false));', 'new Object[]{old, false});'),
 ('new Object[]{(screen), true));', 'new Object[]{screen, true});'),
 ('new Object[]{(e.getTargetEntity()), (e)))) {', 'new Object[]{e.getTargetEntity(), e})) {'),
 ('new Object[]{RavenRuntime.wrap(e.getTargetEntity()), RavenRuntime.wrap(mc.player)))) {', 'new Object[]{RavenRuntime.wrap(e.getTargetEntity()), RavenRuntime.wrap(mc.player)})) {'),
 ('new Object[]{(e.getEntity()), (e)))) {', 'new Object[]{e.getEntity(), e})) {'),
 ('new Object[]{(e.newWorld()), (e.oldWorld())));', 'new Object[]{e.newWorld(), e.oldWorld()});'),
 ('new Object[]{(e.getPacket()), (e)))) {', 'new Object[]{e.getPacket(), e})) {'),
 ('new Object[]{(e.getMessage()), (e)))) {', 'new Object[]{e.getMessage(), e})) {'),
 ('new Object[]{(key), (e)))) {', 'new Object[]{key, e})) {'),
 ('new Object[]{(String.valueOf(c)), (key)))) {', 'new Object[]{String.valueOf(c), key})) {'),
 ('new Object[]{(button), (down)));', 'new Object[]{button, down});'),
 ('s.invoke("hud " + h.name, fn, new Object[]{{h.handle, (h.width()), (h.height()), (e.partialTicks())}), Script.FRAME_BUDGET);',
  's.invoke("hud " + h.name, fn, h.handle, new Object[]{h.width(), h.height(), e.partialTicks()}, Script.FRAME_BUDGET);'),
 ('s.dispatch("render3D", (e.partialTicks()));', 's.dispatch("render3D", e.partialTicks());'),
 ('s.dispatch("shader2D", (blur ? "blur" : "shadow"));', 's.dispatch("shader2D", blur ? "blur" : "shadow");'),
 ('keep &= s.dispatch(name, a);', 'keep &= s.dispatch(name, a);'),
 ('LuaValue fn = h.drawFn();\n      if (!fn.isfunction()) {', 'Object fn = h.drawFn();\n      if (!Js.isFn(fn)) {'),
]
for a, b in pairs:
    if a not in s:
        raise SystemExit('missing ' + a[:70])
    s = s.replace(a, b)
open(p, 'w', encoding='utf-8').write(s)
