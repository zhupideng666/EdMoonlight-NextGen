package wtf.moonlight.module.impl.combat;

import java.util.Arrays;

/**
 * Tick Hit 的滚动规划器（纯 Java，不依赖 MC，bench 直接复用）。
 *
 * <p>服务端模型：tick t 的 C02 结算 = attr(tick t-1 结束时的手持) × 暴击 + 锋利(打的那把)；免疫窗口 interval tick，
 * 窗口内只结算 &gt; lastDamage 的差额；护甲每件耗损 max(1, ⌊x/4⌋)（目标格挡时 x = (1+差额)/2）。</p>
 *
 * <p>每个 tick 有两次换手机会：攻击前换锋利源（打的那把），攻击后、C03 前换 attr 源（下一 tick 的 attr，只用剑）。
 * 以前的贪心只在"不打"的 tick 换 attr 源 → 打过的 tick 下一击 attr 被锁在打的那把上，常一步跳到梯子顶。
 * 这里对"20 tick"做 DP（状态 = tick、attr、距首击 tick 数、lastDamage），每 tick 重算只执行第一步。
 * 暴击：本 tick 已知，下一 tick 起按预测持续 CRIT_RUN tick。</p>
 *
 * <p>只在主线程使用，非线程安全；数组复用，不分配。</p>
 */
final class ArmorBreakerPlanner {
   static final int MAX_ITEMS = 36;
   private static final int UNSET = Integer.MIN_VALUE;
  /** 跳劈：下一 tick 暴击时，之后 CRIT_RUN-1 tick 也按暴击算（下落段通常连续数 tick；只看 1 tick 时 bench 里比旧贪心差 2–3%）。 */
   private static final int CRIT_RUN = 3;

  // ---- 输入 ----
   final float[] attr = new float[MAX_ITEMS];
   final float[] bonus = new float[MAX_ITEMS];
   final boolean[] sword = new boolean[MAX_ITEMS];
   int n;
   int interval = 10;
   int horizon = 20;
  /**
  * 服务端两次被接受的击之间至少隔几个客户端 tick（1 = 原版 20 TPS，每 tick 都能结算）。
  * 10-22 trace：mc.weipuyun.fun 被接受的击间隔几乎全是偶数 tick、服务端回包以 100ms 成簇 → 2。
  */
   int hitGap = 1;
  /**
  * 每 tick 折扣：有限视野下"等一 tick 再开周期"看起来不花钱（两种都能在视野内塞下两个周期），
  * 实际会把之后所有收益推迟。按 0.95/tick 折扣后，推迟只在多拿 &gt;5% 时才值得。
  */
   private static final int[] WEIGHT = new int[64];

   static {
      double w = 10000.0;
      for (int t = 0; t < WEIGHT.length; t++) {
         WEIGHT[t] = (int)Math.round(w);
         w *= 0.95;
      }
   }
   boolean critNow;
   boolean critNext;
  /**
  * 暴击预报（可选）：critPlan[t] = 规划第 t tick 的 C02 会不会暴击（按竖直物理推出的整段跳跃轨迹）。
  * critPlanLen &gt; 0 时取代 critNow/critNext + CRIT_RUN 的粗估——周期从地面开始、落地前那几 tick 正好暴击时，
  * 能先爬不暴击的 5/6/7/8 再接暴击的 9/10.5/12（一个周期 7–9 级），反过来只有 4–5 级。
  */
   final boolean[] critPlan = new boolean[64];
   int critPlanLen;
  /** pickHit(forced) 时允许"不打"（调用方取消 KillAura 这一击），用来推迟周期首击、让周期对准下落段。 */
   boolean allowSkip;
  /** 跳过首击的门槛：推迟开周期的规划值要比"现在打"高出这么多（比例）才跳。20 tick 视野看不到之后的相位漂移，
  * 裸比较（0）会跳过头：CritAlignSim 里有斧头的背包 -6%；0.04 时所有场景都不低于不跳。 */
   double skipMargin = 0.04;
   boolean blocking;
  /** attr 冻结（AutoGapple 吃苹果 + Always Attack）：整个规划期 attr 固定为当前值，不换 attr 源。 */
   boolean frozen;
  /**
  * 冻结时每个免疫周期可刷新 attr 的次数（AutoGapple ArmorBreaker Attr Refresh：提前放一个缓存 C03）。
  * 0 = 不能刷新（旧行为）。刷新 = 换上另一把剑当 attr 源，次数用完就停在当前 attr 直到新周期。
  */
   int refreshMax;
  /** 本周期还剩几次刷新（当前这一刻；新周期首击会重置为 refreshMax）。 */
   int refreshLeft;
  /**
  * 周期最后一 tick（距首击 interval-1）的击被服务端当成新周期首击的概率。目标的免疫计时按目标自己的 C03 递减，
  * 两边包到达有抖动 → 本端看来周期有时只有 9 tick（10-26 trace：服务端 status 2 间隔 9/10/11）。
  * 那一 tick 打梯子顶时，服务端以它开新周期，之后 ≤ 它的追击全被拒（该场把顶放在最后一 tick 的周期回执数约为其他周期的一半）。
  * 0 = 旧模型（窗口精确 interval tick）。
  */
   double edgeRisk;

