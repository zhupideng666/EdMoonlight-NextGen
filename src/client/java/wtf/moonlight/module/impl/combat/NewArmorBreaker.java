package wtf.moonlight.module.impl.combat;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.player.InventoryUtil;
import net.minecraft.world.InteractionHand;

import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.cubk.EventTarget;
import wtf.moonlight.Client;
import java.util.concurrent.ConcurrentLinkedQueue;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.misc.Debug;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.packet.TimedPacket;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;

@ModuleInfo(
   name = "ArmorBreaker",
   category = Categor.Combat
)
public class NewArmorBreaker extends Module {
  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
  /** 与 AutoPotion 的 Switch Mode 一致：Switch 交换物品后手部渲染跟着变；
  * Spoof 时交换逻辑照常（服务端需要真实手持），但第一人称手部始终渲染背包里最好的剑。 */
   private final ListValue switchMode = new ListValue("Switch Mode", new String[]{"Switch", "Spoof"}, "Switch", this);
   private final BoolValue keepEqualScoreWeapons = new BoolValue("Keep Equal Score Weapons", false, this);
   private final BoolValue noGapple = new BoolValue("No Auto Gapple", true, this);
   private final BoolValue onlySwordWhenGapple = new BoolValue("Only Sword When Gapple", false, this, this.noGapple::get);
   private final BoolValue forceBlock = new BoolValue("Switch Force Block", false, this);

  // ---- Targeting ----
   private final LabelValue groupTargeting = this.group("Targeting");
   private final BoolValue includeAxe = new BoolValue("Include Axe", false, this);
   private final BoolValue onlyDiamondAxe = new BoolValue("Only Diamond Axe", false, this, this.includeAxe::get);
   private final BoolValue blinkSwitchAxe = new BoolValue("Blink Switch Axe", false, this, this.includeAxe::get);
   private final SliderValue minSharpness = new SliderValue("Min Sharpness", 5.0F, 0.0F, 10.0F, this, this.includeAxe::get);
  /** 连续手持（梯子里的）斧头超过 N tick 就换回梯子里最低级的剑（0 = 不限制）。斧头不能格挡；
  * 与 KillAura AutoBlock 开关无关，不在攻击中也生效。超时换回后，下次真实攻击前 Pre Switch 不会再预换斧头。 */
   private final SliderValue maxAxeHoldTicks = new SliderValue("Max Axe Hold Ticks", 0.0F, 0.0F, 20.0F, 1.0F, this);

  // ---- Timing ----
   private final LabelValue groupTiming = this.group("Timing");
  /** Smart Rung（Classic / Lag Guard 路径）：不按序号盲升，而是预测服务端本次 C02 的结算值
  * （上一个 C03 时手持的 attr × 暴击 + 当前手持锋利，见 ArmorBreakerServerModel），每击挑"刚好高过本周期上一击"的那把；
  * 没有能被接受的就不换（停在低 attr 武器上，为下一周期首击后的补差额留余量），不再白发 C0E。
  * 同材质、无暴击时与旧逻辑发包完全一致。 */
   private final BoolValue smartRung = new BoolValue("Smart Rung", true, this);
  /** 轨道 B（默认关）：在 MotionEvent PRE（C03 之前）换下一把，让服务端 attackDamage 属性在下次 C02 前刷新；
  * 梯子改按服务端实际伤害排序（剑斧混排），新周期判定只看本端攻击时序，不受 ping 影响。不支持 Blink Switch Axe。 */
   private final BoolValue preSwitch = new BoolValue("Pre Switch", false, this);
  /** 周期判定方式（Pre Switch 勾选时强制走 Pre Switch）：
  * Classic = 旧逻辑，只看客户端 hurtTime（低 ping 最好）；
  * Lag Guard = 本端首击后 LAG_GUARD_TICKS 内不信滞后的 hurtTime、满 10 tick 必开新周期（中 ping）；
  * Auto = 按 ping 选：<100ms Classic，100–200ms Lag Guard，>=200ms Pre Switch（带滞回）。依据 bench/ArmorBreakerSim HYB。 */
   private final ListValue timingMode = new ListValue("Timing Mode", new String[]{"Classic", "Lag Guard", "Auto"}, "Auto", this, () -> !this.preSwitch.get());
  /** 轨道 B（默认 0 = 不限制）：只保留评分最高的 N 把；梯子比一个免疫周期内的攻击次数长时，最强武器永远轮不到。 */
   private final SliderValue maxLadderSize = new SliderValue("Max Ladder Size", 0.0F, 0.0F, 9.0F, 1.0F, this);
  /** Max Ladder Size = 0 时，按实测攻击间隔把梯子限制为一个免疫窗口（10 tick）能打出的次数 ceil(10/gap)：
  * 多出来的低级武器永远轮不到高级，只会拉低首击伤害。 */
   private final BoolValue autoLadderSize = new BoolValue("Auto Ladder Size", true, this, () -> this.maxLadderSize.getValue() <= 0.0F);
   private final SliderValue earlySwitchTick = new SliderValue("Early Switch Tick", 1.0F, 0.0F, 9.0F, 1.0F, this, () -> !this.includeAxe.get() || this.smartRung.get());

  // ---- Checks ----
   private final LabelValue groupChecks = this.group("Checks");
  /** Burst（Vanilla / 无反作弊专用，默认关；GrimAC 会把同 tick 多击取消，实测只生效约 6%）：每个免疫周期在同一 tick 内
  * 按升序打完所有 (attr 源, 锋利源, 暴击/不暴击) 组合，暴击用原地 C04 伪造下落，见 ArmorBreakerBurst。
  * 开启时接管 Classic / Lag Guard / Pre Switch / Tick Hit 路径，开启时聊天栏提示。 */
   private final BoolValue burst = new BoolValue("Burst", false, this);
  /** Tick Hit（HvH，默认关；参考 Surge ArmorBreak2）：每 tick 至多一个 C02。KillAura 本 tick 没打时，
  * 若梯子里有"结算值 &gt; 本周期上一击"的武器，就自己补一击（C0E 换手 → C0A → C02，都在本 tick C03 之前）。
  * 一个免疫窗口最多 10 次追击（原来受 APS 限制约 4–5 次），CPS 会到 20。Burst 开着时 Burst 优先。 */
   private final BoolValue tickHit = new BoolValue("Tick Hit", false, this);
  /** Tick Hit Planner（默认开）：用 ArmorBreakerPlanner 对之后 20 tick 做 DP 选打哪把、下一 tick 的 attr 源，
  * 并且打完同 tick（C03 前）也换 attr 源。旧贪心打过的 tick 下一击 attr 被锁在打的那把上，常一步跳到梯子顶。
  * bench/PlannerSim：用户背包 +23%~+80%，其余不低于旧逻辑；每 tick 最多 2 个 C0E（旧 1 个）。关掉 = 旧贪心。 */
   private final BoolValue tickPlanner = new BoolValue("Tick Hit Planner", true, this, this.tickHit::get);
  /** Server Hit Gap：服务端两次被接受的击之间至少隔几个客户端 tick。1 = 原版（20 TPS）；
  * 2 = 每 2 tick 才结算一击的服（10-22 trace：mc.weipuyun.fun 被接受的击间隔几乎全是偶数 tick），规划器改为隔 tick 打、
  * 中间 tick 只预备，KillAura 落在不结算 tick 的击换最小值的那把。bench/PlannerSim：这种服 +19%~+47%；原版服设 2 会掉一半。 */
   private final SliderValue serverHitGap = new SliderValue("Server Hit Gap", 1.0F, 1.0F, 3.0F, 1.0F, this, () -> this.tickHit.get() && this.tickPlanner.get());
  /** Edge Risk（%）：周期最后一 tick 的击被服务端当成新周期首击的概率（目标免疫按它自己的 C03 递减，包到达抖动 → 窗口有时 9 tick）。
  * 10-26 trace：最后一 tick 打梯子顶的周期，下一周期回执数只有其他周期的一半。规划器按此概率权衡，最后一 tick 倾向打小值。
  * bench/JitterSim：15% 无抖动时 -0.1%~+1.6%，有抖动 +3%~+14%；30% 稳定服会掉 5%。0 = 旧模型。 */
   private final SliderValue edgeRisk = new SliderValue("Edge Risk", 15.0F, 0.0F, 50.0F, 5.0F, this, () -> this.tickHit.get() && this.tickPlanner.get());
  /** Crit Forecast：按竖直物理推整段跳跃轨迹，告诉规划器之后每个 tick 会不会暴击（原来只知道下一 tick、再粗估 3 tick）。
  * 连跳 / Speed 时周期能对准"先地面 5/6/7/8 再下落 9/10.5/12"。bench/CritAlignSim：连跳 +3%~+10%；站地上不影响。 */
   private final BoolValue critForecast = new BoolValue("Crit Forecast", true, this, () -> this.tickHit.get() && this.tickPlanner.get());
  /** Align Crits：新周期首击可以不打（取消 KillAura 这一击），推迟到能让下落段落在周期后半的 tick 再开周期。
  * CPS 会少 0–3/s。bench/CritAlignSim（Crit Forecast 开之上再加）：连跳 +0%~+16%（锋利种类多的背包最多），站地上不变。 */
   private final BoolValue alignCrits = new BoolValue("Align Crits", true, this, () -> this.tickHit.get() && this.tickPlanner.get() && this.critForecast.get());
  /** Knockback Forecast：对打时对手每 10–12 tick 的首击把我们打飞一次（S12 直接覆盖 motionY），以前预报要等它到了才改，
  * 地上被打飞那段"先上升不暴击、再下落暴击"整段错位。按上次挨打 + 上次间隔提前代入（见 ArmorBreakerServerModel.trackKnockback）。
  * Debug 的 crit check 行带 kb=猜中/挨打次数。 */
   private final BoolValue knockbackForecast = new BoolValue("Knockback Forecast", true, this, () -> this.tickHit.get() && this.tickPlanner.get() && this.critForecast.get());
  /**
  * 追击（免疫期内的差额击）不带疾跑击退：1.8 服务端 attackTargetEntityWithCurrentItem 只要 attackEntityFrom 返回 true
  * （追击被接受也算）且攻击者在疾跑，就给目标 +0.5 水平击退（MoreKB Grim 每击都重开疾跑 → 每一级都推一次）。
  * 一个周期 5–8 级追击 ≈ 首击的 3–4 倍击退，几 tick 就把对手推出 3 格、后面的级全打不到。原版追击本身没有基础击退
  * （knockBack 只在新周期首击调用），所以追击前发 STOP_SPRINTING、本 tick C03 前发回 START_SPRINTING：
  * 追击零击退，首击照常，移动/格挡/C03 时的疾跑状态都不变（与 MoreKB Grim 同样是一对 STOP/START）。
  */
   private final BoolValue climbNoKb = new BoolValue("No Climb Knockback", true, this, this.tickHit::get);
  /** Burst / Tick Hit 周期长度（tick）：服务端免疫 10 tick 后才接受新首击；ping 抖动时首击可能早到 1 tick 被拒，可调到 11。 */
   private final SliderValue burstInterval = new SliderValue("Burst Interval", 10.0F, 10.0F, 13.0F, 1.0F, this, () -> this.burst.get() || this.tickHit.get());

  // ---- Advanced ----
   private final LabelValue groupAdvanced = this.group("Advanced");
  /** Burst 刷新 attr 的包：Position = 原地 C04（跨版本 ViaVersion 推荐）；Flying = 无位置 C03（原生 1.8 连接）。 */
  /** None = 不补发 C03、只换锋利源（不依赖服务端处理补发的 C03）；Auto = 按实测护甲耗损在三者间自动选（ArmorBreakerCalib）。 */
  /** 已停用（Burst 改为 Vanilla 专用，固定 Position + 伪造暴击）；保留设置项以兼容旧配置文件。 */
   private final ListValue burstRefresh = new ListValue("Burst Refresh", new String[]{"Auto", "Position", "Flying", "None"}, "Auto", this, () -> false);
  // 调试输出统一在 Misc > Debug：ArmorBreaker = 本地聊天时序/耐久回显；ArmorBreaker Trace Log = 逐包追踪写盘
  // （EdMoonlight/ab-trace，每局一个文件、超过上限停写、只留最近几个，默认关）。

   private final ArmorBreakerPlanner planner = new ArmorBreakerPlanner();
  /** Trace Log 用：同一状态不带击退的暴击预报。 */
   private final boolean[] traceNoKb = new boolean[64];
  /** 本次 tickHitDecide 决定的是一个预计被接受的追击（非新周期首击）。 */
   private boolean thClimbHit;
  /** 本 tick 为追击发过 STOP_SPRINTING，C03 前要发回 START。 */
   private boolean kbStopped;
  /** KillAura 这一击被 Align Crits 判为"不打"（onAttack 取消事件）。 */
   private boolean planSkip;
  /** AutoGapple ArmorBreaker Attr Refresh：本免疫周期已用的 attr 刷新次数、记的是哪个周期（thFreshTick）。 */
   private int refreshUsed;
   private int refreshCycle = Integer.MIN_VALUE;
  /** 上一个（预计）被服务端接受的击所在 tick（Server Hit Gap 用）。 */
   private int thAcceptTick = -1000;
  /** 上一 tick Burst 是否生效：开启（或带着 Burst 开模块）时提示一次 Vanilla 专用。 */
   private boolean burstWarned;
   private final ArmorBreakerBurst burster = new ArmorBreakerBurst();
   private final ArmorBreakerCalib calib = new ArmorBreakerCalib();
  /** 本周期用的打法（fresh 时由 calib 选，同周期 mid burst 沿用）。 */
   private int burstArm = ArmorBreakerCalib.POSITION;
  /** Debug 验证：Burst 首击时目标护甲总耗损基准与计划值；周期结束时对比实际（S04 回显）。 */
   private int verifyBase = -1;
   private int verifyPlanned;
   private int verifyTick;
  /** Burst：本周期首击是否已收到目标 status 2 确认；未确认超时视为被拒，下次攻击重开。 */
   private boolean burstConfirmed;
   private int lastTargetHurt;
  /** Tick Hit 状态：目标、本周期首击 tick、本周期已被接受的最高结算值、本 tick 是否已打过、首击是否已收到 status 2。 */
   private LivingEntity thTarget;
   private int thFreshTick = -1000;
   private float thLast;
  /** Debug 暴击对账：本端预测"会被接受的暴击"次数 vs 服务端 S0B(animation=4) 回执次数（netty 线程写，volatile）。 */
   private int dbgCritPred;
  /** Debug：settleBlock 补格挡次数（每 2 秒随 crit check 输出）。 */
   private int dbgBlockFix;
   private volatile int dbgCritServer;
   private volatile int dbgCritTargetId = -1;
   private int dbgCritTick;
   private String dbgSelfReason;
  /** 本模块自己补的那一击正在走 attackEntity（AttackEvent 会回调 onAttack，不能再处理一遍）。 */
   private boolean thSelfAttack;
   private boolean thConfirmed;
  /** Tick Hit 每个目标的周期状态（entityId → {freshTick, last, confirmed, 上次使用 tick}），见 thSwitchTarget。 */
   private final java.util.HashMap<Integer, float[]> thSaved = new java.util.HashMap<>();
   private int thLastHurt;
  /** 当前目标最近写出的击 {tick, 结算值}（环形），status 2 对不上本端首击时据此重定周期（thResync）。 */
   private final int[] thHitTicks = new int[16];
   private final float[] thHitVals = new float[16];
   private int thHitIdx;
   private static final int INVENTORY_SLOT = 36;
   private static final int LAG_GUARD_TICKS = 8;
  /** Spoof 覆盖的活动窗口（tick）：攻击触发的换武器、纠正手持斧头会刷新它；
  * 另外与 KillAura 联动——它已锁定目标（马上要开打）时覆盖提前激活。 */
   private static final int SPOOF_KEEP_TICKS = 10;
   private static int hurtTime;
   private static int selectCount;
   private int spoofTicks = 0;
  /** 未被引用的公开静态队列：保留以免破坏外部（反射/二进制）兼容。 */
   public static ConcurrentLinkedQueue<TimedPacket> packets = new ConcurrentLinkedQueue<>();
   private final ArmorBreakerLadder ladder = new ArmorBreakerLadder();
   private final ArmorBreakerLadder protectionLadder = new ArmorBreakerLadder();
   private final ArmorBreakerLadder swordLadder = new ArmorBreakerLadder();
  /** Pre Switch：距上次攻击超过该 tick 数视为脱战，停止预换。 */
   private static final int PRE_IDLE_TICKS = 20;
  /** Pre Switch 状态：本地 tick 计数（每次 MotionEvent PRE +1）、本周期首击 tick、下一击应持梯子第几级。 */
   private int preTick;
   private int preFreshTick;
   private int preRung;
   private int preLastAttackTick;
   private Entity preTarget;
  /** Max Axe Hold Ticks：开始手持梯子斧头的 preTick（-1 = 当前不是梯子斧头）；在 MotionEvent PRE 里检测，
  * 这时同 tick 内 KillAura 的攻击换手已完成、C03 尚未发出，不受 UpdateEvent 监听器先后顺序影响。 */
   private int axeSince = -1;
  /** 超时换回后置锁：禁止任何非攻击路径（Pre Switch 预换）再换斧头，直到下一次真实攻击开启新轮换/脱战。 */
   private boolean axeHoldLock;
  /** 最近一次真实攻击的 preTick 与相邻两次攻击的间隔（Pre Switch 用来判断预换斧头是否来得及用上）。 */
   private int lastAttackTick = -1000;
   private int lastAttackGap = 1000;
  /** Blink 是不是本模块（Blink Switch Axe）开的：超时换回时只同步放行自己开的 Blink。 */
   private boolean ownBlink;
  /** Lag Guard：旧路径本端判定的首击 tick 与目标（换目标必开新周期）。 */
   private int classicFreshTick = -1000;
   private Entity classicTarget;
  /** 攻击间隔 EMA（tick），只取 1..20 的间隔；0 = 样本不足。 */
   private float gapEma;
  /** Auto 当前档位：0 Classic，1 Lag Guard，2 Pre Switch（按 ping 滞回切换）。 */
   private int autoStage;
  /** 最近一次攻击的目标（Debug 护甲统计用；onDisable / 脱战后清掉，不长期持有实体引用）。 */
   private Entity lastTarget;
  /** Debug：目标护甲耗损统计。 */
   private LivingEntity dbgTarget;
   private int dbgBaseDamage = -1;
   private int dbgPieces;
   private int dbgStartTick;
  /** Debug：上一个 2 秒窗口开始时目标护甲的总损耗。 */
   private int dbgWinDamage;
   private int dbgAttacks;
   private String dbgReason;
  /** Smart Rung：本端估计的目标 lastDamage（本周期已被接受的最高结算值）与对应目标。 */
   private float smartLast;
   private Entity smartTarget;
  /** Debug：Smart Rung 本次的预测（结算值、是否暴击、动作）。 */
   private float dbgPredicted;
   private boolean dbgCrit;
   private String dbgAction = "";

