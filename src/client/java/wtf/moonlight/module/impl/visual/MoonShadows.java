package wtf.moonlight.module.impl.visual;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;
import wtf.moonlight.util.render.engine.PostFx;

/**
 * World data for Moonlight's shadows, kept on the GPU as plain textures so the composite shader can trace rays through
 * the world instead of guessing from the depth buffer (no noise, works off screen, at any distance on screen).
 * <ul>
 * <li>Voxels: a 128^3 block window around the camera, 8^3 chunk sections addressed toroidally (slot = section & 7), so
 * moving only refills the sections that come into range. A section is one 64x64 RGBA8 tile (16 slices of 16x16):
 * R/G = bottom/top of the block shape, B = opacity (leaves and glass let light through), A = horizontal size.</li>
 * <li>Flags: one texel per section slot, 0 when the section is empty, so rays skip empty air 16 blocks at a time.</li>
 * <li>Heights: a 512x512 block window of the MOTION_BLOCKING heightmap (32^2 chunks, toroidal) for the long shadows of
 * hills and trees beyond the voxel window. R/G = 16-bit height above the world bottom, B = 1 unless the top is leaves.</li>
 * </ul>
 * Block changes arrive through {@code ClientLevelShadowMixin}; a slow round-robin refresh catches anything missed.
 */
public final class MoonShadows {
   static final int SEC = 8;
   static final int SLOTS = SEC * SEC * SEC;
   static final int TILE = 64;
   static final int ATLAS_COLS = 32;
   static final int H_CHUNKS = 32;
   static final int H_SIZE = H_CHUNKS * 16;

   private static final LongOpenHashSet DIRTY = new LongOpenHashSet();
   private static volatile boolean active;

   private final Reference2IntOpenHashMap<BlockState> codes = new Reference2IntOpenHashMap<>();
   private final long[] slotSection = new long[SLOTS];
   private final boolean[] slotFilled = new boolean[SLOTS];
   private final byte[] flags = new byte[SLOTS];
   private final long[] heightSlot = new long[H_CHUNKS * H_CHUNKS];
   /** Chunk a height slot was zero-filled for while that chunk was not loaded. */
   private final long[] heightEmpty = new long[H_CHUNKS * H_CHUNKS];
   /** Highest block top (absolute y) of each height slot, Integer.MIN_VALUE when empty. */
   private final int[] heightMax = new int[H_CHUNKS * H_CHUNKS];
   private final ByteBuffer sectionBuf = ByteBuffer.allocateDirect(TILE * TILE * 4).order(ByteOrder.nativeOrder());
   private final ByteBuffer heightBuf = ByteBuffer.allocateDirect(16 * 16 * 4).order(ByteOrder.nativeOrder());
   private final ByteBuffer flagBuf = ByteBuffer.allocateDirect(ATLAS_COLS * (SLOTS / ATLAS_COLS) * 4).order(ByteOrder.nativeOrder());
   private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
   private RenderTarget voxels, heights, flagTex;
   private @Nullable ClientLevel level;
   private int refreshCursor, heightRefreshCursor;
   private boolean flagsChanged;

   /** Voxel window minimum, in section coordinates; height window minimum, in chunk coordinates. */
   int winX, winY, winZ, hWinX, hWinZ;

   MoonShadows() {
      this.codes.defaultReturnValue(-1);
      this.reset();
   }

   static void setActive(boolean on) {
      active = on;
      if (!on) {
         synchronized (DIRTY) {
            DIRTY.clear();
         }
      }
   }

   /** A block changed (from the client level): refill its section, and the heightmap of its chunk. */
   public static void markBlock(int x, int y, int z) {
      if (!active) return;
      synchronized (DIRTY) {
         DIRTY.add(SectionPos.asLong(x >> 4, y >> 4, z >> 4));
      }
   }

   public static void markSection(int sx, int sy, int sz) {
      if (!active) return;
      synchronized (DIRTY) {
         DIRTY.add(SectionPos.asLong(sx, sy, sz));
      }
   }

   void reset() {
      Arrays.fill(this.slotSection, Long.MIN_VALUE);
      Arrays.fill(this.slotFilled, false);
      Arrays.fill(this.heightSlot, Long.MIN_VALUE);
      Arrays.fill(this.heightEmpty, Long.MIN_VALUE);
      Arrays.fill(this.heightMax, Integer.MIN_VALUE);
      Arrays.fill(this.flags, (byte) 0);
      this.flagsChanged = true;
      this.codes.clear();
   }