  // ---- 输出 ----
  /** pickHit 选中那把的预测结算值。 */
   float predicted;
  /** pickHit 选中那把预计被服务端接受（gain &gt; 0）。 */
   boolean accepted;
  /** pickHit(forced) 选择不打（allowSkip 时）。 */
   boolean skip;
  /** pickStage 在冻结 + 可刷新时选了换 attr 源（调用方换手后要让 AutoGapple 放一个 C03）。 */
   boolean refresh;

  // ---- 内部 ----
   private final float[] attrs = new float[MAX_ITEMS + 1];
   private int attrCount;
  /** attr 源候选（attrs 下标）：有剑时只用剑的 attr，否则用全部武器。 */
   private final int[] srcIds = new int[MAX_ITEMS + 1];
   private int srcCount;
   private float[] vals = new float[64];
   private int valCount;
   private int[] memoV = new int[0];
   private int[] stampV = new int[0];
   private int[] memoW = new int[0];
   private int[] stampW = new int[0];
   private int stamp;
   private int curAttrId;
   private int dimS;
   private int dimG;
  /** 冻结刷新状态维度（refreshMax + 1；不冻结时 1）。value 的 x 参数 = attr 下标 × dimR + 剩余刷新次数。 */
   private int dimR = 1;

  /** 清空物品列表（随后 add，再调用 prepare）。 */
   void clear() {
      this.n = 0;
   }

   void add(float itemAttr, float itemBonus, boolean isSword) {
      this.attr[this.n] = itemAttr;
      this.bonus[this.n] = itemBonus;
      this.sword[this.n] = isSword;
      this.n++;
   }

  /** 与 ArmorBreakerServerModel.predictAmount 同一公式、同一浮点运算顺序（保证与 vals 里的值逐位相等）。 */
   static float amount(float a, boolean crit, float b) {
      return (crit && a > 0.0F ? a * 1.5F : a) + b;
   }

   private int loss(float d) {
      float x = this.blocking ? (1.0F + d) * 0.5F : d;
      return Math.max(1, (int)(x / 4.0F));
   }

   private boolean critAt(int t) {
      if (this.critPlanLen > 0) {
         return t < this.critPlanLen && this.critPlan[t];
      }

      return t == 0 ? this.critNow : t <= CRIT_RUN && this.critNext;
   }