   public void onDisable() {
      this.resetCombatState(true);
      super.onDisable();
   }

   @EventTarget
   public void onWorld(wtf.moonlight.events.misc.WorldEvent event) {
      this.resetCombatState(false);
      ArmorBreakerServerModel.reset();
   }

   private void resetCombatState(boolean restoreSprint) {
      hurtTime = 0;
      selectCount = 0;
      this.classicTarget = null;
      this.classicFreshTick = -1000;
      this.gapEma = 0.0F;
      this.dbgTarget = null;
      this.lastTarget = null;
      this.preTarget = null;
      this.axeSince = -1;
      this.axeHoldLock = false;
      this.ownBlink = false;
      this.spoofTicks = 0;
      this.smartTarget = null;
      this.smartLast = 0.0F;
      this.burster.reset();
      this.calib.reset();
      this.burstConfirmed = false;
      this.lastTargetHurt = 0;
  // 下次开模块时若 Burst 仍开着，再提示一次
      this.burstWarned = false;
      if (restoreSprint && mc.player != null) {
         this.climbKbRestore();
      }

      this.kbStopped = false;
      this.thReset();
      swappedSlot = -1;
      swappedItem = null;
      SpoofSlotComponent.clearVisualOverride();
      ArmorBreakerTrace.enabled = false;
      ArmorBreakerTrace.targetId = -1;
      ArmorBreakerTrace.close();
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (this.burst.get() != this.burstWarned) {
         this.burstWarned = this.burst.get();
         if (this.burstWarned) {
            DebugUtil.sendMessage("§cArmorBreaker Burst mode cannot work with GrimAC §7(multi-hit gets cancelled). §fVanilla / no-anticheat servers only.");
         }
      }

      if (this.spoofTicks > 0) {
         this.spoofTicks--;
      }

  // 本 tick 的包已处理、S12 已生效、还没移动：记下挨打击退（Knockback Forecast 用）
      ArmorBreakerServerModel.trackKnockback(mc.player);
  // 击退竖直速度按服务端看到的我们较早的 C03 算：10-25 trace（ping ~177）回看 1–2 个最准
      ArmorBreakerServerModel.kbBack = Math.max(1, Math.min(3, Math.round(Math.max(0, this.ping()) / 100.0F)));

  // 与 KillAura 联动：它锁定目标（马上要开打）时就提前激活覆盖，
  // 让手部视觉和 RealHandItemOverlay 的入场动画在开打前就位，而不是等第一次攻击落地才动
      boolean killAuraCombat = this.isEnabled(KillAura.class) && this.getModule(KillAura.class).target != null;
  // 只在"需要换剑"时 spoof：手里这件是 ArmorBreaker 自己换进来的、且不是最强剑本身，并且还在战斗窗口里。
  // 玩家自己拿着的斧头/剑/方块/金苹果等不覆盖；换回最强剑后也不覆盖（真实 = 视觉，没东西要藏）
      boolean inWindow = this.spoofTicks > 0 || killAuraCombat;
      ItemStack best = this.getBestSwordStack();
      ItemStack heldNow = mc.player.getMainHandItem();
      boolean needsSpoof = holdingSwapped() && best != null && heldNow != best;
      if (this.switchMode.is("Spoof") && inWindow && needsSpoof) {
         SpoofSlotComponent.setVisualOverride(best);
      } else {
         SpoofSlotComponent.clearVisualOverride();
      }

  // 战斗结束：忘掉"这件是我换的"，之后玩家自己再拿起同一槽的武器不会被当成 ArmorBreaker 换的
      if (!inWindow) {
         swappedSlot = -1;
         swappedItem = null;
      }

      ItemStack held = mc.player.getMainHandItem();
      if (held != null
         && InventoryUtil.isAxe(held)
         && this.gappleSwordOnly() && this.getModule(AutoGapple.class).isEating()) {
         this.switchToBestSword();
      }
   }

  /**
  * Max Axe Hold Ticks（MotionEvent PRE 调用）：只管"梯子里的斧头"（Include Axe 等条件筛过的那把），手动砍树的斧不管。
  * axeSince = 第一次看到手持梯子斧头的 tick（切换那一 tick 记为第 1 tick）；持有满 N tick 后，
  * 第 N+1 tick 的 C03 之前发 C0E 换回梯子里第一把非斧武器 L[k]，服务端在第 N+1 tick 就是剑。
  * 不读写 selectCount / hurtTime；换回后置 axeHoldLock，非攻击路径不得再换斧。
  */
   private void limitAxeHold() {
      int limit = this.maxAxeHoldTicks.getValue().intValue();
      ItemStack held = mc.player.getMainHandItem();
      if (held == null || !(InventoryUtil.isAxe(held))) {
         this.axeSince = -1;
         return;
      }

  // KillAura 正在格挡时，ArmorBreaker 自己换上的斧头不留过本 tick 的 C03：打完当 tick 就换回剑，随后 settleBlock 补格挡。
  // 以前 Tick Hit 让路（Scaffold/Blink/吃苹果/切目标等）时只剩 Max Axe Hold Ticks 兜底，斧头至少带着 1 个 C03
  // 留在服务端手里 → AutoBlock 漏防。不能用 ka.shouldBlock()：它要求手里是剑，拿斧头时恒为 false。
      boolean blockNow = this.kaWantsBlock() && holdingSwapped();
      if (!blockNow && limit <= 0) {
         this.axeSince = -1;
         return;
      }

      if (this.axeSince < 0) {
         this.axeSince = this.preTick;
      }

      if (!blockNow && this.preTick - this.axeSince + 1 <= limit) {
         return;
      }

  // 开着容器时 windowId 与本地 slotClick 的容器不一致，换了会两端背包错位；脱战时挖方块也不打断
      boolean inCombat = this.preTick - this.lastAttackTick <= PRE_IDLE_TICKS
         || this.isEnabled(KillAura.class) && this.getModule(KillAura.class).target != null;
      if (mc.player.containerMenu != mc.player.inventoryMenu || !inCombat && mc.gameMode.getIsHittingBlock()) {
         return;
      }

  // 脱战时只换下 ArmorBreaker 自己换上的斧头。以前玩家自己（滚轮/数字键/AutoTool）拿着梯子里的斧头，
  // 两次挖掘之间（破块后 5 tick 冷却 isHittingBlock 为 false）或干脆空手拿着，1 tick 后就被换成最低级的剑。
      if (!inCombat && !holdingSwapped() || autoToolDigging()) {
         this.axeSince = -1;
         return;
      }

      ArmorBreakerLadder sorted_multi_sword = this.getSwordArr();
      if (!this.isLadderWeapon(held, false)) {
         this.axeSince = -1;
         return;
      }

      int target = this.firstNonAxe(sorted_multi_sword);
  // 梯子里没有非斧武器：不发包，也不锁（没有可来回换的对象）
      if (target < 0) {
         return;
      }

      this.flushOwnBlink();
      swapClick(this.slot(sorted_multi_sword.slots[target]));
      this.afterSwap(mc.player.getMainHandItem() != held, false);

      ItemStack now = mc.player.getMainHandItem();
      if (now != null && InventoryUtil.isAxe(now)) {
  // 本地 slotClick 没换成（canTakeStack 等），从现在重新计时：最多每 N tick 重试一次，不会每 tick 刷包
         this.axeSince = this.preTick;
         return;
      }

      this.axeSince = -1;
      this.axeHoldLock = true;
  // 视觉同步：Spoof 覆盖立即刷新为最强剑（getBestSwordStack 只返回剑，绝不会是斧）
      this.spoofTicks = SPOOF_KEEP_TICKS;
      if (this.switchMode.is("Spoof")) {
         SpoofSlotComponent.setVisualOverride(this.getBestSwordStack());
      }
   }

  /** KillAura 有目标、开着真格挡（非 None/Fake）且目标在格挡距离内；不看手持（斧头时 shouldBlock 恒 false）。 */
   private boolean kaWantsBlock() {
      KillAura ka = this.getModule(KillAura.class);
      return this.isEnabled(KillAura.class) && ka.target != null
         && !ka.autoBlock.is("None") && !ka.autoBlock.is("Fake")
         && PlayerUtil.getDistanceToEntityBox(ka.target) <= ka.blockRange.getValue().floatValue();
   }

  /** 手持是否是可轮换的武器（不看去重/裁剪后的梯子，见 ArmorBreakerLadder.isCandidate）；swordOnly 时斧头不算。 */
   private boolean isLadderWeapon(ItemStack stack, boolean swordOnly) {
      return ArmorBreakerLadder.isCandidate(
         stack, this.includeAxe.get() && !swordOnly, this.onlyDiamondAxe.get(), this.minSharpness.getValue()
      );
   }

   private int firstNonAxe(ArmorBreakerLadder ladder) {
      for (int k = 0; k < ladder.size; k++) {
         ItemStack stack = mc.player.getInventory().getItem(ladder.slots[k]);
         if (stack != null && !(InventoryUtil.isAxe(stack))) {
            return k;
         }
      }

      return -1;
   }

  /**
  * 本模块开的 Blink（Blink Switch Axe）或已 dispatch 但还没等到 C03 的缓存：先同步按序发出缓存，再关 Blink。
  * 只 dispatch() 不够——缓存要到下一个 C03 才放行，换回剑的 C0E 会抢在缓存里的"换斧" C0E 前面到服务端，
  * 服务端最终手持斧、客户端手持剑。别的模块开的 Blink 不碰。
  */
   private void flushOwnBlink() {
      if (this.ownBlink && BlinkComponent.blinking || BlinkComponent.dispatch && !BlinkComponent.packets.isEmpty()) {
         BlinkComponent.blinking = false;
         BlinkComponent.packets.forEach(PacketUtils::sendPacketNoEvent);
         BlinkComponent.packets.clear();
         BlinkComponent.dispatch = false;
      }

      this.ownBlink = false;
   }

  /**
  * 所有换武器都走这里（mode 2 数字键交换，1 个 C0E）。AutoGapple 吃苹果攒包、攻击进缓存时，C0E 也跟着进缓存，
  * 保证服务端收到的仍是"换手 → 攻击"的顺序（见 AutoGapple.shouldQueueWeaponSwap）。PacketEvent 是同步的，标记只作用于这一个包。
  */
   static void swapClick(int containerSlot) {
  // AutoTool 正拿着工具挖方块：mode 2 是和手持槽互换，会把它选中的斧头换到别的槽、把剑换进来（"挖箱子时钻石斧和石剑互换"），
  // InvManager 随后又把斧头归位，来回循环。挖的期间一律不换；调用方都按"手持没变 = 没换成"处理。
      if (autoToolDigging()) {
         return;
      }

      AutoGapple gapple = Client.INSTANCE.getModuleManager().getModule(AutoGapple.class);
      AutoGapple.queueNextClick = gapple != null && gapple.shouldQueueWeaponSwap();
      try {
         InventoryUtil.click(mc.player.inventoryMenu.containerId, containerSlot, mc.player.getInventory().getSelectedSlot(), net.minecraft.world.inventory.ContainerInput.SWAP);
      } finally {
         AutoGapple.queueNextClick = false;
      }

      markSwapped();
      ArmorBreakerServerModel.blockOwed = true;
   }

  /**
  * ArmorBreaker 自己换进手里的那件武器（槽位 + 物品类型）。Spoof 视觉覆盖只认它：
  * 玩家自己拿起的斧头/剑（滚轮换槽、按数字键、背包里拖）不是 ArmorBreaker 换的，不覆盖。
  * 记物品类型而不是 ItemStack 引用：攻击扣耐久后服务端 S2F 会替换成新的 ItemStack 对象。
  */
   private static int swappedSlot = -1;
   private static Item swappedItem;

  /** 最近一次换武器点击（任何路径）的时间，InvManager 据此在轮换期间不丢武器。 */
   private static long lastSwapTime;

   public static long lastSwapTime() {
      return lastSwapTime;
   }

   static void markSwapped() {
      lastSwapTime = System.currentTimeMillis();
      ItemStack held = mc.player.getMainHandItem();
      swappedSlot = held != null ? mc.player.getInventory().getSelectedSlot() : -1;
      swappedItem = held != null ? held.getItem() : null;
   }