   RenderTarget voxels() {
      return this.voxels;
   }

   RenderTarget heights() {
      return this.heights;
   }

   RenderTarget flagTexture() {
      return this.flagTex;
   }

   /** Moves the windows to the camera and uploads up to a frame's budget of sections and heightmap chunks. */
   void update(ClientLevel level, double camX, double camY, double camZ, int budget) {
      if (this.voxels == null) {
         this.voxels = PostFx.ensure(null, "moonlight voxels", ATLAS_COLS * TILE, SLOTS / ATLAS_COLS * TILE, GpuFormat.RGBA8_UNORM);
         this.heights = PostFx.ensure(null, "moonlight heights", H_SIZE, H_SIZE, GpuFormat.RGBA8_UNORM);
         this.flagTex = PostFx.ensure(null, "moonlight section flags", ATLAS_COLS, SLOTS / ATLAS_COLS, GpuFormat.RGBA8_UNORM);
         PostFx.clear(this.voxels);
         PostFx.clear(this.heights);
         PostFx.clear(this.flagTex);
      }
      if (this.level != level) {
         this.level = level;
         this.reset();
         PostFx.clear(this.voxels);
         PostFx.clear(this.heights);
      }
      int csx = SectionPos.blockToSectionCoord((int) Math.floor(camX));
      int csy = SectionPos.blockToSectionCoord((int) Math.floor(camY));
      int csz = SectionPos.blockToSectionCoord((int) Math.floor(camZ));
      this.winX = csx - SEC / 2;
      this.winY = csy - SEC / 2;
      this.winZ = csz - SEC / 2;
      this.hWinX = csx - H_CHUNKS / 2;
      this.hWinZ = csz - H_CHUNKS / 2;

      LongOpenHashSet dirty;
      synchronized (DIRTY) {
         dirty = DIRTY.isEmpty() ? null : new LongOpenHashSet(DIRTY);
         DIRTY.clear();
      }
      CommandEncoder enc = RenderSystem.getDevice().createCommandEncoder();

      // ---- voxel sections: stale slots first (closest to the camera), then dirty ones, then a slow refresh
      int[] order = new int[SLOTS];
      int[] dist = new int[SLOTS];
      int n = 0;
      for (int slot = 0; slot < SLOTS; slot++) {
         long want = this.wantedSection(slot);
         // a slot whose chunk was not loaded holds zeros; refill it once the chunk arrives
         boolean stale = this.slotSection[slot] != want
            || !this.slotFilled[slot] && level.getChunkSource().getChunk(SectionPos.x(want), SectionPos.z(want), false) != null;
         boolean isDirty = dirty != null && dirty.contains(want);
         if (stale || isDirty) {
            int sx = SectionPos.x(want) - csx, sy = SectionPos.y(want) - csy, sz = SectionPos.z(want) - csz;
            order[n] = slot;
            dist[n] = sx * sx + sy * sy + sz * sz + (stale ? 0 : 1000);
            n++;
         }
      }
      sortByKey(order, dist, n);
      int done = 0;
      for (int i = 0; i < n && done < budget; i++, done++) {
         this.fillSection(enc, level, order[i]);
      }
      // keep the rest of the dirty set for the next frames
      if (dirty != null && n > done) {
         synchronized (DIRTY) {
            for (int i = done; i < n; i++) {
               long want = this.wantedSection(order[i]);
               if (dirty.contains(want)) DIRTY.add(want);
            }
         }
      }
      if (done < budget) {
         for (int k = 0; k < 2; k++) {
            this.refreshCursor = (this.refreshCursor + 1) % SLOTS;
            this.fillSection(enc, level, this.refreshCursor);
         }
      }
      if (this.flagsChanged) {
         this.flagBuf.clear();
         for (int i = 0; i < SLOTS; i++) {
            byte v = this.flags[i];
            this.flagBuf.put(v).put(v).put(v).put((byte) 0xFF);
         }
         this.flagBuf.flip();
         enc.writeToTexture(this.flagTex.getColorTexture(), this.flagBuf, 0, 0, 0, 0, ATLAS_COLS, SLOTS / ATLAS_COLS);
         this.flagsChanged = false;
      }

      // ---- heightmap chunks
      int hBudget = Math.max(8, budget);
      int hDone = 0;
      for (int slot = 0; slot < H_CHUNKS * H_CHUNKS && hDone < hBudget; slot++) {
         int cx = wrap(slot % H_CHUNKS, this.hWinX, H_CHUNKS), cz = wrap(slot / H_CHUNKS, this.hWinZ, H_CHUNKS);
         long key = chunkKey(cx, cz);
         boolean isDirty = false;
         if (dirty != null && this.heightSlot[slot] == key) {
            int minS = level.getMinSectionY(), maxS = level.getMaxSectionY();
            for (int sy = minS; sy <= maxS && !isDirty; sy++) {
               isDirty = dirty.contains(SectionPos.asLong(cx, sy, cz));
            }
         }
         if (this.heightSlot[slot] != key || isDirty) {
            LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, false);
            if (chunk == null && this.heightEmpty[slot] == key) continue;
            this.fillHeight(enc, level, slot, cx, cz);
            hDone++;
         }
      }
      for (int k = 0; k < 2; k++) {
         this.heightRefreshCursor = (this.heightRefreshCursor + 1) % (H_CHUNKS * H_CHUNKS);
         int slot = this.heightRefreshCursor;
         this.fillHeight(enc, level, slot, wrap(slot % H_CHUNKS, this.hWinX, H_CHUNKS), wrap(slot / H_CHUNKS, this.hWinZ, H_CHUNKS));
      }
   }

   /** Highest terrain top (absolute y) in the height window, or {@code fallback} when nothing is loaded. */
   int maxTop(int fallback) {
      int m = Integer.MIN_VALUE;
      for (int v : this.heightMax) m = Math.max(m, v);
      return m == Integer.MIN_VALUE ? fallback : m;
   }

   /** Section coordinate in [min, min + size) that lands on the toroidal slot index {@code slot}. */
   private static int wrap(int slot, int min, int size) {
      return min + Math.floorMod(slot - min, size);
   }

   private long wantedSection(int slot) {
      int sx = slot % SEC, sy = (slot / SEC) % SEC, sz = slot / (SEC * SEC);
      return SectionPos.asLong(wrap(sx, this.winX, SEC), wrap(sy, this.winY, SEC), wrap(sz, this.winZ, SEC));
   }

   private static long chunkKey(int cx, int cz) {
      return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
   }

   private void fillSection(CommandEncoder enc, ClientLevel level, int slot) {
      long want = this.wantedSection(slot);
      int sx = SectionPos.x(want), sy = SectionPos.y(want), sz = SectionPos.z(want);
      ByteBuffer b = this.sectionBuf;
      b.clear();
      for (int i = 0; i < TILE * TILE; i++) b.putInt(0);
      boolean any = false;
      LevelChunkSection section = null;
      boolean loaded = true;
      if (sy >= level.getMinSectionY() && sy <= level.getMaxSectionY()) {
         LevelChunk chunk = level.getChunkSource().getChunk(sx, sz, false);
         loaded = chunk != null;
         if (chunk != null) {
            int idx = chunk.getSectionIndex(sy << 4);
            if (idx >= 0 && idx < chunk.getSectionsCount()) {
               section = chunk.getSection(idx);
            }
         }
      }
      if (section != null && !section.hasOnlyAir()) {
         for (int ly = 0; ly < 16; ly++) {
            int ox = (ly & 3) * 16, oy = (ly >> 2) * 16;
            for (int lz = 0; lz < 16; lz++) {
               int row = (oy + lz) * TILE + ox;
               for (int lx = 0; lx < 16; lx++) {
                  int code = this.code(section.getBlockState(lx, ly, lz));
                  if (code != 0) {
                     b.putInt((row + lx) * 4, code);
                     any = true;
                  }
               }
            }
         }
      }
      b.position(0).limit(TILE * TILE * 4);
      int tx = (slot % ATLAS_COLS) * TILE, ty = (slot / ATLAS_COLS) * TILE;
      enc.writeToTexture(this.voxels.getColorTexture(), b, 0, 0, tx, ty, TILE, TILE);
      this.slotSection[slot] = want;
      this.slotFilled[slot] = loaded;
      byte f = any ? (byte) 0xFF : 0;
      if (this.flags[slot] != f) {
         this.flags[slot] = f;
         this.flagsChanged = true;
      }
   }

   /** Returns false when the chunk is not loaded yet (the slot is retried later). */
   private boolean fillHeight(CommandEncoder enc, ClientLevel level, int slot, int cx, int cz) {
      LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, false);
      ByteBuffer b = this.heightBuf;
      b.clear();
      int minY = level.getMinY();
      int max = Integer.MIN_VALUE;
      for (int lz = 0; lz < 16; lz++) {
         for (int lx = 0; lx < 16; lx++) {
            int h = 0;
            boolean leaves = false;
            if (chunk != null) {
               int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, lx, lz) + 1;
               int ground = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, lx, lz) + 1;
               h = Math.max(0, Math.min(65535, top - minY));
               leaves = top != ground;
               max = Math.max(max, top);
            }
            b.put((byte) (h >> 8)).put((byte) h).put(leaves ? (byte) 110 : (byte) 0xFF).put((byte) 0xFF);
         }
      }
      b.flip();
      int tx = (slot % H_CHUNKS) * 16, ty = (slot / H_CHUNKS) * 16;
      enc.writeToTexture(this.heights.getColorTexture(), b, 0, 0, tx, ty, 16, 16);
      this.heightSlot[slot] = chunk == null ? Long.MIN_VALUE : chunkKey(cx, cz);
      this.heightEmpty[slot] = chunk == null ? chunkKey(cx, cz) : Long.MIN_VALUE;
      this.heightMax[slot] = max;
      return chunk != null;
   }

   /** RGBA8 code of a block state (little-endian int: R in the low byte), 0 for nothing that casts a shadow. */
   private int code(BlockState state) {
      int c = this.codes.getInt(state);
      if (c != -1) return c;
      c = encode(state);
      this.codes.put(state, c);
      return c;
   }

   private static int encode(BlockState state) {
      if (state.isAir()) return 0;
      VoxelShape shape;
      boolean collides;
      try {
         shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
         collides = !state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
      } catch (RuntimeException e) {
         return pack(0.0, 1.0, 1.0, 1.0);
      }
      if (shape.isEmpty()) return 0;
      double minY = shape.min(Direction.Axis.Y), maxY = shape.max(Direction.Axis.Y);
      double ex = Math.max(shape.max(Direction.Axis.X) - shape.min(Direction.Axis.X), shape.max(Direction.Axis.Z) - shape.min(Direction.Axis.Z));
      Block block = state.getBlock();
      double opacity;
      if (block instanceof LeavesBlock) {
         opacity = 0.62;
      } else if (block instanceof HalfTransparentBlock || block instanceof TransparentBlock) {
         opacity = 0.1;
      } else if (block instanceof IronBarsBlock) {
         opacity = 0.35;
      } else if (!collides) {
         // grass, flowers, crops: thin, broken shadows
         opacity = 0.4;
      } else {
         opacity = 1.0;
      }
      return pack(minY, maxY, opacity, ex);
   }

   private static int pack(double minY, double maxY, double opacity, double ex) {
      int r = (int) Math.round(Math.max(0.0, Math.min(1.0, minY)) * 255.0);
      int g = (int) Math.round(Math.max(0.0, Math.min(1.0, maxY)) * 255.0);
      int b = (int) Math.round(Math.max(0.0, Math.min(1.0, opacity)) * 255.0);
      int a = Math.max(1, (int) Math.round(Math.max(0.0, Math.min(1.0, ex)) * 255.0));
      // native-order putInt on a little-endian machine writes the low byte first (R)
      return ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN
         ? (a << 24) | (b << 16) | (g << 8) | r
         : (r << 24) | (g << 16) | (b << 8) | a;
   }

   private static void sortByKey(int[] items, int[] keys, int n) {
      // insertion sort: n is at most 512 and usually tiny
      for (int i = 1; i < n; i++) {
         int item = items[i], key = keys[i], j = i - 1;
         while (j >= 0 && keys[j] > key) {
            items[j + 1] = items[j];
            keys[j + 1] = keys[j];
            j--;
         }
         items[j + 1] = item;
         keys[j + 1] = key;
      }
   }
}