  /**
  * 每次决策前调用：建 attr 表、lastDamage 取值表，作废缓存。
  * @param curAttr 服务端当前 attr（上一个 C03 的手持，含药水）
  * @param ld  本周期最高结算值（Float.MAX_VALUE = 未知，按打满处理）
  */
   void prepare(float curAttr, float ld) {
      this.attrCount = 0;
      this.srcCount = 0;
      boolean anySword = false;
      for (int i = 0; i < this.n; i++) {
         anySword |= this.sword[i];
      }

      for (int i = 0; i < this.n; i++) {
         if (!anySword || this.sword[i]) {
            int id = this.attrId(this.attr[i], true);
            boolean dup = false;
            for (int k = 0; k < this.srcCount; k++) {
               dup |= this.srcIds[k] == id;
            }

            if (!dup) {
               this.srcIds[this.srcCount++] = id;
            }
         }
      }

      this.curAttrId = this.attrId(curAttr, true);

  // lastDamage 可能的取值：初始 ld + 所有 attr × {不暴击, 暴击} + 锋利 组合
      int cap = 1 + this.attrCount * 2 * Math.max(1, this.n);
      if (this.vals.length < cap) {
         this.vals = new float[cap];
      }

      this.valCount = 0;
      this.vals[this.valCount++] = ld;
      for (int a = 0; a < this.attrCount; a++) {
         for (int i = 0; i < this.n; i++) {
            this.vals[this.valCount++] = amount(this.attrs[a], false, this.bonus[i]);
            this.vals[this.valCount++] = amount(this.attrs[a], true, this.bonus[i]);
         }
      }

      Arrays.sort(this.vals, 0, this.valCount);
      int w = 0;
      for (int i = 0; i < this.valCount; i++) {
         if (w == 0 || Float.compare(this.vals[w - 1], this.vals[i]) != 0) {
            this.vals[w++] = this.vals[i];
         }
      }

      this.valCount = w;
      this.dimS = this.interval + 1;
      this.dimG = Math.max(1, this.hitGap) + 1;
      this.dimR = this.frozen ? Math.max(0, this.refreshMax) + 1 : 1;
      int sizeV = (this.horizon + 1) * this.attrCount * this.dimR * this.dimS * (this.valCount + 1) * this.dimG;
      int sizeW = sizeV;
      if (this.memoV.length < sizeV) {
         this.memoV = new int[sizeV];
         this.stampV = new int[sizeV];
      }

      if (this.memoW.length < sizeW) {
         this.memoW = new int[sizeW];
         this.stampW = new int[sizeW];
      }

      if (++this.stamp == UNSET) {
         Arrays.fill(this.stampV, 0);
         Arrays.fill(this.stampW, 0);
         this.stamp = 1;
      }
   }

   private int attrId(float a, boolean insert) {
      for (int k = 0; k < this.attrCount; k++) {
         if (Float.compare(this.attrs[k], a) == 0) {
            return k;
         }
      }

      if (!insert) {
         return -1;
      }

      this.attrs[this.attrCount] = a;
      return this.attrCount++;
   }

  /** lastDamage 下标；valCount = 新周期（lastDamage 无关）。 */
   private int valId(float v) {
      int i = Arrays.binarySearch(this.vals, 0, this.valCount, v);
      return i >= 0 ? i : 0;
   }
   private int gapCap() {
      return this.dimG - 1;
   }

  /** 距上一个被接受的击 g tick 后，本 tick 的击能不能被服务端结算。 */
   private boolean open(int g) {
      return g >= this.gapCap();
   }

   private int nextGap(int g) {
      return Math.min(g + 1, this.gapCap());
   }

  /**
  * 从 tick t 起（t 的 attr = attrs[a]，距首击 s tick，lastDamage = vals[vi] / 新周期，距上次被接受的击 g tick）
  * 能拿到的最大耗损（已折扣）。
  */
   private int value(int t, int x, int s, int vi, int g) {
      if (t >= this.horizon) {
         return 0;
      }

      int a = x / this.dimR;
      int key = (((t * this.attrCount * this.dimR + x) * this.dimS + s) * (this.valCount + 1) + vi) * this.dimG + g;
      if (this.stampV[key] == this.stamp) {
         return this.memoV[key];
      }

      boolean fresh = s >= this.interval;
      float ld = fresh ? 0.0F : this.vals[vi];
      boolean crit = this.critAt(t);
  // 不打（或打了被拒）
      int idle = this.stage(t + 1, Math.min(s + 1, this.interval), vi, this.nextGap(g), x);
      int best = idle;
      if (this.open(g)) {
         boolean edge = this.isEdge(s);
         for (int i = 0; i < this.n; i++) {
            float v = amount(this.attrs[a], crit, this.bonus[i]);
            int r;
            if (fresh || v > ld) {
               int gain = fresh ? this.loss(v) : this.loss(v - ld);
               int ns = fresh ? 1 : Math.min(s + 1, this.interval);
  // 新周期首击：刷新次数重置
               int nx = fresh ? a * this.dimR + this.dimR - 1 : x;
               r = gain * WEIGHT[t] + this.stage(t + 1, ns, this.valId(v), this.nextGap(0), nx);
            } else if (edge) {
               r = idle;
            } else {
               continue;
            }

            if (edge) {
               r = this.edgeMix(r, t, a, v);
            }

            if (r > best) {
               best = r;
            }
         }
      }

      this.stampV[key] = this.stamp;
      this.memoV[key] = best;
      return best;
   }

