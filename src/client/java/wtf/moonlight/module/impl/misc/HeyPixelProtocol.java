package wtf.moonlight.module.impl.misc;

import com.cubk.EventTarget;
import wtf.moonlight.Client;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.StringValue;
import wtf.moonlight.protocol.heypixel.HeyPixelId1Wiring;
import wtf.moonlight.protocol.heypixel.HeyPixelProtocolRuntime;

/** HeyPixel 服务器协议的发送与观察层，挂在 NextGen 的模块生命周期上。 */
@ModuleInfo(name = "HeyPixelProtocol", category = Categor.Misc)
public final class HeyPixelProtocol extends Module {
    public final StringValue hosts = new StringValue("Hosts", "pc.bjdmc.net,*.bjdmc.net", this);
    public final BoolValue observeOnly = new BoolValue("Observe Only", false, this);
    public final BoolValue allowLiveSend = new BoolValue("Allow Live Send", true, this);
    private final HeyPixelProtocolRuntime runtime = new HeyPixelProtocolRuntime(mc,
        mc.gameDirectory.toPath().resolve(Client.DATA_DIR).resolve("protocol"));

    @Override
    public void onEnable() {
        HeyPixelId1Wiring.configure(runtime);
        updateSettings();
        runtime.start();
    }

    @Override
    public void onDisable() {
        runtime.stop();
        setTag("");
    }

    @EventTarget
    public void onTick(TickEvent event) {
        updateSettings();
        runtime.tick();
        setTag(runtime.status());
    }

    @EventTarget
    public void onWorld(WorldEvent event) {
        runtime.resetSession();
    }

    public HeyPixelProtocolRuntime getRuntime() {
        return runtime;
    }

    private void updateSettings() {
        runtime.configure(hosts.getValue(), Debug.on(Debug.Channel.HEYPIXEL), observeOnly.get(), allowLiveSend.get());
    }
}