   private static boolean autoToolDigging() {
      wtf.moonlight.module.impl.player.AutoTool autoTool = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.AutoTool.class);
      return autoTool != null && autoTool.isEnabled() && autoTool.wasDigging;
   }

  /** 手里这件是不是 ArmorBreaker 换进来的（玩家之后没有换槽、也没有把别的东西换进这个槽）。 */
   private static boolean holdingSwapped() {
      ItemStack held = mc.player.getMainHandItem();
      return held != null && swappedSlot == mc.player.getInventory().getSelectedSlot() && held.getItem() == swappedItem;
   }

  /** 旧轮换路径的换手：跳过"换成手里这把"的空交换（mode 2 自己换自己，两端都是 no-op，只是白发 C0E）。 */
   private void rotateClick(int ladderSlot) {
      if (mc.player.getInventory().getItem(ladderSlot) == mc.player.getMainHandItem()) {
         return;
      }

      swapClick(this.slot(ladderSlot));
   }

   @EventTarget
   public void onAttack(AttackEvent event) {

      if (this.thSelfAttack) {
  // Tick Hit 自己补的一击：武器已在 tickHitTick 里换好；不动 lastAttackTick / 间隔 EMA（那是 KillAura 的攻击节奏）
         return;
      }

      this.lastAttackGap = this.preTick - this.lastAttackTick;
      this.lastAttackTick = this.preTick;
      this.lastTarget = event.getTargetEntity();
      if (this.lastAttackGap >= 1 && this.lastAttackGap <= PRE_IDLE_TICKS) {
         this.gapEma = this.gapEma <= 0.0F ? this.lastAttackGap : this.gapEma * 0.8F + this.lastAttackGap * 0.2F;
      }

      this.updateAutoStage();
      if (this.burst.get() && event.getTargetEntity() instanceof LivingEntity burstTarget && this.tryBurst(burstTarget)) {
         return;
      }

      if (this.useTickHit() && event.getTargetEntity() instanceof LivingEntity thLiving && this.tickHitReady(true)) {
  // KillAura 的 C02 随后发出：这里只按 Tick Hit 状态挑武器（不发 C02）
         this.planSkip = false;
         this.tickHitDecide(thLiving, false);
         if (this.planSkip) {
            event.setCancelled(true);
            this.planSkip = false;
         } else {
  // KillAura 的 C02 随后发出（UpdateEvent，早于本 tick 的 MotionEvent PRE / C03）；START 在 onMotion 里补回
            this.climbKbStop();
         }

         return;
      }

      if (event.getTargetEntity() instanceof LivingEntity livingBase) {
         int target_hurtTime = livingBase.hurtTime;
         if (target_hurtTime != 0) {
            hurtTime = 10 - target_hurtTime;
         } else {
            hurtTime = 0;
         }
      }

      boolean swordOnly = this.gappleSwordOnly();
      boolean pre = this.usePre() && !swordOnly;
      boolean smart = !pre && this.smartRung.get();
      if (smart && this.lastAttackGap == 0 && event.getTargetEntity() == this.smartTarget) {
  // 同 tick 第二击（KillAura clicks=2）：服务端同一 tick 处理，必在同一免疫周期；
  // 旧判定 selectCount(=hurtTime+1) > hurtTime 会把它误当新周期归零
      } else if (!pre && this.useLagGuard()) {
  // 客户端 hurtTime 比服务端免疫晚约 1 RTT：本端首击后 LAG_GUARD_TICKS 内的 "hurtTime=0/偏小" 视为滞后，不归零；
  // 换目标或距本端首击满 10 tick（服务端必已出窗口）必开新周期
         int sinceFresh = this.preTick - this.classicFreshTick;
         if (event.getTargetEntity() != this.classicTarget || sinceFresh >= 10 || selectCount > hurtTime && sinceFresh >= LAG_GUARD_TICKS) {
            selectCount = 0;
         }

         this.classicTarget = event.getTargetEntity();
      } else if (selectCount > hurtTime) {
         selectCount = 0;
      }

      if (selectCount == 0) {
         this.classicFreshTick = this.preTick;
      }

      if (pre) {
  // 锁在 onPreSwitchAttack 里只在新周期首击/换目标时释放
         this.onPreSwitchAttack(event.getTargetEntity());
         this.debugAttack(event.getTargetEntity(), "Pre", this.preRung);
         return;
      }

  // 旧路径：这里就是"真实攻击的轮换"，由原状态机决定换什么，锁到此释放
      this.axeHoldLock = false;

      ItemStack itemStack = mc.player.getMainHandItem();
      boolean canBlink = this.blinkSwitchAxe.get() && !this.getModule(AutoGapple.class).burstsMovePackets() && mc.player.hurtTime != 9;
      ArmorBreakerLadder sorted_multi_sword = this.getSwordArr();
  // Only Sword When Gapple：只把斧头从梯子里去掉，剑照常轮换（以前这里固定换到最强剑，轮换整个停了）
      if (swordOnly) {
         sorted_multi_sword.removeAxes(mc.player.getInventory());
      }

      if (sorted_multi_sword.size <= 1) {
  // 只有 0/1 级就没有可轮换的（常见：InvManager 没开 Keep Multi Sword，把多余的剑扔了 / 几把剑同材质同锋利被去重）
         this.debugReason(sorted_multi_sword.size == 0 ? "no weapon in inventory" : "only 1 distinct weapon (InvManager Keep Multi Sword off? same sharpness?)");
         if (sorted_multi_sword.size == 0) {
            return;
         }
      } else {
         this.dbgReason = null;
      }

  // 手里是 Only Sword When Gapple 剔掉的斧头也要换走（以前 removeAxes 后 containsStack 为 false，会一直拿着斧头不轮换）
      boolean heldAxeExcluded = swordOnly && itemStack != null && InventoryUtil.isAxe(itemStack);
      if (itemStack == null || this.isLadderWeapon(itemStack, swordOnly) || heldAxeExcluded) {
         this.spoofTicks = SPOOF_KEEP_TICKS;
         if (canBlink && BlinkComponent.blinking) {
            BlinkComponent.dispatch();
            BlinkComponent.blinking = false;
            this.ownBlink = false;
         }

         if (smart) {
            this.smartRotate(sorted_multi_sword, event.getTargetEntity(), canBlink);
         } else if (selectCount < sorted_multi_sword.size) {
            if (canBlink
               && selectCount == sorted_multi_sword.size - 1
               && InventoryUtil.isAxe(mc.player.getInventory().getItem(sorted_multi_sword.slots[sorted_multi_sword.size - 1]))) {
               BlinkComponent.blinking = true;
               this.ownBlink = true;
            }

            this.rotateClick(sorted_multi_sword.slots[selectCount]);
            selectCount++;
         } else if (this.includeAxe.get() || hurtTime > 9.0F - this.earlySwitchTick.getValue()) {
            this.rotateClick(sorted_multi_sword.slots[0]);
         }

         this.afterSwap(mc.player.getMainHandItem() != itemStack, true);
      } else {
         this.debugReason("held item is not a ladder weapon: " + itemStack.getDisplayName());
         return;
      }

      this.debugAttack(event.getTargetEntity(), (this.useLagGuard() ? "LagGuard" : "Classic") + (smart ? "+Smart" : ""), selectCount);
   }

  /**
  * Smart Rung 选武器（只在 AttackEvent 里、C02 之前调用；换手 C0E 与 C02 同 tick）。
  * 服务端本次结算 = attr(上一个 C03 的手持) × 暴击 + 附魔(换上的这把)：
  * <ul>
  *  <li>新周期首击（selectCount == 0）：挑结算值最小的（同值取 attr 高的，下一击的补差额起点更高），记为 smartLast；</li>
  *  <li>同周期：挑结算值 &gt; smartLast 中最小的（同值取 attr 高的），被接受 → 护甲每件再扣 1；</li>
  *  <li>都不行：若客户端刚看到 status 2（hurtTime &gt; 9 - Early Switch Tick，服务端可能已开新周期）按首击挑；
  *  否则停到梯子里 attr 最低的武器上（与手持 attr 相同就不换），不白发 C0E。</li>
  * </ul>
  * 候选来自梯子（已按服务端伤害排序、Auto/Max Ladder Size 裁剪），所以首击下限与旧逻辑一致。
  */
   private void smartRotate(ArmorBreakerLadder ladder, Entity target, boolean canBlink) {
      if (target != this.smartTarget) {
         this.smartTarget = target;
         selectCount = 0;
      }

      LivingEntity living = target instanceof LivingEntity l ? l : null;
      boolean crit = ArmorBreakerServerModel.predictCrit(mc.player);
      float attr = ArmorBreakerServerModel.serverAttr(mc.player);
      boolean fresh = selectCount == 0;
  // AutoGapple 吃苹果 + Always Attack：C03 进缓存、C0E/C02 直接发出 → 服务端 attr 冻结，只有锋利源能变
      boolean frozen = this.isEnabled(AutoGapple.class) && this.getModule(AutoGapple.class).isEating()
         && !this.getModule(AutoGapple.class).shouldQueueWeaponSwap();
      int pick = frozen && fresh
         ? this.froquietFreshPick(ladder, attr, crit, living)
         : this.smartPick(ladder, attr, crit, living, fresh ? Float.NEGATIVE_INFINITY : this.smartLast);
      if (pick >= 0) {
         this.smartLast = this.dbgPredicted;
         selectCount++;
         this.dbgAction = fresh ? "fresh" : "climb";
      } else if (hurtTime > 9.0F - this.earlySwitchTick.getValue()) {
  // 不动 selectCount / smartLast：服务端若确实已开新周期，下一击 selectCount > hurtTime 会归零重新起算
         pick = this.smartPick(ladder, attr, crit, living, Float.NEGATIVE_INFINITY);
         this.dbgAction = "wrap";
      } else {
  // 停靠只停剑：停靠的那把要拿过之后若干 tick，钻石斧 attr(7) 比钻石剑(8) 低，以前会一直停在斧头上 → KillAura 不格挡
  //（log：AutoGapple 开、No Auto Gapple 关时一个周期 8–9 tick 拿着斧头）
         pick = this.lowestSwordAttr(ladder);
         ItemStack held = mc.player.getMainHandItem();
         if (pick >= 0 && !isAxe(held)
            && (frozen || ArmorBreakerLadder.itemAttr(mc.player.getInventory().getItem(ladder.slots[pick])) == ArmorBreakerLadder.itemAttr(held))) {
  // attr 冻结时停靠改不了服务端 attr，只是白发 C0E（log：吃苹果期间 613/759 次都是这种空停靠），而且吃完放包时
  // 手里是石剑会把 attr 刷成最低。手里是剑就不动（是斧头仍换回剑，斧头不能格挡）
            pick = -1;
         }

         this.dbgAction = "park";
      }

      this.dbgCrit = crit;
      if (pick < 0) {
         return;
      }

      int slot = ladder.slots[pick];
      if (canBlink && InventoryUtil.isAxe(mc.player.getInventory().getItem(slot)) && !this.dbgAction.equals("park")) {
  // 与旧逻辑一致：换到（作为顶级的）斧头时开始 Blink，下次攻击放行
         BlinkComponent.blinking = true;
         this.ownBlink = true;
      }

      this.rotateClick(slot);
   }

  /**
  * Burst 路径。返回 true = 已接管本次攻击（含"本周期已打满、不换手"）；false = 条件不满足，交回旧路径。
  * 不在开容器 / Blink / AutoGapple 吃苹果（它在扣 C03，补发的 C03 会插队）时触发。
  */
   private boolean tryBurst(LivingEntity target) {
      if (mc.player.containerMenu != mc.player.inventoryMenu
         || BlinkComponent.blinking
         || this.isEnabled(AutoGapple.class) && this.getModule(AutoGapple.class).isEating()
         || mc.player.isUsingItem() && !(mc.player.getMainHandItem() != null && InventoryUtil.isSword(mc.player.getMainHandItem()))) {
         return false;
      }

      ItemStack held = mc.player.getMainHandItem();
      if (held != null && !(InventoryUtil.isSword(held)) && !(InventoryUtil.isAxe(held))) {
  // 手里是金苹果/方块/弓等：不抢（Scaffold、AutoGapple、AutoRod 等正在用）
         return false;
      }

      if (target != this.burster.target) {
         this.burster.reset();
         this.burster.target = target;
         this.calib.dropCycle();
      }

      int interval = this.burstInterval.getValue().intValue();
      boolean fresh = this.preTick - this.burster.freshTick >= interval;
      if (fresh) {
  // Vanilla 专用：不再按反作弊自校准，固定原地 C04（最多组合）+ 伪造暴击
         this.burstArm = ArmorBreakerCalib.POSITION;
      }

      boolean crit = ArmorBreakerServerModel.predictCrit(mc.player);
  // 梯子/水/失明/骑乘时服务端不判暴击，伪造下落也没用
      this.burster.spoofCrit = !mc.player.onClimbable() && !mc.player.isInWater()
         && !mc.player.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS) && mc.player.getVehicle() == null;
      float fixedAttr = Float.NaN;
      if (this.burstArm == ArmorBreakerCalib.NONE) {
  // 不补发 C03：attr 就是服务端当前值（上一个 C03 时的手持），只能换锋利源
         fixedAttr = ArmorBreakerServerModel.wireAttr();
         if (Float.isNaN(fixedAttr)) {
            fixedAttr = ArmorBreakerLadder.itemAttr(held);
         }
      }

      int hits = this.burster.plan(mc.player, target, crit, fresh, fresh ? 0.0F : this.burster.last, fixedAttr);
      if (hits > 0) {
         this.burster.execute(mc, target, this.burstArm);
         if (fresh && Debug.on(Debug.Channel.ARMOR_BREAKER)) {
            this.verifyPlanned = this.burster.plannedArmor;
            this.verifyBase = armorDamage(target);
            this.verifyTick = this.preTick;
         }

         if (fresh) {
            String msg = this.calib.onFresh(target, this.burstArm, this.burster.plannedArmor, this.preTick, interval + 8);
            if (msg != null && Debug.on(Debug.Channel.ARMOR_BREAKER)) {
               DebugUtil.sendMessage(msg);
            }

            this.burster.freshTick = this.preTick;
            this.burstConfirmed = false;
         } else {
            this.calib.onMid(target, this.burster.plannedArmor);
         }

         this.spoofTicks = SPOOF_KEEP_TICKS;
         this.afterSwap(mc.player.getMainHandItem() != held, true);
      }

      if (Debug.on(Debug.Channel.ARMOR_BREAKER)) {
         DebugUtil.sendMessage(String.format("AB burst t=%d %s %s crit=%s hits=%d armor/piece=%d last=%.2f hurt=%d",
            this.preTick, fresh ? "fresh" : "mid", ArmorBreakerCalib.NAMES[this.burstArm], crit, hits, hits > 0 ? this.burster.plannedArmor : 0,
            this.burster.last, target.hurtTime));
      }

      return true;
   }

  /** Burst Refresh 手选的打法；Auto 返回 -1（交给 ArmorBreakerCalib 实测选择）。 */
   private int manualArm() {
      if (this.burstRefresh.is("Position")) {
         return ArmorBreakerCalib.POSITION;
      } else if (this.burstRefresh.is("Flying")) {
         return ArmorBreakerCalib.FLYING;
      } else {
         return this.burstRefresh.is("None") ? ArmorBreakerCalib.NONE : -1;
      }
   }

   private boolean useTickHit() {
      return this.tickHit.get() && !this.burst.get();
   }

  /** 与 Burst 相同的让路条件：开容器 / Blink / 吃苹果 / Scaffold / 手里不是可轮换武器时不接管。 */
   private boolean tickHitReady() {
      return this.tickHitReady(false);
   }

  /**
  * @param kaHit true = KillAura 自己的攻击（只换手、不补击）。吃苹果攒包时，只要 AutoGapple 会把换手 C0E 跟攻击一起按序缓存
  *  （shouldQueueWeaponSwap），换手就仍然有效，照常按 Tick Hit 选武器——以前吃苹果时退回 Smart Rung，
  *  它"停在 attr 最低"的预备方式一个周期只能爬一级（实服 log：吃苹果期间约 4 dur/s，平时约 7）。
  *  补击（kaHit=false）吃苹果时仍不做：补击的 C02 会被缓存、在爆发释放时按目标去重，白发。
  */
   private boolean tickHitReady(boolean kaHit) {
      AutoGapple gapple = this.getModule(AutoGapple.class);
      boolean eating = this.isEnabled(AutoGapple.class) && gapple.isEating();
  // attr 冻结（Always Attack）时 C0E/C02 都直接发出，Tick Hit 照常工作（补击也走 NoEvent 直发，见 tickHitSelf）。
  // 以前这里让路给 Smart Rung：它靠客户端 hurtTime 判周期，log 里常整周期只打 1 击（wrap 后不续爬）
      if (mc.player.containerMenu != mc.player.inventoryMenu
         || BlinkComponent.blinking
         || eating && !this.attrFrozen() && !(kaHit && gapple.shouldQueueWeaponSwap())
         || this.isEnabled(Scaffold.class)) {
         return false;
      }

      ItemStack held = mc.player.getMainHandItem();
      return held == null || this.isLadderWeapon(held, this.gappleSwordOnly());
   }

  /** AutoGapple 吃苹果 + Always Attack：服务端 attr 停在上次放包时的手持，换手只改锋利源（见 AutoGapple.freezesAttr）。 */
   private boolean attrFrozen() {
      return this.isEnabled(AutoGapple.class) && this.getModule(AutoGapple.class).freezesAttr();
   }

  /**
  * AutoGapple 放出缓存 C03 之前（MotionEvent PRE 内，同步）调用：这批 C03 把服务端 attr 定格到当前手持，一直到下次放包
  * （Send Invalid C03 开着时就是整口苹果 ≈ 1.6s）。锋利源每击都能换，attr 只能在这里定：换上 attr 最高的剑。
  * 级差 = 各锋利源加成之差，与 attr 无关，所以追击级数不变；首击/每级耗损和实际伤害都更高。
  * log：放包时常拿着石剑（attr 6），整口苹果首击 9 → 换钻石剑（attr 8）后 12。只换剑（斧头不能格挡）。
  */
  /**
  * Velocity Grim 一组额外 C02 之前调用（TickEvent，早于本 tick 的 KillAura / C03，preTick 与 KillAura 这一击相同）。
  * 那组 C02 拿着手里那把发出，以前不经过这里：10-24 trace 里很多周期正好被它以梯子顶（13.25）开头，
  * 整个周期之后全被拒，2s 窗速度掉到 0.5–2。现在按 KillAura 强制击挑武器：新周期拿规划器认为最好的首击值，
  * 周期内能爬就借它爬一级，不能就不抬高 lastDamage。只换手，记账照旧由 thSyncWireHits 对线级 C02 做。
  * 冻结（吃苹果）时 froquietHold 已在上个 C03 前换好，这里不动。
  */
   public void beforeExternalHits(net.minecraft.world.entity.Entity entity) {
      if (!this.isEnabled()
         || !this.useTickHit()
         || !this.tickPlanner.get()
         || !(entity instanceof LivingEntity target)
         || this.attrFrozen()
         || !this.isEnabled(KillAura.class)
         || this.getModule(KillAura.class).target != target
         || !this.tickHitReady(true)) {
         return;
      }

      if (target != this.thTarget) {
         this.thSwitchTarget(target);
      }

      this.thSyncWireHits();
      ArmorBreakerLadder ladder = this.getSwordArr();
      if (this.gappleSwordOnly()) {
         ladder.removeAxes(mc.player.getInventory());
      }

      if (ladder.size <= 1) {
         return;
      }

      int since = this.preTick - this.thFreshTick;
      int interval = this.burstInterval.getValue().intValue();
      if (since < interval && (since >= interval - 3 || target.hurtTime > 0 && target.hurtTime <= 3)) {
  // 免疫期快结束：这组 5 下常落在服务端新周期里成了首击（11-18 trace：客户端看到首击后第 9 tick 的 29/34 组都是）。
  // 按爬梯挑的是最高值（16.75/18.25），成了首击后整个周期的追击都低于它、全被拒。按首击挑最小值：
  // 落在旧周期只少爬一级，落在新周期整个梯子都还能爬
         since = interval;
      }

      boolean crit = ArmorBreakerServerModel.predictCrit(mc.player);
      boolean nextCrit = ArmorBreakerServerModel.predictNextCrit(mc.player, false);
      float attr = ArmorBreakerServerModel.serverAttr(mc.player);
      this.loadPlanner(ladder, target, attr, crit, nextCrit, false);
  // 这组 C02 一定会发：不能"不打"
      this.planner.allowSkip = false;
      int pick = this.planner.pickHit(this.ladderIndexOfHeld(ladder), this.thLast, since, this.preTick - this.thAcceptTick, true);
      if (pick < 0) {
         return;
      }

      ItemStack before = mc.player.getMainHandItem();
      this.rotateClick(ladder.slots[pick]);
      if (mc.player.getMainHandItem() != before) {
         this.spoofTicks = SPOOF_KEEP_TICKS;
         this.afterSwap(true, true);
      }

      if (Debug.on(Debug.Channel.ARMOR_BREAKER)) {
         DebugUtil.sendMessage(String.format("AB ext t=%d %s pred=%.2f last=%.2f attr=%.2f crit=%s",
            this.preTick, !this.planner.accepted ? "reject" : since >= this.burstInterval.getValue().intValue() ? "fresh" : "climb",
            this.planner.predicted, this.thLast, attr, crit));
      }
   }

  /** @param reblock false when the caller sends its own C08 right after (AutoGapple burst), so the block is not sent twice */
   void beforeAttrFreeze(boolean reblock) {
  // 11-19 trace: this used to bail when KillAura had not attacked for 20 ticks (Tick Hit self hits do not count) or had
  // no target at that moment; the stone sword ArmorBreaker had staged then stayed in hand and froze the whole apple at 6.
  // Now it swaps whenever a fight is on or the held weapon is one ArmorBreaker put there.
      if (mc.player == null || mc.player.containerMenu != mc.player.inventoryMenu) {
         return;
      }

      boolean inCombat = this.thTarget != null
         || this.preTick - this.lastAttackTick <= PRE_IDLE_TICKS
         || this.isEnabled(KillAura.class) && this.getModule(KillAura.class).target != null;
      if (!inCombat && !holdingSwapped()) {
         return;
      }

      ItemStack held = mc.player.getMainHandItem();
      if (held != null && !this.isLadderWeapon(held, false)) {
         return;
      }

      int best = this.bestFreezeSword();
      if (best < 0) {
         return;
      }

      float bestAttr = ArmorBreakerLadder.itemAttr(mc.player.getInventory().getItem(best));
      if (!isAxe(held) && bestAttr == ArmorBreakerLadder.itemAttr(held)) {
         return;
      }

      this.rotateClick(best);
      if (mc.player.getMainHandItem() != held) {
         this.spoofTicks = SPOOF_KEEP_TICKS;
         if (reblock) {
            this.afterSwap(true, false);
         }
         if (Debug.on(Debug.Channel.ARMOR_BREAKER)) {
            DebugUtil.sendMessage(String.format("AB freeze attr=%.2f held=%s", bestAttr, mc.player.getMainHandItem().getDisplayName()));
         }
      }
   }

  /** Inventory slot of the highest attr sword in the ladder (axes cannot block), or -1. */
   private int bestFreezeSword() {
      ArmorBreakerLadder ladder = this.getSwordArr();
      int best = -1;
      float bestAttr = 0.0F;
      for (int k = 0; k < ladder.size; k++) {
         ItemStack stack = mc.player.getInventory().getItem(ladder.slots[k]);
         if (stack == null || isAxe(stack)) {
            continue;
         }

         float a = ArmorBreakerLadder.itemAttr(stack);
         if (best < 0 || a > bestAttr) {
            best = ladder.slots[k];
            bestAttr = a;
         }
      }

      return best;
   }

  /**
  * AutoGapple, before it starts a new apple: does the last written C03 (the one that freezes attr for the whole apple)
  * already carry the highest attr sword? Unknown server attr or no better sword counts as ready.
  */
   boolean attrFreezeReady() {
      if (mc.player == null || mc.player.containerMenu != mc.player.inventoryMenu) {
         return true;
      }

      float wire = ArmorBreakerServerModel.wireAttr();
      int best = this.bestFreezeSword();
      return Float.isNaN(wire) || best < 0 || wire >= ArmorBreakerLadder.itemAttr(mc.player.getInventory().getItem(best));
   }

   void thReset() {
      this.thTarget = null;
      this.thFreshTick = -1000;
      this.thLast = 0.0F;
      this.thConfirmed = false;
      this.thLastHurt = 0;
      this.thAcceptTick = -1000;
      this.thSaved.clear();
      this.thClearHits();
      ArmorBreakerServerModel.resetKnockback();
   }

   private void thClearHits() {
      java.util.Arrays.fill(this.thHitTicks, -1000);
   }

   private void thRecordHit(float amount) {
      this.thRecordHit(amount, this.preTick);
   }

   private void thRecordHit(float amount, int tick) {
      this.thHitTicks[this.thHitIdx] = tick;
      this.thHitVals[this.thHitIdx] = amount;
      this.thHitIdx = (this.thHitIdx + 1) % this.thHitTicks.length;
   }

  /**
  * 目标 hurtTime 上跳（收到 status 2 = 服务端开了新周期），但不是本端首击后 1 RTT 内：服务端周期和本端 thFreshTick 错位了
  * （常见：本端首击被拒 / 晚到，周期末尾一击反被服务端当成首击）。以前这里只置 thConfirmed，错位会一直保持——
  * 服务端每周期都从 KillAura 的强制最小击开始，本端"首击"落在服务端免疫期里。10-23 latest.log 37% 的 status 2 属于这种。
  * 现在按 RTT 估算引发它的那一 tick，从那里重开周期，thLast = 那之后写出的击的最大值（服务端 lastDamage 就是它们的最大值）。
  */
   private void thResync() {
      int cause = this.preTick - 1 - Math.max(0, this.ping()) / 50;
  // 该服回包每 100ms 一批（S0B/S04 只在隔 tick 到），status 2 可能比 1 RTT 再晚 2 tick：
  // 估算的起点之后没有任何击时，往前最多 3 tick 找引起首击的那一击（常是 Velocity 的 5 连），否则 lastDamage 会记成 0
      boolean any = false;
      int latestBefore = Integer.MIN_VALUE;
      for (int k = 0; k < this.thHitTicks.length; k++) {
         int t = this.thHitTicks[k];
         if (t >= cause && t <= this.preTick) {
            any = true;
         } else if (t < cause && t >= cause - 3 && t > latestBefore) {
            latestBefore = t;
         }
      }

      if (!any && latestBefore != Integer.MIN_VALUE) {
         cause = latestBefore;
      }

      float last = 0.0F;
      for (int k = 0; k < this.thHitTicks.length; k++) {
         if (this.thHitTicks[k] >= cause && this.thHitVals[k] > last) {
            last = this.thHitVals[k];
         }
      }

      if (Debug.on(Debug.Channel.ARMOR_BREAKER)) {
         DebugUtil.sendMessage(String.format("AB resync t=%d fresh %d -> %d last %.2f -> %.2f",
            this.preTick, this.thFreshTick, cause, this.thLast, last));
      }

      this.thFreshTick = cause;
      this.thLast = last;
      this.thAcceptTick = this.preTick;
   }

  /**
  * KillAura Switch 模式来回切目标：每个目标在服务端有自己的免疫周期和 lastDamage。以前一切换就清零、按新周期首击
  * 打最小结算值，但目标其实还在上次（常是暴击 16.75）的免疫期里 → 整段被拒（实服 log：crit predicted 22 / server 10）。
  * 现在按实体 id 保存/恢复 {首击 tick, 本周期最高结算值, 是否已确认}；没记录但目标正在受击（hurtTime&gt;0，别人或本端之前打的）
  * 时 lastDamage 未知，按"本周期已打满"处理，等窗口结束再开新周期。超过 PRE_IDLE_TICKS 没碰的记录丢弃。
  */
   private void thSwitchTarget(LivingEntity target) {
      if (this.thTarget != null) {
         this.thSaved.put(this.thTarget.getId(), new float[]{this.thFreshTick, this.thLast, this.thConfirmed ? 1.0F : 0.0F, this.preTick});
      }

      this.thSaved.values().removeIf(s -> this.preTick - (int)s[3] > PRE_IDLE_TICKS);
      float[] s = this.thSaved.remove(target.getId());
      this.thTarget = target;
      this.thLastHurt = target.hurtTime;
      this.thClearHits();
      if (s != null) {
         this.thFreshTick = (int)s[0];
         this.thLast = s[1];
         this.thConfirmed = s[2] > 0.0F;
      } else if (target.hurtTime > 0) {
  // 客户端 hurtTime 从 10 递减，比服务端晚约 1 RTT：估算服务端首击 tick，窗口剩余部分不打（lastDamage 未知）
         this.thFreshTick = this.preTick - (10 - target.hurtTime) - Math.max(0, this.ping()) / 50;
         this.thLast = Float.MAX_VALUE;
         this.thConfirmed = true;
      } else {
         this.thFreshTick = -1000;
         this.thLast = 0.0F;
         this.thConfirmed = false;
      }
   }

  /**
  * 对账：把真正写出的 C02（含 Velocity Grim 一次 5 下、BackTrack / AutoGapple 延后放出的）按服务端规则记入当前目标的周期，
  * 本端的"本周期最高结算值"才和服务端 lastDamage 一致。我们自己的击也会回到这里，与 tickHitDecide 记的值相同，无副作用。
  */
   private void thSyncWireHits() {
      float[] hit;
      int interval = this.burstInterval.getValue().intValue();
      int gap = this.tickPlanner.get() ? this.serverHitGap.getValue().intValue() : 1;
      while ((hit = ArmorBreakerServerModel.wireHits.poll()) != null) {
         if (this.thTarget == null || (int)hit[0] != this.thTarget.getId()) {
            continue;
         }

         if (hit.length > 2 && hit[2] > 0.0F) {
  // 自己的击：决策时已按决策 tick 记过。这里再记会按"取出的 tick"算——周期最后一 tick（首击 +9）的击
  // 下一 tick 才取出，被误当成新周期首击、thLast 记成梯子顶，整个下一周期全判被拒（10-23 对照测试 133 个周期里 5 个）
            continue;
         }

  // 按写出那一 tick 记账（同 tick 的第 2 下 C02 下一 tick 才取出，按现在算会把它当成新周期首击）
         int ht = hit.length > 3 ? Math.min((int)hit[3], this.preTick) : this.preTick;
         this.thRecordHit(hit[1], ht);
         if (gap > 1 && ht - this.thAcceptTick < gap) {
  // Server Hit Gap：离上一个被接受的击太近，服务端不结算（含我们自己刚记过的那一击）
            continue;
         }

         if (ht - this.thFreshTick >= interval) {
  // 本端认为免疫已过：这一击是服务端新周期首击
            this.thFreshTick = ht;
            this.thLast = hit[1];
            this.thConfirmed = false;
            this.thAcceptTick = ht;
         } else if (hit[1] > this.thLast) {
            this.thLast = hit[1];
            this.thAcceptTick = ht;
         }
      }
   }

  /**
  * Tick Hit 选武器（C02 之前调用）。服务端结算 = attr(上一个 C03 的手持) × 暴击 + 附魔(换上的这把)。
  * 新周期：挑结算值最小的；同周期：挑 &gt; thLast 的最小者（同值取 attr 高的）。都没有就"预备"：
  * 换上一把让下一 tick 能被接受的增量最小的 attr 源（周期打满则换 attr 最低的，给下一周期首击留空间）。
  *
  * @param self true = 本模块自己补的一击（返回 false 就不打）；false = KillAura 的攻击，C02 照发，只负责换手
  * @return 本次 C02 预计会被服务端接受
  */
   private boolean tickHitDecide(LivingEntity target, boolean self) {
      this.thClimbHit = false;
      if (target != this.thTarget) {
         this.thSwitchTarget(target);
      }

      this.thSyncWireHits();

      this.dbgCritTargetId = target.getId();
      ArmorBreakerLadder ladder = this.getSwordArr();
      if (this.gappleSwordOnly()) {
         ladder.removeAxes(mc.player.getInventory());
      }

      if (ladder.size == 0) {
         return false;
      }

      if (this.tickPlanner.get()) {
         return this.planDecide(ladder, target, self);
      }

      boolean fresh = this.preTick - this.thFreshTick >= this.burstInterval.getValue().intValue();
      boolean crit = ArmorBreakerServerModel.predictCrit(mc.player);
  // 跳劈：下一 tick 会不会暴击决定前瞻/预备该留哪个 attr 源（暴击只乘 attr，attr 高低的差距被放大 1.5 倍）
  // self = MotionEvent PRE（本 tick 已移动）；KillAura 的攻击在 UpdateEvent（还没移动），要推一步
      boolean nextCrit = ArmorBreakerServerModel.predictNextCrit(mc.player, self);
      float attr = ArmorBreakerServerModel.serverAttr(mc.player);
      int pick = this.thPick(ladder, attr, crit, nextCrit, target, fresh ? Float.NEGATIVE_INFINITY : this.thLast);
      ItemStack before = mc.player.getMainHandItem();
      if (pick >= 0) {
         this.rotateClick(ladder.slots[pick]);
         if (!this.validatePlannedAttack(target, before)) return false;
         this.thRecordHit(this.dbgPredicted);
         this.thClimbHit = !fresh;
         this.thLast = this.dbgPredicted;
         if (crit) {
  // 预测会被接受且暴击 → 服务端应回一个 S0B(4)
            this.dbgCritPred++;
         }
         if (fresh) {
            this.thFreshTick = this.preTick;
            this.thConfirmed = false;
         }
      } else if (self) {
  // 不补击，只换上下一 tick 的 attr 源（与手持同 attr 不发包，所以每个周期最多多 1–2 个 C0E）
         this.tickHitStage(ladder, target, nextCrit);
         if (mc.player.getMainHandItem() != before) {
            this.spoofTicks = SPOOF_KEEP_TICKS;
  // 只同步 KillAura 格挡状态，不额外发 C08（重新格挡交给 KillAura 自己的 AutoBlock）
            this.afterSwap(true, true);
         }

         return false;
      } else {
  // KillAura 这一击注定被拒：借它换上下一 tick 的 attr 源（手持本身的结算值若意外高于 thLast，也按被接受记）
         this.tickHitStage(ladder, target, nextCrit);
         if (!this.validatePlannedAttack(target, before)) return false;
         float amount = ArmorBreakerServerModel.predictAmount(attr, crit, mc.player.getMainHandItem(), target);
         this.thRecordHit(amount);
         if (amount > this.thLast) {
            this.thLast = amount;
            if (crit) {
               this.dbgCritPred++;
            }
         }
      }

      this.spoofTicks = SPOOF_KEEP_TICKS;
      this.afterSwap(mc.player.getMainHandItem() != before, true);
      if (Debug.on(Debug.Channel.ARMOR_BREAKER)) {
         DebugUtil.sendMessage(String.format("AB tick t=%d %s %s pred=%.2f last=%.2f attr=%.2f crit=%s/%s hurt=%d",
            this.preTick, self ? "self" : "ka", pick < 0 ? "stage" : fresh ? "fresh" : "climb",
            pick < 0 ? 0.0F : this.dbgPredicted, this.thLast, attr, crit, nextCrit, target.hurtTime));
      }

      if (!self || pick >= 0) {
         ArmorBreakerServerModel.nextOwn = true;
         ArmorBreakerTrace.label(String.format("%s-%s-old %.2f %.2f", self ? "self" : "ka", pick < 0 ? "reject" : fresh ? "fresh" : "climb",
            pick < 0 ? 0.0F : this.dbgPredicted, this.thLast));
      }

      return pick >= 0;
   }

  /** 把梯子灌进规划器（下标与 ladder 一致）。critNow / critNext = 规划第 0 / 1 tick 的暴击预测。 */
   private void loadPlanner(ArmorBreakerLadder ladder, LivingEntity target, float attr, boolean critNow, boolean critNext, boolean moved) {
      this.loadPlanner(ladder, target, attr, critNow, critNext, moved, false);
   }

  /** staged = planStage：MotionEvent PRE 已移动，但规划从下一 tick 起（预报第 1 步 = 下一 tick 的移动）。 */
   private void loadPlanner(ArmorBreakerLadder ladder, LivingEntity target, float attr, boolean critNow, boolean critNext, boolean moved, boolean staged) {
      ArmorBreakerPlanner p = this.planner;
      p.clear();
      for (int k = 0; k < ladder.size; k++) {
         ItemStack stack = mc.player.getInventory().getItem(ladder.slots[k]);
  // predictAmount(0, false, stack) = 纯附魔加成（与 predictAmount 同一个 getModifierForCreature）
         p.add(ArmorBreakerServerModel.withPotions(mc.player, ArmorBreakerLadder.itemAttr(stack)),
            ArmorBreakerServerModel.predictAmount(0.0F, false, stack, target), stack != null && !isAxe(stack));
      }

      p.interval = this.burstInterval.getValue().intValue();
      p.hitGap = this.tickPlanner.get() ? this.serverHitGap.getValue().intValue() : 1;
      p.edgeRisk = this.edgeRisk.getValue() / 100.0;
      p.critNow = critNow;
      p.critNext = critNext;
      boolean frozen = this.attrFrozen();
      if (frozen) {
  // 吃苹果冻结：服务端暴击状态停在最后放出的 C03（predictCrit），客户端怎么跳都不变 → 整个视野同一个值
         boolean c = ArmorBreakerServerModel.predictCrit(mc.player);
         for (int k = 0; k < p.horizon; k++) {
            p.critPlan[k] = c;
         }

         p.critPlanLen = p.horizon;
      } else {
         p.critPlanLen = this.critForecast.get() ? ArmorBreakerServerModel.forecastCrit(mc.player, moved, critNow, p.critPlan, p.horizon, this.knockbackForecast.get(), staged ? 1 : 0) : 0;
         if (ArmorBreakerTrace.enabled && p.critPlanLen > 0) {
  // 同一状态再推一遍不带击退的预报（trackKnockback 同 tick 重复调用无副作用），离线比较 Knockback Forecast 的得失
            ArmorBreakerServerModel.forecastCrit(mc.player, moved, critNow, this.traceNoKb, p.horizon, false, staged ? 1 : 0);
            int next = this.knockbackForecast.get() ? ArmorBreakerServerModel.nextKnockback(mc.player.tickCount) : -1;
            ArmorBreakerTrace.forecast(this.preTick, staged ? 's' : moved ? 'm' : 'h', p.critPlan, this.traceNoKb, p.critPlanLen,
               next < 0 ? -1 : next - mc.player.tickCount);
         }
      }

      p.allowSkip = !frozen && this.critForecast.get() && this.alignCrits.get();
      p.frozen = frozen;
      AutoGapple gapple = this.getModule(AutoGapple.class);
  // 现在放不了包（这口快吃完 / 缓存空）就别按"之后还能刷新"规划：否则会先把 attr 降下来等着往上刷，结果整口卡在低 attr
      p.refreshMax = frozen && this.isEnabled(AutoGapple.class) && gapple.canRefreshAttr() ? gapple.attrRefreshMax() : 0;
      if (this.refreshCycle != this.thFreshTick) {
         this.refreshCycle = this.thFreshTick;
         this.refreshUsed = 0;
      }

      p.refreshLeft = p.refreshMax > 0 && gapple.canRefreshAttr() ? Math.max(0, p.refreshMax - this.refreshUsed) : 0;
      p.blocking = target instanceof net.minecraft.world.entity.player.Player player && player.isBlocking();
      p.prepare(attr, this.thLast);
   }

   private int ladderIndexOfHeld(ArmorBreakerLadder ladder) {
      ItemStack held = mc.player.getMainHandItem();
      for (int k = 0; k < ladder.size; k++) {
         if (mc.player.getInventory().getItem(ladder.slots[k]) == held) {
            return k;
         }
      }

      return -1;
   }

  /**
  * Tick Hit Planner 版的 tickHitDecide：规划器选打哪把（self 时可以不打）。attr 源留到 MotionEvent PRE 的 planStage
  * （本 tick 所有攻击之后、C03 之前）再换，所以这里不预备。
  */
   private boolean planDecide(ArmorBreakerLadder ladder, LivingEntity target, boolean self) {
      int since = this.preTick - this.thFreshTick;
      boolean fresh = since >= this.burstInterval.getValue().intValue();
      boolean crit = ArmorBreakerServerModel.predictCrit(mc.player);
      boolean nextCrit = ArmorBreakerServerModel.predictNextCrit(mc.player, self);
      float attr = ArmorBreakerServerModel.serverAttr(mc.player);
      this.loadPlanner(ladder, target, attr, crit, nextCrit, self);
      int pick = this.planner.pickHit(this.ladderIndexOfHeld(ladder), this.thLast, since, this.preTick - this.thAcceptTick, !self);
  // Align Crits：KillAura 的新周期首击推迟（onAttack 取消这一击）
      this.planSkip = !self && this.planner.skip;
      if (this.planSkip) {
         if (Debug.on(Debug.Channel.ARMOR_BREAKER)) {
            DebugUtil.sendMessage(String.format("AB tick t=%d ka skip (align crits) attr=%.2f crit=%s", this.preTick, attr, crit));
         }

         return false;
      }
      ItemStack before = mc.player.getMainHandItem();
      boolean accepted = pick >= 0 && this.planner.accepted;
      this.thClimbHit = accepted && !fresh;
      if (pick >= 0) {
         this.rotateClick(ladder.slots[pick]);
         if (!this.validatePlannedAttack(target, before)) return false;
         this.dbgPredicted = this.planner.predicted;
         this.thRecordHit(this.planner.predicted);
         if (accepted) {
            this.thLast = this.planner.predicted;
            this.thAcceptTick = this.preTick;
            if (crit) {
               this.dbgCritPred++;
            }

            if (fresh) {
               this.thFreshTick = this.preTick;
               this.thConfirmed = false;
            }
         }
      }

      if (mc.player.getMainHandItem() != before) {
         this.spoofTicks = SPOOF_KEEP_TICKS;
         this.afterSwap(true, true);
      }

      if (Debug.on(Debug.Channel.ARMOR_BREAKER) && (pick >= 0 || !self)) {
         DebugUtil.sendMessage(String.format("AB tick t=%d %s %s pred=%.2f last=%.2f attr=%.2f crit=%s/%s hurt=%d",
            this.preTick, self ? "self" : "ka", !accepted ? "reject" : fresh ? "fresh" : "climb",
            pick < 0 ? 0.0F : this.planner.predicted, this.thLast, attr, crit, nextCrit, target.hurtTime));
      }

      if (!self || accepted) {
  // self 不打时不会有 C02，不设标签（否则被下一个外部 C02 读走）
         ArmorBreakerServerModel.nextOwn = true;
         ArmorBreakerTrace.label(String.format("%s-%s-plan %.2f %.2f", self ? "self" : "ka", !accepted ? "reject" : fresh ? "fresh" : "climb",
            pick < 0 ? 0.0F : this.planner.predicted, this.thLast));
      }

      return accepted;
   }

  /**
  * Tick Hit Planner：MotionEvent PRE（本 tick 攻击都已发出、C03 之前）换上下一 tick 的 attr 源，只用剑（斧头拿着不格挡）。
  * attr 冻结时 attr 换不了，只把斧头换回剑（同旧 tickHitAxeBack）。换手后按 KillAura 当前模式补格挡。
  */
   private void planStage(LivingEntity target) {
      if (this.attrFrozen()) {
         this.planRefresh(target);
         return;
      }

      if (mc.player.containerMenu != mc.player.inventoryMenu
         || !this.isEnabled(KillAura.class)
         || this.getModule(KillAura.class).target != target) {
  // KillAura 不打这个目标了：不再为它预备，只保证斧头不留在手里
         this.tickHitAxeBack(target);
         return;
      }

      ArmorBreakerLadder ladder = this.getSwordArr();
      if (this.gappleSwordOnly()) {
         ladder.removeAxes(mc.player.getInventory());
      }

      if (ladder.size == 0) {
         return;
      }

  // 下一 tick 的暴击 = 本 tick C03 的状态（已移动）；之后按同一预测持续
      boolean nextCrit = ArmorBreakerServerModel.predictNextCrit(mc.player, true);
  // 规划从下一 tick 起：out[0] = 本 tick 将发出的 C03 = 客户端当前状态，out[1] 起再移动（与 UpdateEvent 时的情形相同 → moved=false）
      this.loadPlanner(ladder, target, ArmorBreakerServerModel.serverAttr(mc.player), nextCrit, nextCrit, false, true);
      int pick = this.planner.pickStage(this.ladderIndexOfHeld(ladder), this.thLast, this.preTick + 1 - this.thFreshTick, this.preTick + 1 - this.thAcceptTick);
      if (pick < 0) {
         this.tickHitAxeBack(target);
         return;
      }

      ItemStack before = mc.player.getMainHandItem();
      this.rotateClick(ladder.slots[pick]);
      if (mc.player.getMainHandItem() != before) {
         this.spoofTicks = SPOOF_KEEP_TICKS;
         this.afterSwap(true, false);
      }
   }

  /**
  * 吃苹果冻结 attr 时不刷新的那些 tick：attr 和暴击都定死了，手持只决定锋利源。KillAura 的击会在 C02 前自己换，
  * 但 Velocity Grim 每 ~10 tick 一组 5 个 C02 在 KillAura 之前、拿着手里那把发出——冻结期间几乎每个周期一组，
  * 常常以 13.25 之类的中间值开周期，梯子直接少一半（10-23 trace：冻结 tick 里 ~1 组/10 tick）。
  * 所以 C03 前换上"下一 tick 被接受的最小值"那把剑：下一 tick 是新周期就拿最小的，否则拿 &gt; thLast 的最小者，
  * 都没有（本周期打满）也拿最小的等下一周期。只用剑（斧头不能格挡）；结算值和手持相同就不换。
  */
   private void froquietHold(ArmorBreakerLadder ladder, LivingEntity target) {
      float attr = ArmorBreakerServerModel.serverAttr(mc.player);
      boolean crit = ArmorBreakerServerModel.predictCrit(mc.player);
      boolean fresh = this.preTick + 1 - this.thFreshTick >= this.burstInterval.getValue().intValue();
      float floor = fresh ? Float.NEGATIVE_INFINITY : this.thLast;
      int min = -1;
      int climb = -1;
      float minV = Float.MAX_VALUE;
      float climbV = Float.MAX_VALUE;
      for (int k = 0; k < ladder.size; k++) {
         ItemStack stack = mc.player.getInventory().getItem(ladder.slots[k]);
         if (stack == null || isAxe(stack)) {
            continue;
         }

         float v = ArmorBreakerServerModel.predictAmount(attr, crit, stack, target);
         if (v < minV) {
            minV = v;
            min = k;
         }

         if (v > floor && v < climbV) {
            climbV = v;
            climb = k;
         }
      }

      int pick = climb >= 0 ? climb : min;
      ItemStack held = mc.player.getMainHandItem();
      if (pick < 0 || held != null && !isAxe(held)
         && ArmorBreakerServerModel.predictAmount(attr, crit, held, target) == (climb >= 0 ? climbV : minV)) {
         this.tickHitAxeBack(target);
         return;
      }

      this.rotateClick(ladder.slots[pick]);
      if (mc.player.getMainHandItem() != held) {
         this.spoofTicks = SPOOF_KEEP_TICKS;
         this.afterSwap(true, false);
      }
   }

  /**
  * 吃苹果冻结 attr 时（MotionEvent PRE，本 tick C03 进缓存之前）：AutoGapple 开了 ArmorBreaker Attr Refresh 时，
  * 规划器若判"现在换 attr 源更好"，就先换上那把剑（C0E 直接发出），再让 AutoGapple 按原顺序放出最早的一个缓存 C03，
  * 服务端处理它时按新手持刷新 attr。每个免疫周期最多 Attr Refresh Per Cycle 次。不刷新时同旧逻辑：斧头换回剑。
  */
   private void planRefresh(LivingEntity target) {
      if (mc.player.containerMenu != mc.player.inventoryMenu
         || !this.isEnabled(KillAura.class)
         || this.getModule(KillAura.class).target != target) {
         this.tickHitAxeBack(target);
         return;
      }

      ArmorBreakerLadder ladder = this.getSwordArr();
      if (this.gappleSwordOnly()) {
         ladder.removeAxes(mc.player.getInventory());
      }

      if (ladder.size == 0) {
         return;
      }

      AutoGapple gapple = this.getModule(AutoGapple.class);
      if (!this.isEnabled(AutoGapple.class) || gapple.attrRefreshMax() <= 0) {
         this.froquietHold(ladder, target);
         return;
      }

      this.loadPlanner(ladder, target, ArmorBreakerServerModel.serverAttr(mc.player), false, false, false);
      int pick = this.planner.pickStage(this.ladderIndexOfHeld(ladder), this.thLast, this.preTick + 1 - this.thFreshTick, this.preTick + 1 - this.thAcceptTick);
      if (pick < 0 || !this.planner.refresh) {
         this.froquietHold(ladder, target);
         return;
      }

      ItemStack before = mc.player.getMainHandItem();
      this.rotateClick(ladder.slots[pick]);
      if (mc.player.getMainHandItem() != before) {
         this.spoofTicks = SPOOF_KEEP_TICKS;
         this.afterSwap(true, false);
      }

      float from = ArmorBreakerServerModel.serverAttr(mc.player);
      if (gapple.refreshAttr()) {
         this.refreshUsed++;
         if (Debug.on(Debug.Channel.ARMOR_BREAKER)) {
            DebugUtil.sendMessage(String.format("AB refresh attr %.2f -> %.2f (%d/%d this cycle)", from,
               ArmorBreakerServerModel.serverAttr(mc.player), this.refreshUsed, gapple.attrRefreshMax()));
         }
      }
   }

  /**
  * Tick Hit 选锋利源：结算值 &gt; floor 的最小者；同值时比 1 步前瞻——换上它后（它成为下一 tick 的 attr 源）
  * 下一 tick 能被接受的最小结算值，越小越好（越小越能多爬一级）；再同就取 attr 高的。结果写入 dbgPredicted。
  * 例：铁3/钻3/钻5/钻斧5，attr=8 时 11.75 可用铁3 或钻3 打出，选铁3（下一 tick attr=7 还能打 13.25），旧规则选钻3 会直接跳到 14.25。
  */
  /** 斧头不能格挡：先只在剑里挑，没有剑能被接受才用斧（用完 tickHitTick 同 tick 换回剑并补格挡）。 */
   private int thPick(ArmorBreakerLadder ladder, float attr, boolean crit, boolean nextCrit, LivingEntity target, float floor) {
      int pick = this.thPick(ladder, attr, crit, nextCrit, target, floor, false);
      return pick >= 0 ? pick : this.thPick(ladder, attr, crit, nextCrit, target, floor, true);
   }

   private static boolean isAxe(ItemStack stack) {
      return stack != null && InventoryUtil.isAxe(stack);
   }

   private int thPick(ArmorBreakerLadder ladder, float attr, boolean crit, boolean nextCrit, LivingEntity target, float floor, boolean allowAxe) {
      int best = -1;
      float bestAmount = 0.0F;
      float bestNext = 0.0F;
      float bestAttr = 0.0F;
  // attr 冻结：换上的这把不会成为下一 tick 的 attr 源，前瞻按当前 attr / 当前暴击状态算
      boolean frozen = this.attrFrozen();
      for (int k = 0; k < ladder.size; k++) {
         ItemStack stack = mc.player.getInventory().getItem(ladder.slots[k]);
         if (stack == null || !allowAxe && isAxe(stack)) {
            continue;
         }

         float amount = ArmorBreakerServerModel.predictAmount(attr, crit, stack, target);
         if (!(amount > floor)) {
            continue;
         }

         float a = ArmorBreakerLadder.itemAttr(stack);
         if (best >= 0 && amount > bestAmount) {
            continue;
         }

         float next = frozen
            ? this.thNextMin(ladder, attr, crit, amount, target)
            : this.thNextMin(ladder, ArmorBreakerServerModel.withPotions(mc.player, a), nextCrit, amount, target);
         if (best < 0 || amount < bestAmount || next < bestNext || next == bestNext && a > bestAttr) {
            best = k;
            bestAmount = amount;
            bestNext = next;
            bestAttr = a;
         }
      }

      if (best >= 0) {
         this.dbgPredicted = bestAmount;
      }

      return best;
   }

  /** attr 源固定为 attr 时，梯子里任意锋利源能打出的 &gt; floor 的最小结算值（不暴击）；没有返回 +∞。 */
   private float thNextMin(ArmorBreakerLadder ladder, float attr, boolean crit, float floor, LivingEntity target) {
      float min = Float.POSITIVE_INFINITY;
      for (int b = 0; b < ladder.size; b++) {
         ItemStack stack = mc.player.getInventory().getItem(ladder.slots[b]);
         if (stack != null) {
            float v = ArmorBreakerServerModel.predictAmount(attr, crit, stack, target);
            if (v > floor && v < min) {
               min = v;
            }
         }
      }

      return min;
   }

  /**
  * 本 tick 不打（或注定被拒）时，为下一 tick 换 attr 源：对每个候选 attr，算"它 + 梯子任意锋利源"中 &gt; thLast 的最小结算值，
  * 取最小者（同值取 attr 高的）；周期已打满（没有任何组合 &gt; thLast）或下一 tick 是新周期，就换 attr 最低的。
  * 与手持 attr 相同就不发包。
  */
   private void tickHitStage(ArmorBreakerLadder ladder, LivingEntity target, boolean nextCrit) {
      if (this.attrFrozen()) {
  // 下一 tick 的 C03 进缓存，预备改不了 attr，只会白发 C0E；斧头仍换回剑（不能格挡），换 attr 最高的（放包时就是它定格）
         if (isAxe(mc.player.getMainHandItem())) {
            int best = -1;
            float bestAttr = 0.0F;
            for (int k = 0; k < ladder.size; k++) {
               ItemStack stack = mc.player.getInventory().getItem(ladder.slots[k]);
               if (stack != null && !isAxe(stack) && (best < 0 || ArmorBreakerLadder.itemAttr(stack) > bestAttr)) {
                  best = k;
                  bestAttr = ArmorBreakerLadder.itemAttr(stack);
               }
            }

            if (best >= 0) {
               this.rotateClick(ladder.slots[best]);
            }
         }

         return;
      }

      boolean nextFresh = this.preTick + 1 - this.thFreshTick >= this.burstInterval.getValue().intValue();
      int best = -1;
      float bestAmount = 0.0F;
      float bestAttr = 0.0F;
  // 预备（不攻击）只换剑：预备的那把要拿过本 tick 的 C03，斧头拿着 KillAura 就不格挡 → 漏防。
  // 但锋利源可以是斧头（只在打的那一 tick 拿，打完 tickHitAxeBack 同 tick 换回剑）。以前锋利源也排除斧头：
  // 斧头打过一次后 thLast 已是斧头级（如 12.25），剑+剑凑不出更高 → 退回停 attr 最低的石剑，下一 tick 斧头只有 6+6.25
  // 也不够 → 整个周期不再换斧（log：同一周期内这种 tick 占预备的 40%）。换上钻石剑后斧头能打 14.25 再爬一级。
      if (!nextFresh) {
         for (int a = 0; a < ladder.size; a++) {
            ItemStack attrStack = mc.player.getInventory().getItem(ladder.slots[a]);
            if (isAxe(attrStack)) {
               continue;
            }

            float attr = ArmorBreakerServerModel.withPotions(mc.player, ArmorBreakerLadder.itemAttr(attrStack));
            for (int b = 0; b < ladder.size; b++) {
               ItemStack bonusStack = mc.player.getInventory().getItem(ladder.slots[b]);
               if (bonusStack == null) {
                  continue;
               }

               float amount = ArmorBreakerServerModel.predictAmount(attr, nextCrit, bonusStack, target);
               if (amount > this.thLast && (best < 0 || amount < bestAmount || amount == bestAmount && attr > bestAttr)) {
                  best = a;
                  bestAmount = amount;
                  bestAttr = attr;
               }
            }
         }
      }

      if (best < 0) {
         best = this.lowestSwordAttr(ladder);
      }

  // 手里是斧头时即使 attr 相同也要换（铁剑与钻石斧 attr 都是 7）
      ItemStack held = mc.player.getMainHandItem();
      if (best >= 0
         && (isAxe(held) || ArmorBreakerLadder.itemAttr(mc.player.getInventory().getItem(ladder.slots[best])) != ArmorBreakerLadder.itemAttr(held))) {
         this.rotateClick(ladder.slots[best]);
      }
   }

  /**
  * Smart Rung 路径（Tick Hit 没接管时，如吃苹果 + Always Attack）：本 tick 用斧头打完后，C03 之前换回 attr 最低的剑并补格挡，
  * 与 tickHitAxeBack 相同。斧头只在被接受的那一击出现，不再拿到下一次攻击。
  */
   private void smartAxeBack() {
      if (this.lastAttackTick != this.preTick
         || this.usePre()
         || !this.smartRung.get()
         || !isAxe(mc.player.getMainHandItem())
         || mc.player.containerMenu != mc.player.inventoryMenu
         || this.useTickHit() && this.tickHitReady(true)) {
         return;
      }

      ArmorBreakerLadder ladder = this.getSwordArr();
      if (!this.isLadderWeapon(mc.player.getMainHandItem(), false)) {
         return;
      }

      int k = this.lowestSwordAttr(ladder);
      if (k >= 0) {
         ItemStack before = mc.player.getMainHandItem();
         this.rotateClick(ladder.slots[k]);
         if (mc.player.getMainHandItem() != before) {
            this.spoofTicks = SPOOF_KEEP_TICKS;
            this.afterSwap(true, false);
         }
      }
   }

  /**
  * attr 冻结时的新周期首击：本周期能打出的只有 {attr × 暴击 + 各锋利源} 这一组值。首击打 v 后还能按升序追打所有 &gt; v 的值，
  * 总耗损 = max(1,⌊v/4⌋) + Σ 追击差额耗损。"首击挑最小"只在可追级数多时划算；锋利都一样（log：全是锋利 0）时
  * 只有一个值，直接打最高的那把（同 attr 时等价）。挑总耗损最大者，同分取首击更高的（多打血）。
  */
   private int froquietFreshPick(ArmorBreakerLadder ladder, float attr, boolean crit, LivingEntity target) {
      float[] vals = new float[ladder.size];
      int n = 0;
      for (int k = 0; k < ladder.size; k++) {
         ItemStack s = mc.player.getInventory().getItem(ladder.slots[k]);
         if (s != null) {
            vals[n++] = ArmorBreakerServerModel.predictAmount(attr, crit, s, target);
         }
      }

      java.util.Arrays.sort(vals, 0, n);
      int best = -1;
      int bestLoss = -1;
      float bestAmount = 0.0F;
      for (int k = 0; k < ladder.size; k++) {
         ItemStack s = mc.player.getInventory().getItem(ladder.slots[k]);
         if (s == null) {
            continue;
         }

         float v = ArmorBreakerServerModel.predictAmount(attr, crit, s, target);
         int loss = Math.max(1, (int)(v / 4.0F));
         float prev = v;
         for (int i = 0; i < n; i++) {
            if (vals[i] > prev) {
               loss += Math.max(1, (int)((vals[i] - prev) / 4.0F));
               prev = vals[i];
            }
         }

  // 同分：首击高的优先；再同：剑优先（斧头不能格挡）
         if (best < 0 || loss > bestLoss || loss == bestLoss && (v > bestAmount || v == bestAmount && isAxe(mc.player.getInventory().getItem(ladder.slots[best])) && !isAxe(s))) {
            best = k;
            bestLoss = loss;
            bestAmount = v;
         }
      }

      if (best >= 0) {
         this.dbgPredicted = bestAmount;
      }

      return best;
   }

  /** 梯子里 attr 最低的剑；没有剑返回 -1（梯子全是斧就不预备）。 */
   private int lowestSwordAttr(ArmorBreakerLadder ladder) {
      int best = -1;
      float bestAttr = 0.0F;
      for (int k = 0; k < ladder.size; k++) {
         ItemStack stack = mc.player.getInventory().getItem(ladder.slots[k]);
         if (stack == null || isAxe(stack)) {
            continue;
         }

         float a = ArmorBreakerLadder.itemAttr(stack);
         if (best < 0 || a < bestAttr) {
            best = k;
            bestAttr = a;
         }
      }

      return best;
   }

  /**
  * 斧头打完同 tick（MotionEvent PRE，C03 之前）换回剑并按 KillAura 当前模式补格挡（复用 afterSwap 的非攻击路径，
  * 与 Pre Switch / Max Axe Hold Ticks 换回时一样）：服务端本 tick 结束时手里是剑、仍在格挡。
  */
   private void tickHitAxeBack(LivingEntity target) {
      if (!isAxe(mc.player.getMainHandItem()) || mc.player.containerMenu != mc.player.inventoryMenu) {
         return;
      }

      ArmorBreakerLadder ladder = this.getSwordArr();
      ItemStack before = mc.player.getMainHandItem();
      this.tickHitStage(ladder, target, ArmorBreakerServerModel.predictNextCrit(mc.player, true));
      if (mc.player.getMainHandItem() != before) {
         this.spoofTicks = SPOOF_KEEP_TICKS;
         this.afterSwap(true, false);
      }
   }

  /**
  * MotionEvent PRE（本 tick C03 之前）：确认首击 / 超时重开；KillAura 本 tick 没打时自己补一击。
  * 补击条件与 KillAura 一致：它有目标、在攻击距离内、服务端视角看着目标；格挡/使用物品中不补（攻击时格挡会被判）。
  */
   private void tickHitTick() {
      ArmorBreakerServerModel.trackJump(mc.player);
  // 上一次决策的 C02 若被 AutoGapple 等缓存没写出，标记别漏到下一个（如 Velocity 的）C02 上
      ArmorBreakerServerModel.nextOwn = false;
      this.thSyncWireHits();
      LivingEntity t = this.thTarget;
      if (t != null) {
         if (t.hurtTime > this.thLastHurt) {
  // 本端首击的 status 2 在 1 RTT 后（since ≥ 1，多留 1 tick 抖动）到；同 tick（since=0，KillAura 首击刚在 UpdateEvent 发出）
  // 或更晚都不是它引起的
            int since = this.preTick - this.thFreshTick;
            if (since < 1 || since > 2 + Math.max(0, this.ping()) / 50) {
               this.thResync();
            }

            this.thConfirmed = true;
         }

         this.thLastHurt = t.hurtTime;
         int since = this.preTick - this.thFreshTick;
  // 吃苹果攒包时首击按批延后发出，status 2 也跟着晚到，超时重开会误判，暂停
  // （attr 冻结时 C02 直接发出，status 2 照常回来，不用暂停）
         boolean gappleQueue = this.isEnabled(AutoGapple.class) && this.getModule(AutoGapple.class).isEating() && !this.attrFrozen();
         if (!this.thConfirmed && !gappleQueue && since > 2 + Math.max(0, this.ping()) / 50 && since < 10) {
  // 首击被拒（多半早到，服务端还在上个免疫周期）：下一击按新周期重打
            this.thFreshTick = -1000;
            this.thLast = 0.0F;
         }

         if (t.level() != mc.level) {
            this.thReset();
         } else if (t.isRemoved()) {
  // 只丢当前目标；其他目标的周期记录保留（Switch 模式下马上会切回去）
            this.thTarget = null;
            this.thFreshTick = -1000;
            this.thLast = 0.0F;
            this.thConfirmed = false;
         }
      }

      this.tickHitSelf();
  // 不论本 tick 是 KillAura 用斧头打的还是自己补的斧头击：C03 之前换回剑并补格挡（不碰 AutoBlock 本身）
      if (this.thTarget != null && this.tickHitReady(true)) {
         if (this.attrFrozen() && this.getModule(AutoGapple.class).freezeMoveThisTick()
            || this.isEnabled(AutoGapple.class) && this.getModule(AutoGapple.class).freezeWaiting()) {
  // freezeWaiting: AutoGapple is waiting to start an apple (Crit/Aim/Attr Freeze); any of these C03s may become
  // the one that freezes attr, so keep the highest attr sword in hand instead of staging the next attr source
  // 爆发后这一 tick 的 C03 定格下一整口苹果的 attr：只换 attr 最高的剑，不按锋利预备（否则一整口都停在石剑）
            this.beforeAttrFreeze(true);
         } else if (this.tickPlanner.get()) {
  // 规划器：不管本 tick 打没打，C03 前都换上下一 tick 的 attr 源（含斧头换回剑）
            this.planStage(this.thTarget);
         } else {
            this.tickHitAxeBack(this.thTarget);
         }
      }
   }

   private void tickHitSelf() {
      if (this.lastAttackTick == this.preTick || !this.isEnabled(KillAura.class)) {
         return;
      }

      KillAura ka = this.getModule(KillAura.class);
      LivingEntity target = ka.target;
      String gate = target == null ? null
         : !this.tickHitReady() ? "busy (container/blink/eating/scaffold/non-weapon)"
  // 格挡中照常补击，不松开/不重举（AutoBlock 完全交给 KillAura；oldgrim 不查格挡中攻击）；用别的物品（弓、食物等）不补
         : mc.player.isUsingItem() && !mc.player.isBlocking() ? "using item"
         : !ka.canAttackTarget(target) ? "KillAura attack conditions (range/wall/weapon/click/shield/rotation)"
         : "";
      if (gate == null) {
         return;
      }

      if (!gate.isEmpty()) {
         this.dbgSelfReason = gate;
         return;
      }

      try (var ignored = wtf.moonlight.util.player.AuraAttackGuard.begin(target, ka)) {
      if (this.tickHitDecide(target, true)) {
         this.thSelfAttack = true;
         this.climbKbStop();
         try {
  // 与 KillAura 同一条发包路径（Via 下挥手顺序、KeepSprint/击退本地同步都一致）；
  // attr 冻结时同 KillAura 的 Always Attack 一样 NoEvent 直发，否则 C02 会被 AutoGapple 缓存到爆发时去重
            if (this.attrFrozen()) {
               de.florianmichael.viamcp.fixes.AttackOrder.sendFixedAttackNoPacketEvent(mc.player, target);
            } else {
               de.florianmichael.viamcp.fixes.AttackOrder.sendFixedAttack(mc.player, target);
            }
         } finally {
            this.thSelfAttack = false;
            this.climbKbRestore();
         }
      }
      }
   }

   private boolean validatePlannedAttack(LivingEntity target, ItemStack before) {
      KillAura aura = this.getModule(KillAura.class);
      if (aura.isEnabled() && wtf.moonlight.util.player.AuraAttackGuard.isAuraAttack(target) && !aura.canAttackTarget(target)) {
         this.planSkip = true;
         this.thClimbHit = false;
         this.afterSwap(mc.player.getMainHandItem() != before, true);
         return false;
      }
      return true;
   }

  /** 追击前停疾跑（服务端视角在疾跑时才需要）。与 C02 走同一条路径：冻结时 NoEvent 直发，否则正常发（被缓存也和 C02 同序）。 */
   private void climbKbStop() {
      if (!this.climbNoKb.get() || !this.thClimbHit || this.kbStopped || !mc.player.wasSprinting) {
         return;
      }

      ServerboundPlayerCommandPacket stop = new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING);
      if (this.attrFrozen()) {
         this.sendPacketNoEvent(stop);
      } else {
         this.sendPacket(stop);
      }

      this.kbStopped = true;
   }

  /** 本 tick C03 之前把服务端疾跑恢复（客户端 serverSprintState 一直没变，onUpdateWalkingPlayer 不会自己补）。 */
   private void climbKbRestore() {
      if (!this.kbStopped) {
         return;
      }

      this.kbStopped = false;
      ServerboundPlayerCommandPacket start = new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING);
      if (this.attrFrozen()) {
         this.sendPacketNoEvent(start);
      } else {
         this.sendPacket(start);
      }
   }

  /** Debug：服务端只在暴击被接受时广播 S0B(animation=4)（Player.attackTargetEntityWithCurrentItem → onCriticalHit）。netty 线程。 */
   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING
         && event.getPacket() instanceof net.minecraft.network.protocol.game.ClientboundDamageEventPacket status
         && mc.player != null
         && status.entityId() == mc.player.getId()) {
  // 自己被新周期首击打中（Knockback Forecast：紧跟着的 S12 才算击退）
         ArmorBreakerServerModel.onSelfHurtPacket();
      }

      if (Debug.on(Debug.Channel.ARMOR_BREAKER)
         && event.getState() == PacketEvent.State.INCOMING
         && event.getPacket() instanceof ClientboundAnimatePacket anim
         && anim.getAction() == ClientboundAnimatePacket.CRITICAL_HIT
         && anim.getId() == this.dbgCritTargetId) {
         this.dbgCritServer++;
      }
   }

  /** 主线程，S12 即将 setVelocity。 */
   @EventTarget
   public void onVelocity(wtf.moonlight.events.player.VelocityEvent event) {
      ArmorBreakerServerModel.onSelfVelocity();
   }

  /** Debug：每 2 秒对账一次（服务端回执晚 1 RTT，所以看累计值的差，不逐击对齐）。其他玩家打同一目标的暴击也会被算进 server。 */
   private void debugCritTick() {
      if (!Debug.on(Debug.Channel.ARMOR_BREAKER) || this.preTick - this.dbgCritTick < 40) {
         return;
      }

      this.dbgCritTick = this.preTick;
      int server = this.dbgCritServer;
      if (this.dbgCritPred > 0 || server > 0) {
         DebugUtil.sendMessage(String.format("AB crit check 2s: predicted=%d server=%d kb=%d/%d block fix=%d grim cancel=%d/%d miss=%d%s", this.dbgCritPred, server,
            ArmorBreakerServerModel.dbgKbOnTime, ArmorBreakerServerModel.dbgKb, this.dbgBlockFix,
            ArmorBreakerGrimReach.dbgCancel, ArmorBreakerGrimReach.dbgAttacks, ArmorBreakerGrimReach.dbgMiss,
            this.dbgSelfReason == null ? "" : " | self idle: " + this.dbgSelfReason));
      }

      ArmorBreakerGrimReach.dbgCancel = 0;
      ArmorBreakerGrimReach.dbgAttacks = 0;
      ArmorBreakerGrimReach.dbgMiss = 0;

      this.dbgBlockFix = 0;
      ArmorBreakerServerModel.dbgKb = 0;
      ArmorBreakerServerModel.dbgKbOnTime = 0;
      this.dbgCritPred = 0;
      this.dbgCritServer = 0;
      this.dbgSelfReason = null;
   }

  /** 目标单件护甲（取耗损最大的那件）当前 itemDamage；没有护甲返回 -1。服务端每次耐久变化都会广播 S04。 */
   private static int armorDamage(LivingEntity target) {
      int best = -1;
      for (int i = 1; i <= 4; i++) {
         ItemStack armor = InventoryUtil.equipment(target, i);
         if (armor != null && armor.isDamageableItem()) {
            best = Math.max(best, armor.getDamageValue());
         }
      }

      return best;
   }

  /** Debug：Burst 首击后约 1 RTT + 3 tick，对比该周期计划的每件护甲耗损和 S04 回显的实际耗损。 */
   private void burstVerify(LivingEntity t) {
      if (this.verifyBase < 0 || this.preTick - this.verifyTick < 3 + Math.max(0, this.ping()) / 50) {
         return;
      }

      int now = armorDamage(t);
      if (now >= 0) {
  // Unbreaking 期望修正：护甲每点保留 0.6 + 0.4/(L+1)（III 级 0.7），按目标各件平均
         double keep = ArmorBreakerCalib.keepSum(t);
         int pieces = 0;
         for (int i = 1; i <= 4; i++) {
            ItemStack a = InventoryUtil.equipment(t, i);
            if (a != null && a.isDamageableItem()) {
               pieces++;
            }
         }

         DebugUtil.sendMessage(String.format("AB burst verify planned=%d expected=%.1f actual=%d (%s)", this.verifyPlanned,
            pieces == 0 ? 0.0 : this.verifyPlanned * keep / pieces, now - this.verifyBase, ArmorBreakerCalib.NAMES[this.burstArm]));
      }

      this.verifyBase = -1;
   }

  /** MotionEvent PRE：目标 hurtTime 上跳 = 收到 status 2 = 服务端接受了新周期首击；超时未确认视为被拒，下次攻击重开。 */
   private void burstTick() {
      LivingEntity t = this.burster.target;
      if (t == null) {
         return;
      }

      if (t.hurtTime > this.lastTargetHurt) {
         this.burstConfirmed = true;
      }

      this.lastTargetHurt = t.hurtTime;
      this.burstVerify(t);
      int since = this.preTick - this.burster.freshTick;
      int ping = Math.max(0, this.ping());
      if (!this.burstConfirmed && since > 2 + ping / 50 && since < 10) {
  // 首击被拒（多半是早到 1 tick，服务端还在上个周期）：下一击按新周期重打
         this.burster.freshTick = -1000;
         this.burster.last = 0.0F;
         if (Debug.on(Debug.Channel.ARMOR_BREAKER)) {
            DebugUtil.sendMessage("AB burst fresh not confirmed -> retry");
         }
      }

      if (t.isRemoved() || t.level() != mc.level || this.preTick - this.lastAttackTick > PRE_IDLE_TICKS) {
         this.burster.reset();
         this.calib.dropCycle();
      }
   }

  /**
  * 在梯子里挑预测结算值 &gt; floor 的最小者（同值取 attr 高的）；没有返回 -1。结果的预测值写入 dbgPredicted。
  */
   private int smartPick(ArmorBreakerLadder ladder, float attr, boolean crit, LivingEntity target, float floor) {
      int best = -1;
      float bestAmount = 0.0F;
      float bestAttr = 0.0F;

      for (int k = 0; k < ladder.size; k++) {
         ItemStack stack = mc.player.getInventory().getItem(ladder.slots[k]);
         if (stack == null) {
            continue;
         }

         float amount = ArmorBreakerServerModel.predictAmount(attr, crit, stack, target);
         if (!(amount > floor)) {
            continue;
         }

         float a = ArmorBreakerLadder.itemAttr(stack);
         if (best < 0 || amount < bestAmount || amount == bestAmount && a > bestAttr) {
            best = k;
            bestAmount = amount;
            bestAttr = a;
         }
      }

      if (best >= 0) {
         this.dbgPredicted = bestAmount;
      }

      return best;
   }

   private int lowestAttr(ArmorBreakerLadder ladder) {
      int best = -1;
      float bestAttr = 0.0F;

      for (int k = 0; k < ladder.size; k++) {
         float a = ArmorBreakerLadder.itemAttr(mc.player.getInventory().getItem(ladder.slots[k]));
         if (best < 0 || a < bestAttr) {
            best = k;
            bestAttr = a;
         }
      }

      return best;
   }

   private boolean usePre() {
      return this.preSwitch.get() || this.timingMode.is("Auto") && this.autoStage == 2;
   }

   private boolean useLagGuard() {
      return !this.preSwitch.get() && (this.timingMode.is("Lag Guard") || this.timingMode.is("Auto") && this.autoStage == 1);
   }

  /** Auto 档位：<100ms Classic，100–200ms Lag Guard，>=200ms Pre Switch；±10/±20ms 滞回，避免 ping 抖动来回切。 */
   private void updateAutoStage() {
      int ping = this.ping();
      if (ping < 0) {
         return;
      }

      int stage = this.autoStage;
      if (stage < 2 && ping >= 220) {
         stage = 2;
      } else if (stage == 2 && ping < 180) {
         stage = ping >= 90 ? 1 : 0;
      } else if (stage == 0 && ping >= 110) {
         stage = 1;
      } else if (stage == 1 && ping < 90) {
         stage = 0;
      }

      if (stage == 2 && this.includeAxe.get() && this.blinkSwitchAxe.get()) {
  // Pre Switch 路径不支持 Blink Switch Axe：用户开着它就不自动切到 Pre
         stage = 1;
      }

      if (stage != this.autoStage) {
         this.autoStage = stage;
  // 换档时周期状态重新起算，避免旧路径/Pre 路径的计数互相串
         selectCount = 0;
         this.preTarget = null;
         if (Debug.on(Debug.Channel.ARMOR_BREAKER)) {
            DebugUtil.sendMessage("ArmorBreaker timing -> " + (stage == 0 ? "Classic" : stage == 1 ? "Lag Guard" : "Pre Switch") + " (ping " + ping + "ms)");
         }
      }
   }

   private int ping() {
      if (mc.getConnection() == null) {
         return -1;
      }

      PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
      return info == null ? -1 : info.getLatency();
   }

  /** Debug：不轮换的原因，只在原因变化时输出一次，避免刷屏。 */
   private void debugReason(String reason) {
      if (Debug.on(Debug.Channel.ARMOR_BREAKER) && !reason.equals(this.dbgReason)) {
         this.dbgReason = reason;
         DebugUtil.sendMessage("ArmorBreaker idle: " + reason);
      }
   }

   private void debugAttack(Entity target, String mode, int rung) {
      if (!Debug.on(Debug.Channel.ARMOR_BREAKER)) {
         return;
      }

      this.dbgAttacks++;
      ItemStack held = mc.player.getMainHandItem();
      int targetHurt = target instanceof LivingEntity living ? living.hurtTime : -1;
      DebugUtil.sendMessage(
         String.format(
            "AB t=%d gap=%d %s rung=%d/%d held=%s hurt=%d ping=%d",
            this.preTick,
            this.lastAttackGap,
            mode,
            rung,
            this.ladder.size,
            held == null ? "-" : held.getDisplayName() + "+" + InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(16), held),
            targetHurt,
            this.ping()
         )
            + (mode.endsWith("+Smart")
               ? String.format(" %s pred=%.2f last=%.2f crit=%s attr=%.2f", this.dbgAction, this.dbgPredicted, this.smartLast, this.dbgCrit,
                  ArmorBreakerServerModel.serverAttr(mc.player))
               : "")
      );
   }

  /** Debug：服务端每次护甲耐久变化都会广播 S04（LivingEntity.onUpdate 装备比对），这里读到的就是目标真实耐久。 */
  /** 目标在格挡：1.8 剑格挡（经 Via 也可能显示成副手盾）或真盾。 */
   static boolean targetBlocking(LivingEntity target) {
      return target != null && (wtf.moonlight.util.LegacyCombat.isSwordBlocking(target, target.getMainHandItem()) || target.isBlocking());
   }

   private void debugArmorTick() {
      if (!Debug.on(Debug.Channel.ARMOR_BREAKER)) {
         this.dbgTarget = null;
         ArmorBreakerDebugStats.enabled = false;
         return;
      }

      LivingEntity target = this.lastTarget instanceof LivingEntity living && !living.isRemoved() && living.level() == mc.level ? living : null;
      if (target == null || this.preTick - this.lastAttackTick > PRE_IDLE_TICKS) {
         this.dbgTarget = null;
         ArmorBreakerDebugStats.enabled = false;
         return;
      }

      ArmorBreakerDebugStats.targetId = target.getId();
      ArmorBreakerDebugStats.enabled = true;
      ArmorBreakerDebugStats.tick(targetBlocking(target));

      int damage = 0;
      int pieces = 0;

      for (int i = 1; i <= 4; i++) {
         ItemStack armor = InventoryUtil.equipment(target, i);
         if (armor != null && armor.isDamageableItem()) {
            damage += armor.getDamageValue();
            pieces++;
         }
      }

      if (target != this.dbgTarget || pieces != this.dbgPieces || damage < this.dbgBaseDamage) {
  // 换目标 / 换装 / 修甲：重新起算
         this.dbgTarget = target;
         this.dbgPieces = pieces;
         this.dbgBaseDamage = damage;
         this.dbgStartTick = this.preTick;
         this.dbgAttacks = 0;
         this.dbgWinDamage = damage;
         ArmorBreakerDebugStats.reset();
         return;
      }

      int elapsed = this.preTick - this.dbgStartTick;
      if (elapsed > 0 && elapsed % 40 == 0 && pieces > 0) {
         float perPieceSec = (damage - this.dbgBaseDamage) / (float)pieces / (elapsed / 20.0F);
         DebugUtil.sendMessage(String.format("AB armor %.2f dur/s/piece over %.1fs, %d attacks", perPieceSec, elapsed / 20.0F, this.dbgAttacks));
  // 这 2 秒：实际扣的耐久（每件）对比被接受的击按"不格挡 / 格挡"两种公式应扣的
         DebugUtil.sendMessage(ArmorBreakerDebugStats.drain((damage - this.dbgWinDamage) / (float)pieces));
         this.dbgWinDamage = damage;
      }
   }

  /**
  * 换手后与 KillAura AutoBlock 同步。服务端处理换手（C0E mode 2）后，下一次 onUpdate 发现
  * itemInUse != 当前手持就会清掉格挡；但 KillAura 的 isBlocking 仍为 true，block() 认为已经在格挡、不再发 C08，
  * 于是一直不格挡（NCP / Blink 模式最明显；手持斧头时 block() 拒绝，isBlocking 也不会复位）。
  *
  * @param changed  这次确实换了手持
  * @param attackPath 在攻击事件里换的：本 tick KillAura 的 postAttack 随后会按自己的模式重新格挡，这里只复位状态，
  *  不抢在 C02 前面发 C08（攻击时格挡会被判）；非攻击路径（Pre Switch / 斧头超时换回）没有后续 postAttack，直接补格挡
  */
   private void afterSwap(boolean changed, boolean attackPath) {
      KillAura ka = this.getModule(KillAura.class);
      boolean kaManaged = this.isEnabled(KillAura.class) && !ka.autoBlock.is("None") && ka.target != null;
      if (!kaManaged) {
  // Switch Force Block 也只在"该格挡"时补：手里是剑、KillAura 有目标且在格挡距离内。
  // 以前每次换武器都发 C08（换成斧头、没目标、目标在格挡距离外也发），等于乱格挡
         if (this.forceBlock.get() && this.isEnabled(KillAura.class) && ka.target != null && ka.shouldBlock()) {
            this.sendForceBlock();
         }

         return;
      }

  // KillAura 在管格挡时由它的状态机负责，Switch Force Block 不再额外发 C08（否则重复格挡、isBlocking 与服务端不同步）
      if (!changed) {
         return;
      }

      if (ka.autoBlock.is("HYT")) {
  // HYT 靠按住右键格挡：清掉右键冷却，下一 tick 立即重新使用
         mc.rightClickDelay = 0;
         return;
      }

      ka.isBlocking = false;
      if (!attackPath && !ka.autoBlock.is("Blink") && !ka.autoBlock.is("Release") && ka.shouldBlock()) {
         ka.block(ka.autoBlock.is("Interact") || ka.interact.get());
      }
   }

  /**
  * 漏防兜底（MotionEvent PRE，本 tick 所有换手之后、C03 之前）：本 tick 换过手持却还没有格挡包写出，就补一个。
  * 服务端处理 C03 时 itemInUse != 手持会清掉格挡；以前假定"KillAura 本 tick 的 postAttack 会重新格挡"，但 Tick Hit 自己补的击
  * （KillAura 本 tick 不打）、Velocity 5 连前的换手（收 S12 / TickEvent）都没有后续 postAttack，要等到 KillAura 下一次攻击才补回。
  * 只管 KillAura 自己按攻击节奏格挡的模式（Vanilla / NCP / Interact）；Blink / Release / HYT 有自己的节奏，不插手。
  */
   private void settleBlock() {
      if (!ArmorBreakerServerModel.blockOwed) {
         return;
      }

      ArmorBreakerServerModel.blockOwed = false;
      KillAura ka = this.getModule(KillAura.class);
      if (!this.isEnabled(KillAura.class)
         || ka.target == null
         || !(ka.autoBlock.is("Vanilla") || ka.autoBlock.is("NCP") || ka.autoBlock.is("Interact"))
         || !ka.shouldBlock()) {
         return;
      }

      ka.isBlocking = false;
      ka.block(ka.autoBlock.is("Interact") || ka.interact.get());
      this.dbgBlockFix++;
   }

  /** No Auto Gapple → Only Sword When Gapple 生效中（AutoGapple 开着）：不换斧，只在剑之间轮换。子选项只在父选项开启时有效。 */
   private boolean gappleSwordOnly() {
      return this.noGapple.get() && this.onlySwordWhenGapple.get() && this.isEnabled(AutoGapple.class);
   }

   private void sendForceBlock() {
      if (((KillAura)this.getModule(KillAura.class)).via.get()) {
         PlayerUtil.sendViaC08(mc.player.getMainHandItem());
      } else {
         this.sendPacket(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
      }
   }

  /**
  * Pre Switch 的攻击记账（不发包）。服务端免疫：首击后 hurtResistantTime=20，>10 期间只有更高伤害能结算差额
  * （LivingEntity.attackEntityFrom）。本端 C02 间隔 >= 10 tick 时服务端必然已出免疫窗口，记为新周期首击。
  */
   private void onPreSwitchAttack(Entity target) {
      if (target != this.preTarget) {
         this.preTarget = target;
         this.preFreshTick = this.preTick - 10;
      }

      this.preLastAttackTick = this.preTick;
      if (this.preTick - this.preFreshTick >= 10) {
         this.preFreshTick = this.preTick;
         this.preRung = 1;
  // 新免疫周期开始 = 新一轮轮换：超时锁到此释放（同周期内后续攻击不释放，否则会"预换斧→超时→又预换斧"）
         this.axeHoldLock = false;
      } else {
         this.preRung++;
      }
   }

  /**
  * MotionEvent PRE 在本 tick 的 C03 之前触发（LocalPlayer.onUpdateWalkingPlayer）。服务端按序处理
  * C0E（换手）→ C03（onUpdateEntity 刷新 attackDamage 属性），所以下一 tick 的 C02 用的是新武器的完整伤害。
  */
   @EventTarget
   public void onMotion(MotionEvent event) {

      if (!event.isPre()) {
         return;
      }

  // KillAura 的追击在 UpdateEvent 停了疾跑：C03 之前恢复（self 补击在 tickHitSelf 里自己恢复）
      this.climbKbRestore();
      if (this.usePre() && !this.useTickHit()) {
         this.preSwitchTick();
      }

      if (this.useTickHit()) {
         this.tickHitTick();
      }

      this.smartAxeBack();

  // 放在 Pre Switch / Tick Hit 之后：本 tick 不管哪条路径换上了斧头，都在同一个 C03 之前完成计时/换回
      this.limitAxeHold();
      if (this.burst.get()) {
         this.burstTick();
      }

      this.settleBlock();
      this.debugArmorTick();
  // 逐包追踪（EdMoonlight/ab-trace）：Debug + Trace Log 都开才写，且只在有战斗目标时写
      ArmorBreakerTrace.enabled = Debug.on(Debug.Channel.ARMOR_BREAKER) && Debug.on(Debug.Channel.ARMOR_BREAKER_TRACE);
      LivingEntity traceTarget = this.thTarget != null ? this.thTarget
         : this.lastTarget instanceof LivingEntity l && this.preTick - this.lastAttackTick <= PRE_IDLE_TICKS ? l : null;
      ArmorBreakerTrace.targetId = traceTarget == null ? -1 : traceTarget.getId();
      ArmorBreakerTrace.tick(this.preTick + 1, this.ping(), traceTarget);
      if (this.useTickHit()) {
         this.debugCritTick();
      }

      if (this.preTick - this.lastAttackTick > PRE_IDLE_TICKS) {
  // 脱战：放掉实体引用（换世界后不残留旧实体）
         this.lastTarget = null;
         this.classicTarget = null;
      }

      this.preTick++;
      ArmorBreakerServerModel.wireTick = this.preTick;
   }

   private void preSwitchTick() {
      if (this.preTarget == null || this.preTick - this.preLastAttackTick > PRE_IDLE_TICKS) {
         this.preTarget = null;
  // 脱战 / 目标丢失：超时锁释放
         this.axeHoldLock = false;
         return;
      }

      if (this.gappleSwordOnly() || mc.player.containerMenu != mc.player.inventoryMenu) {
         return;
      }

      ArmorBreakerLadder sorted_multi_sword = this.getSwordArr();
      if (sorted_multi_sword.size == 0) {
         return;
      }

  // 与旧逻辑相同的门控：手里拿的不是梯子里的武器（金苹果/鱼竿/方块等）就不动
      ItemStack held = mc.player.getMainHandItem();
      if (held != null && !this.isLadderWeapon(held, false)) {
         return;
      }

  // 下一 tick 的攻击若是新周期首击，换回最低级；否则换到下一级（到顶后保持最强）
      int want = this.preTick + 1 - this.preFreshTick >= 10 ? 0 : Math.min(this.preRung, sorted_multi_sword.size - 1);
      ItemStack wantStack = mc.player.getInventory().getItem(sorted_multi_sword.slots[want]);
      if (wantStack == held) {
         return;
      }

      if (wantStack != null && InventoryUtil.isAxe(wantStack) && this.maxAxeHoldTicks.getValue() > 0.0F) {
  // 超时锁：本轮已因超时换下斧头，新周期/脱战之前不再预换斧
         if (this.axeHoldLock) {
            return;
         }

  // 上一攻击间隔已超过 N：预换上去的斧头在下一击前必然超时，换上又换下只是来回闪
         if (this.lastAttackGap > this.maxAxeHoldTicks.getValue().intValue()) {
            return;
         }
      }

      this.spoofTicks = SPOOF_KEEP_TICKS;
      swapClick(this.slot(sorted_multi_sword.slots[want]));
      this.afterSwap(mc.player.getMainHandItem() != held, false);
   }

  /**
  * 轮换会用到的所有武器槽位（0..35），给 InvManager 当保留名单。不按 keepTop 裁：自动梯子长度随攻击间隔变化，
  * 裁了保留名单就会忽大忽小，刚被裁掉的武器会被丢掉。用新的梯子实例，不动 {@link #ladder}。
  */
   public java.util.Set<Integer> ladderSlots() {
      ArmorBreakerLadder l = this.protectionLadder;
      l.build(
         mc.player.getInventory(),
         this.includeAxe.get(),
         this.keepEqualScoreWeapons.get(),
         this.onlyDiamondAxe.get(),
         this.minSharpness.getValue(),
         this.usePre() || this.smartRung.get()
      );
      java.util.Set<Integer> slots = new java.util.HashSet<>();
      for (int k = 0; k < l.size; k++) {
         slots.add(l.slots[k]);
      }

      return slots;
   }

  /** 复用同一个梯子实例（主线程单线程使用），每次调用重建内容；等价性见 ArmorBreakerLadder。 */
   private ArmorBreakerLadder getSwordArr() {
      this.ladder
         .build(
            mc.player.getInventory(),
            this.includeAxe.get(),
            this.keepEqualScoreWeapons.get(),
            this.onlyDiamondAxe.get(),
            this.minSharpness.getValue(),
  // Smart Rung 也按服务端伤害排序：keepTop 裁掉的必须是真正结算值低的（旧评分斧 +100 会把斧头当成最强）
            this.usePre() || this.smartRung.get()
         );
      int limit = this.maxLadderSize.getValue().intValue();
  // Tick Hit 每 tick 都能补一击，一个窗口能打满 10 次：不按 KillAura 攻击间隔裁梯子
      if (limit <= 0 && this.autoLadderSize.get() && this.gapEma > 0.0F && !this.useTickHit()) {
  // 一个免疫窗口（服务端 hurtResistantTime 20→10，10 tick）内能打出的次数；多余的低级永远到不了顶级
         limit = Math.max(1, Math.min(9, (int)Math.ceil(10.0F / this.gapEma - 0.05F)));
      }

      this.ladder.keepTop(limit);
      return this.ladder;
   }

   private int slot(int slot) {
      if (slot >= 36) {
         return 8 - (slot - 36);
      } else {
         return slot < 9 ? slot + 36 : slot;
      }
   }

   private void switchToBestSword() {
  // Filter axes first: a size limit that retained only axes used to hide every fallback sword.
      ArmorBreakerLadder sorted_multi_sword = this.swordLadder;
      sorted_multi_sword.build(mc.player.getInventory(), false, false, false, 0, this.usePre() || this.smartRung.get());
      if (sorted_multi_sword.size != 0) {
         this.spoofTicks = SPOOF_KEEP_TICKS;
         ItemStack before = mc.player.getMainHandItem();
         swapClick(this.slot(sorted_multi_sword.slots[sorted_multi_sword.size - 1]));
  // 换回剑后与 KillAura 格挡同步（Vanilla 吃苹果期间 block() 会直接补格挡，其他模式吃完后 KillAura 自然重新格挡）
         this.afterSwap(mc.player.getMainHandItem() != before, false);
      }
   }

  /** 背包（含热键栏）里评分最高的剑，没有剑时返回 null。 */
   private ItemStack getBestSwordStack() {
      ItemStack best = null;
      float bestScore = -1.0F;

      for (int i = 0; i < 36; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         float score = calculateWeaponScore(stack);
         if (score > bestScore) {
            bestScore = score;
            best = stack;
         }
      }

      return best;
   }

   private static float swordDamage(ItemStack stack) {
      float damage = 1.0F;
      net.minecraft.world.item.component.ItemAttributeModifiers modifiers = stack.get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS);
      if (modifiers != null) {
         for (net.minecraft.world.item.component.ItemAttributeModifiers.Entry entry : modifiers.modifiers()) {
            if (entry.attribute().is(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)) {
               damage += (float)entry.modifier().amount();
            }
         }
      }

      return damage;
   }

   public static float calculateWeaponScore(ItemStack stack) {
      if (stack != null && InventoryUtil.isSword(stack)) {
         float score = 0.0F;
  // 1.8 ItemSword.getDamageVsEntity() = 4 + material damage = 1.21 attack damage modifier + 1
         score += swordDamage(stack);
         int sharpness = InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(16), stack);
         return score + sharpness * 1.25F;
      } else {
         return -1.0F;
      }
   }
}