  /**
  * tick t 开始前换上最好的 attr 源。x = 上一 tick 的状态（冻结时 = attr 下标 × dimR + 剩余刷新；不冻结时无关）。
  * 不冻结：任意换。冻结：保持 x，或花一次刷新换成另一个 attr 源。
  */
   private int stage(int t, int s, int vi, int g, int x) {
      if (t >= this.horizon) {
         return 0;
      }

      if (s >= this.interval) {
         vi = this.valCount;
      }

      if (!this.frozen) {
         x = 0;
      }

      int key = (((t * this.attrCount * this.dimR + x) * this.dimS + s) * (this.valCount + 1) + vi) * this.dimG + g;
      if (this.stampW[key] == this.stamp) {
         return this.memoW[key];
      }

      int best;
      if (this.frozen) {
         best = this.value(t, x, s, vi, g);
         int a = x / this.dimR;
         int r = x % this.dimR;
         if (r > 0) {
            for (int k = 0; k < this.srcCount; k++) {
               if (this.srcIds[k] != a) {
                  best = Math.max(best, this.value(t, this.srcIds[k] * this.dimR + r - 1, s, vi, g));
               }
            }
         }
      } else if (this.srcCount == 0) {
         best = this.value(t, this.curAttrId * this.dimR, s, vi, g);
      } else {
         best = 0;
         for (int k = 0; k < this.srcCount; k++) {
            best = Math.max(best, this.value(t, this.srcIds[k] * this.dimR, s, vi, g));
         }
      }

      this.stampW[key] = this.stamp;
      this.memoW[key] = best;
      return best;
   }

  /** 距首击 s tick 的这一击可能已落在服务端新周期里（见 edgeRisk）。 */
   private boolean isEdge(int s) {
      return this.edgeRisk > 0.0 && s == this.interval - 1;
   }

  /**
  * 周期最后一 tick 打 v：按旧模型的结果 r 占 1-edgeRisk，"服务端已开新周期、v 成了首击"占 edgeRisk
  * （耗损 loss(v)，之后服务端 lastDamage = v、距首击 1 tick）。滚动规划每 tick 重算，不跟踪究竟是哪种。
  */
   private int edgeMix(int r, int t, int a, float v) {
      int early = this.loss(v) * WEIGHT[t] + this.stage(t + 1, 1, this.valId(v), this.nextGap(0), a * this.dimR + this.dimR - 1);
      return (int)Math.round((1.0 - this.edgeRisk) * r + this.edgeRisk * early);
   }

   private int gapOf(int sinceAccept) {
      return Math.min(Math.max(sinceAccept, 0), this.gapCap());
   }

