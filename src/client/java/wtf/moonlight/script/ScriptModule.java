package wtf.moonlight.script;

import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;

/**
 * Lua 脚本注册的模块。和内置模块一样出现在 ClickGUI / ArrayList / 按键绑定 / .命令里。
 * 事件不经 EventManager 注册（同一个类的多个实例会互相覆盖），由 ScriptManager 统一分发给开着的模块。
 */
public final class ScriptModule extends Module {
   final Script script;
   final LuaTable handle;
   final ScriptListeners listeners = new ScriptListeners();
   final String description;
   /** 没有保存过的状态时，加载后是否默认开启（script.module{enabled=true}）。 */
   boolean defaultEnabled;

   ScriptModule(Script script, String name, Categor category, int key, String description, LuaTable handle) {
      super(name, category, key);
      this.script = script;
      this.handle = handle;
      this.description = description;
   }

   public Script getScript() {
      return this.script;
   }

   public String getDescription() {
      return this.description;
   }

   @Override
   public void onEnable() {
      this.script.fireModule(this, "enable", LuaValue.NONE);
      RavenRuntime.moduleToggled(this, true);
   }

   @Override
   public void onDisable() {
      this.script.fireModule(this, "disable", LuaValue.NONE);
      RavenRuntime.moduleToggled(this, false);
   }
}