  /**
  * 本 tick 打哪把（prepare 之后调用；critNow = 本次 C02 是否暴击，critNext = 下一 tick）。
  * @param held  手持物品下标（-1 = 不在列表里）
  * @param ld  本周期最高结算值
  * @param since  距本周期首击的 tick 数（&gt;= interval 视为新周期）
  * @param sinceAccept 距上一个（预计）被服务端接受的击的 tick 数（同 tick = 0）
  * @param forced  KillAura 的攻击（C02 一定发出）：只能选打哪把，不能不打
  * @return 物品下标；-1 = 不打（只在 !forced 时）
  */
   int pickHit(int held, float ld, int since, int sinceAccept, boolean forced) {
      int s = Math.min(Math.max(since, 0), this.interval);
      int g = this.gapOf(sinceAccept);
      boolean fresh = s >= this.interval;
      boolean open = this.open(g);
      int vi = fresh ? this.valCount : this.valId(ld);
      int ns0 = Math.min(s + 1, this.interval);
      int pick = -1;
  // 强制的一击（KillAura）只有允许跳过、且是新周期首击时才能"不打"：推迟开周期；周期内被拒的击发不发都一样
      boolean skipOption = forced && this.allowSkip && fresh && open;
      int x0 = this.curX();
      double skipScore = this.stage(1, ns0, vi, this.nextGap(g), x0);
      double bestScore = !forced ? skipScore : Double.NEGATIVE_INFINITY;
      this.predicted = 0.0F;
      this.accepted = false;
      float a = this.attrs[this.curAttrId];
      boolean crit0 = this.critAt(0);
      for (int i = 0; i < this.n; i++) {
         float v = amount(a, crit0, this.bonus[i]);
         int gain;
         int r;
         if (open && (fresh || v > ld)) {
            gain = fresh ? this.loss(v) : this.loss(v - ld);
            int nx = fresh ? this.curAttrId * this.dimR + this.dimR - 1 : x0;
            r = gain * WEIGHT[0] + this.stage(1, fresh ? 1 : ns0, this.valId(v), this.nextGap(0), nx);
         } else {
            gain = 0;
            r = this.stage(1, ns0, vi, this.nextGap(g), x0);
         }

         if (open && this.isEdge(s)) {
            r = this.edgeMix(r, 0, this.curAttrId, v);
         }

  // 同总耗损：现在就打（后面可能 Ray Cast 打不到）> 不换手 > 剑 > 结算值高（多打血）
         double score = r
            - (i != held ? 0.4 : 0.0)
            - (this.sword[i] ? 0.0 : 0.2)
            + (gain > 0 ? 0.3 + Math.min(v, 99.0F) * 0.0001 : 0.0)
  // 服务端这 tick 不结算（按 hitGap）时，强制的一击越小越好：真被结算了也不抬高 lastDamage / 不以大值开周期
            - (!open && (fresh || v > ld) ? 0.1 + Math.min(v, 99.0F) * 0.001 : 0.0);
         if (score > bestScore) {
            bestScore = score;
            pick = i;
            this.predicted = v;
            this.accepted = gain > 0;
         }
      }

  // 强制击：推迟开周期明显更好才不打（pick = -1，调用方取消这一击）
      this.skip = false;
      if (skipOption && pick >= 0 && skipScore > bestScore * (1.0 + this.skipMargin)) {
         this.skip = true;
         this.predicted = 0.0F;
         this.accepted = false;
         return -1;
      }

      return pick;
   }

  /**
  * 本 tick 打完、C03 之前：换上下一 tick 的 attr 源（prepare 时 critNow 应设为下一 tick 的暴击预测）。
  * @param since  下一 tick 距本周期首击的 tick 数
  * @param sinceAccept 下一 tick 距上一个被接受的击的 tick 数
  * @return 物品下标；-1 = 不换（冻结 / 没有可用的 attr 源）
  */
   int pickStage(int held, float ld, int since, int sinceAccept) {
      this.refresh = false;
      if (this.srcCount == 0 || this.frozen && this.refreshLeft <= 0) {
         return -1;
      }

      int s = Math.min(Math.max(since, 0), this.interval);
      int vi = s >= this.interval ? this.valCount : this.valId(ld);
      int g = this.gapOf(sinceAccept);
      boolean anySword = false;
      for (int i = 0; i < this.n; i++) {
         anySword |= this.sword[i];
      }

      int pick = -1;
      double bestScore = Double.NEGATIVE_INFINITY;
      for (int j = 0; j < this.n; j++) {
         if (anySword && !this.sword[j]) {
            continue;
         }

         int id = this.attrId(this.attr[j], false);
         int x;
         if (!this.frozen) {
            x = id * this.dimR;
         } else if (id == this.curAttrId) {
  // 冻结：与服务端当前 attr 相同 = 不刷新
            x = this.curX();
         } else {
            x = id * this.dimR + this.clampR(this.refreshLeft) - 1;
         }

  // 同耗损：不换手 > attr 高（多打血）；冻结时不刷新 > 刷新（每次刷新让这口苹果晚 1 tick）
         double score = this.value(0, x, s, vi, g) - (j != held ? 0.4 : 0.0) + Math.min(this.attr[j], 99.0F) * 0.001
            - (this.frozen && id != this.curAttrId ? 0.5 : 0.0);
         if (score > bestScore) {
            bestScore = score;
            pick = j;
         }
      }

      if (this.frozen) {
         if (pick < 0 || this.attrId(this.attr[pick], false) == this.curAttrId) {
            return -1;
         }

         this.refresh = true;
      }

      return pick;
   }

   private int clampR(int r) {
      return Math.max(0, Math.min(r, this.dimR - 1));
   }

  /** 当前状态：服务端 attr + 本周期剩余刷新次数。 */
   private int curX() {
      return this.curAttrId * this.dimR + (this.frozen ? this.clampR(this.refreshLeft) : 0);
   }
}
