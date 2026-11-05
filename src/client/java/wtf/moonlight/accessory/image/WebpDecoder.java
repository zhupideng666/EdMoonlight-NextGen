package wtf.moonlight.accessory.image;

import java.awt.image.BufferedImage;
import java.util.Arrays;

public final class WebpDecoder {
   private static final int MAX_DIMENSION = 16384;
   private static final int[] CODE_LENGTH_ORDER = {
      17, 18, 0, 1, 2, 3, 4, 5, 16, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15
   };
   private static final int[] DISTANCE_MAP = {
      0, 1, 1, 0, 1, 1, -1, 1, 0, 2, 2, 0, 1, 2, -1, 2,
      2, 1, -2, 1, 2, 2, -2, 2, 0, 3, 3, 0, 1, 3, -1, 3,
      3, 1, -3, 1, 2, 3, -2, 3, 3, 2, -3, 2, 0, 4, 4, 0,
      1, 4, -1, 4, 4, 1, -4, 1, 3, 3, -3, 3, 2, 4, -2, 4,
      4, 2, -4, 2, 0, 5, 3, 4, -3, 4, 4, 3, -4, 3, 5, 0,
      1, 5, -1, 5, 5, 1, -5, 1, 2, 5, -2, 5, 5, 2, -5, 2,
      4, 4, -4, 4, 3, 5, -3, 5, 5, 3, -5, 3, 0, 6, 6, 0,
      1, 6, -1, 6, 6, 1, -6, 1, 2, 6, -2, 6, 6, 2, -6, 2,
      4, 5, -4, 5, 5, 4, -5, 4, 3, 6, -3, 6, 6, 3, -6, 3,
      0, 7, 7, 0, 1, 7, -1, 7, 5, 5, -5, 5, 7, 1, -7, 1,
      4, 6, -4, 6, 6, 4, -6, 4, 2, 7, -2, 7, 7, 2, -7, 2,
      3, 7, -3, 7, 7, 3, -7, 3, 5, 6, -5, 6, 6, 5, -6, 5,
      8, 0, 4, 7, -4, 7, 7, 4, -7, 4, 8, 1, 8, 2, 6, 6,
      -6, 6, 8, 3, 5, 7, -5, 7, 7, 5, -7, 5, 8, 4, 6, 7,
      -6, 7, 7, 6, -7, 6, 8, 5, 7, 7, -7, 7, 8, 6, 8, 7
   };

   private WebpDecoder() {
   }

   public static final class WebpException extends java.io.IOException {
      public WebpException(String message) {
         super(message);
      }

      public WebpException(String message, Throwable cause) {
         super(message, cause);
      }
   }

   public static boolean isWebp(byte[] data) {
      return data != null && data.length >= 12
         && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
         && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P';
   }

   public static BufferedImage decode(byte[] data) throws WebpException {
      if (!isWebp(data)) {
         throw new WebpException("not a WebP file");
      }
      try {
         long riffSize = little32(data, 4);
         if (riffSize < 4 || riffSize > data.length - 8L) {
            throw new WebpException("invalid RIFF size");
         }
         int end = (int) (8 + riffSize);
         int pos = 12;
         while (pos < end) {
            if (end - pos < 8) {
               throw new WebpException("truncated chunk header");
            }
            int tag = little32i(data, pos);
            long size = little32(data, pos + 4);
            int payload = pos + 8;
            if (size > end - (long) payload) {
               throw new WebpException("truncated chunk");
            }
            int chunkEnd = (int) (payload + size);
            if (tag == fourCC("VP8 ")) {
               throw new WebpException("lossy WebP is not supported");
            }
            if (tag == fourCC("VP8L")) {
               return decodeLossless(data, payload, chunkEnd);
            }
            if (tag == fourCC("ANMF")) {
               return decodeFrame(data, payload, chunkEnd);
            }
            pos = chunkEnd + (int) (size & 1);
            if (pos > end) {
               throw new WebpException("missing chunk padding");
            }
         }
         throw new WebpException("no image bitstream");
      } catch (WebpException e) {
         throw e;
      } catch (RuntimeException e) {
         throw new WebpException("malformed WebP", e);
      }
   }

   private static BufferedImage decodeFrame(byte[] data, int start, int end) throws WebpException {
      if (end - start < 16) {
         throw new WebpException("truncated animation frame");
      }
      int pos = start + 16;
      while (pos < end) {
         if (end - pos < 8) {
            throw new WebpException("truncated frame chunk");
         }
         int tag = little32i(data, pos);
         long size = little32(data, pos + 4);
         int payload = pos + 8;
         if (size > end - (long) payload) {
            throw new WebpException("truncated frame payload");
         }
         int chunkEnd = (int) (payload + size);
         if (tag == fourCC("VP8 ")) {
            throw new WebpException("lossy WebP is not supported");
         }
         if (tag == fourCC("VP8L")) {
            return decodeLossless(data, payload, chunkEnd);
         }
         pos = chunkEnd + (int) (size & 1);
         if (pos > end) {
            throw new WebpException("missing frame padding");
         }
      }
      throw new WebpException("animation frame has no image bitstream");
   }

   private static BufferedImage decodeLossless(byte[] data, int start, int end) throws WebpException {
      Bits bits = new Bits(data, start, end);
      if (bits.readBits(8) != 0x2f) {
         throw new WebpException("invalid VP8L signature");
      }
      int width = bits.readBits(14) + 1;
      int height = bits.readBits(14) + 1;
      if (width > MAX_DIMENSION || height > MAX_DIMENSION) {
         throw new WebpException("image is too large");
      }
      bits.readBits(1);
      if (bits.readBits(3) != 0) {
         throw new WebpException("unsupported VP8L version");
      }

      Transform[] transforms = new Transform[4];
      int transformCount = 0;
      int transformMask = 0;
      int codedWidth = width;
      while (bits.readBits(1) != 0) {
         int type = bits.readBits(2);
         if ((transformMask & (1 << type)) != 0) {
            throw new WebpException("duplicate transform");
         }
         transformMask |= 1 << type;
         Transform transform = new Transform();
         transform.type = type;
         transform.width = codedWidth;
         if (type == 0 || type == 1) {
            transform.bits = bits.readBits(3) + 2;
            int tileWidth = divRoundUp(codedWidth, 1 << transform.bits);
            int tileHeight = divRoundUp(height, 1 << transform.bits);
            transform.data = decodeImage(bits, tileWidth, tileHeight, false);
         } else if (type == 2) {
            transform.data = null;
         } else {
            int count = bits.readBits(8) + 1;
            transform.data = decodeImage(bits, count, 1, false);
            for (int i = 1; i < count; i++) {
               transform.data[i] = addPixels(transform.data[i - 1], transform.data[i]);
            }
            transform.bits = count <= 2 ? 3 : count <= 4 ? 2 : count <= 16 ? 1 : 0;
            codedWidth = divRoundUp(codedWidth, 1 << transform.bits);
         }
         transforms[transformCount++] = transform;
      }

      int[] pixels = decodeImage(bits, codedWidth, height, true);
      for (int i = transformCount - 1; i >= 0; i--) {
         Transform transform = transforms[i];
         switch (transform.type) {
            case 0 -> inversePredictors(pixels, codedWidth, height, transform);
            case 1 -> inverseColors(pixels, codedWidth, height, transform);
            case 2 -> inverseSubtractGreen(pixels);
            case 3 -> {
               pixels = inversePalette(pixels, codedWidth, height, transform);
               codedWidth = transform.width;
            }
            default -> throw new WebpException("invalid transform");
         }
      }
      if (codedWidth != width) {
         throw new WebpException("invalid image width");
      }
      BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
      image.setRGB(0, 0, width, height, pixels, 0, width);
      return image;
   }

   private static int[] decodeImage(Bits bits, int width, int height, boolean allowMeta)
         throws WebpException {
      int pixelCount = pixelCount(width, height);
      int cacheBits = 0;
      int cacheSize = 0;
      if (bits.readBits(1) != 0) {
         cacheBits = bits.readBits(4);
         if (cacheBits < 1 || cacheBits > 11) {
            throw new WebpException("invalid color cache size");
         }
         cacheSize = 1 << cacheBits;
      }

      int[] entropy = null;
      int entropyWidth = 0;
      int metaBits = 0;
      int groupCount = 1;
      if (allowMeta && bits.readBits(1) != 0) {
         metaBits = bits.readBits(3) + 2;
         entropyWidth = divRoundUp(width, 1 << metaBits);
         int entropyHeight = divRoundUp(height, 1 << metaBits);
         entropy = decodeImage(bits, entropyWidth, entropyHeight, false);
         int largest = 0;
         for (int pixel : entropy) {
            largest = Math.max(largest, (pixel >>> 8) & 0xffff);
         }
         groupCount = largest + 1;
      }

      Huffman[][] groups = new Huffman[groupCount][5];
      for (int group = 0; group < groupCount; group++) {
         groups[group][0] = readHuffman(bits, 280 + cacheSize);
         for (int channel = 1; channel < 4; channel++) {
            groups[group][channel] = readHuffman(bits, 256);
         }
         groups[group][4] = readHuffman(bits, 40);
      }

      int[] pixels = new int[pixelCount];
      int[] cache = cacheSize == 0 ? null : new int[cacheSize];
      int cacheShift = 32 - cacheBits;
      int pos = 0;
      while (pos < pixelCount) {
         Huffman[] group = groups[0];
         if (entropy != null) {
            int x = pos % width;
            int y = pos / width;
            int meta = (entropy[(y >>> metaBits) * entropyWidth + (x >>> metaBits)] >>> 8) & 0xffff;
            if (meta >= groupCount) {
               throw new WebpException("invalid meta prefix code");
            }
            group = groups[meta];
         }
         int symbol = bits.readSymbol(group[0]);
         if (symbol < 256) {
            int red = bits.readSymbol(group[1]);
            int blue = bits.readSymbol(group[2]);
            int alpha = bits.readSymbol(group[3]);
            int argb = (alpha << 24) | (red << 16) | (symbol << 8) | blue;
            pixels[pos++] = argb;
            if (cache != null) {
               cache[(argb * 0x1e35a7bd) >>> cacheShift] = argb;
            }
         } else if (symbol < 280) {
            int length = readPrefixValue(bits, symbol - 256);
            int distanceCode = readPrefixValue(bits, bits.readSymbol(group[4]));
            int distance;
            if (distanceCode > 120) {
               distance = distanceCode - 120;
            } else {
               int map = (distanceCode - 1) * 2;
               distance = DISTANCE_MAP[map] + DISTANCE_MAP[map + 1] * width;
               if (distance < 1) {
                  distance = 1;
               }
            }
            if (distance > pos || length > pixelCount - pos) {
               throw new WebpException("invalid backward reference");
            }
            for (int i = 0; i < length; i++) {
               int argb = pixels[pos - distance];
               pixels[pos++] = argb;
               if (cache != null) {
                  cache[(argb * 0x1e35a7bd) >>> cacheShift] = argb;
               }
            }
         } else {
            if (cache == null) {
               throw new WebpException("color cache symbol without a cache");
            }
            pixels[pos++] = cache[symbol - 280];
         }
      }
      return pixels;
   }

   private static Huffman readHuffman(Bits bits, int alphabetSize) throws WebpException {
      int[] lengths = new int[alphabetSize];
      if (bits.readBits(1) != 0) {
         int symbols = bits.readBits(1) + 1;
         int first = bits.readBits(bits.readBits(1) != 0 ? 8 : 1);
         if (first >= alphabetSize) {
            throw new WebpException("prefix symbol out of range");
         }
         lengths[first] = 1;
         if (symbols == 2) {
            int second = bits.readBits(8);
            if (second >= alphabetSize) {
               throw new WebpException("prefix symbol out of range");
            }
            lengths[second] = 1;
         }
         return new Huffman(lengths);
      }

      int codeLengthCount = 4 + bits.readBits(4);
      int[] codeLengths = new int[19];
      for (int i = 0; i < codeLengthCount; i++) {
         codeLengths[CODE_LENGTH_ORDER[i]] = bits.readBits(3);
      }
      Huffman codeLengthCode = new Huffman(codeLengths);
      int maxSymbol = alphabetSize;
      if (bits.readBits(1) != 0) {
         int extraBits = 2 + 2 * bits.readBits(3);
         maxSymbol = 2 + bits.readBits(extraBits);
         if (maxSymbol > alphabetSize) {
            throw new WebpException("too many prefix symbols");
         }
      }
      int symbol = 0;
      int previous = 8;
      while (symbol < alphabetSize && maxSymbol-- > 0) {
         int code = bits.readSymbol(codeLengthCode);
         if (code < 16) {
            lengths[symbol++] = code;
            if (code != 0) {
               previous = code;
            }
         } else {
            int repeat;
            int value;
            if (code == 16) {
               repeat = 3 + bits.readBits(2);
               value = previous;
            } else if (code == 17) {
               repeat = 3 + bits.readBits(3);
               value = 0;
            } else {
               repeat = 11 + bits.readBits(7);
               value = 0;
            }
            if (repeat > alphabetSize - symbol) {
               throw new WebpException("code length repeat overflow");
            }
            Arrays.fill(lengths, symbol, symbol + repeat, value);
            symbol += repeat;
         }
      }
      return new Huffman(lengths);
   }

   private static int readPrefixValue(Bits bits, int code) throws WebpException {
      if (code < 4) {
         return code + 1;
      }
      int extraBits = (code - 2) >>> 1;
      int offset = (2 + (code & 1)) << extraBits;
      return offset + bits.readBits(extraBits) + 1;
   }

   private static void inversePredictors(int[] pixels, int width, int height, Transform transform)
         throws WebpException {
      int tileWidth = divRoundUp(width, 1 << transform.bits);
      for (int y = 0; y < height; y++) {
         int row = y * width;
         int tileRow = (y >>> transform.bits) * tileWidth;
         for (int x = 0; x < width; x++) {
            int pos = row + x;
            int predictor;
            if (x == 0 && y == 0) {
               predictor = 0xff000000;
            } else if (y == 0) {
               predictor = pixels[pos - 1];
            } else if (x == 0) {
               predictor = pixels[pos - width];
            } else {
               int mode = (transform.data[tileRow + (x >>> transform.bits)] >>> 8) & 0xff;
               if (mode > 13) {
                  throw new WebpException("invalid predictor mode");
               }
               int left = pixels[pos - 1];
               int top = pixels[pos - width];
               int topLeft = pixels[pos - width - 1];
               int topRight = pixels[x == width - 1 ? row : pos - width + 1];
               predictor = predictor(mode, left, top, topLeft, topRight);
            }
            pixels[pos] = addPixels(pixels[pos], predictor);
         }
      }
   }

   private static int predictor(int mode, int left, int top, int topLeft, int topRight) {
      return switch (mode) {
         case 0 -> 0xff000000;
         case 1 -> left;
         case 2 -> top;
         case 3 -> topRight;
         case 4 -> topLeft;
         case 5 -> average(average(left, topRight), top);
         case 6 -> average(left, topLeft);
         case 7 -> average(left, top);
         case 8 -> average(topLeft, top);
         case 9 -> average(top, topRight);
         case 10 -> average(average(left, topLeft), average(top, topRight));
         case 11 -> select(left, top, topLeft);
         case 12 -> clampAddSubtract(left, top, topLeft, false);
         case 13 -> clampAddSubtract(average(left, top), topLeft, 0, true);
         default -> 0;
      };
   }

   private static int average(int a, int b) {
      return (((a & 0xfefefefe) >>> 1) + ((b & 0xfefefefe) >>> 1))
         + (a & b & 0x01010101);
   }

   private static int select(int left, int top, int topLeft) {
      int leftDistance = 0;
      int topDistance = 0;
      for (int shift = 0; shift < 32; shift += 8) {
         int l = (left >>> shift) & 0xff;
         int t = (top >>> shift) & 0xff;
         int tl = (topLeft >>> shift) & 0xff;
         leftDistance += Math.abs(t - tl);
         topDistance += Math.abs(l - tl);
      }
      return leftDistance < topDistance ? left : top;
   }

   private static int clampAddSubtract(int a, int b, int c, boolean half) {
      int result = 0;
      for (int shift = 0; shift < 32; shift += 8) {
         int av = (a >>> shift) & 0xff;
         int bv = (b >>> shift) & 0xff;
         int cv = (c >>> shift) & 0xff;
         int value = half ? av + (av - bv) / 2 : av + bv - cv;
         result |= Math.max(0, Math.min(255, value)) << shift;
      }
      return result;
   }

   private static void inverseColors(int[] pixels, int width, int height, Transform transform) {
      int tileWidth = divRoundUp(width, 1 << transform.bits);
      for (int y = 0; y < height; y++) {
         int row = y * width;
         int tileRow = (y >>> transform.bits) * tileWidth;
         for (int x = 0; x < width; x++) {
            int pos = row + x;
            int argb = pixels[pos];
            int element = transform.data[tileRow + (x >>> transform.bits)];
            int green = (argb >>> 8) & 0xff;
            int red = ((argb >>> 16) & 0xff) + colorDelta(element, green);
            int blue = (argb & 0xff) + colorDelta(element >>> 8, green)
               + colorDelta(element >>> 16, red);
            pixels[pos] = (argb & 0xff00ff00) | ((red & 0xff) << 16) | (blue & 0xff);
         }
      }
   }

   private static int colorDelta(int multiplier, int color) {
      return ((byte) multiplier * (byte) color) >> 5;
   }

   private static void inverseSubtractGreen(int[] pixels) {
      for (int i = 0; i < pixels.length; i++) {
         int argb = pixels[i];
         int green = (argb >>> 8) & 0xff;
         int red = (((argb >>> 16) & 0xff) + green) & 0xff;
         int blue = ((argb & 0xff) + green) & 0xff;
         pixels[i] = (argb & 0xff00ff00) | (red << 16) | blue;
      }
   }

   private static int[] inversePalette(int[] pixels, int width, int height, Transform transform)
         throws WebpException {
      int outputWidth = transform.width;
      int[] output = new int[pixelCount(outputWidth, height)];
      int bits = transform.bits;
      int pixelsPerPacked = 1 << bits;
      int mask = (1 << (8 >>> bits)) - 1;
      for (int y = 0; y < height; y++) {
         int inputRow = y * width;
         int outputRow = y * outputWidth;
         for (int x = 0; x < outputWidth; x++) {
            int packed = pixels[inputRow + (x >>> bits)];
            int index = ((packed >>> 8) >>> ((x & (pixelsPerPacked - 1)) * (8 >>> bits))) & mask;
            output[outputRow + x] = index < transform.data.length ? transform.data[index] : 0;
         }
      }
      return output;
   }

   private static int addPixels(int a, int b) {
      return ((((a & 0xff00ff00) + (b & 0xff00ff00)) & 0xff00ff00)
         | (((a & 0x00ff00ff) + (b & 0x00ff00ff)) & 0x00ff00ff));
   }

   private static int pixelCount(int width, int height) throws WebpException {
      if (width <= 0 || height <= 0 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
         throw new WebpException("invalid image dimensions");
      }
      return width * height;
   }

   private static int divRoundUp(int value, int divisor) {
      return (value + divisor - 1) / divisor;
   }

   private static int fourCC(String value) {
      return value.charAt(0) | value.charAt(1) << 8 | value.charAt(2) << 16 | value.charAt(3) << 24;
   }

   private static long little32(byte[] data, int pos) {
      return little32i(data, pos) & 0xffffffffL;
   }

   private static int little32i(byte[] data, int pos) {
      return (data[pos] & 0xff) | (data[pos + 1] & 0xff) << 8
         | (data[pos + 2] & 0xff) << 16 | (data[pos + 3] & 0xff) << 24;
   }

   private static final class Transform {
      int type;
      int bits;
      int width;
      int[] data;
   }

   private static final class Huffman {
      private static final int ROOT_BITS = 8;
      private final int[] table;
      private final int single;

      Huffman(int[] lengths) throws WebpException {
         int[] counts = new int[16];
         int symbolCount = 0;
         int lastSymbol = 0;
         int maxLength = 0;
         for (int symbol = 0; symbol < lengths.length; symbol++) {
            int length = lengths[symbol];
            if (length < 0 || length > 15) {
               throw new WebpException("invalid prefix code length");
            }
            if (length != 0) {
               counts[length]++;
               symbolCount++;
               lastSymbol = symbol;
               maxLength = Math.max(maxLength, length);
            }
         }
         if (symbolCount == 0) {
            throw new WebpException("empty prefix code");
         }
         if (symbolCount == 1) {
            single = lastSymbol;
            table = null;
            return;
         }
         single = -1;
         int left = 1;
         for (int length = 1; length <= 15; length++) {
            left = (left << 1) - counts[length];
            if (left < 0) {
               throw new WebpException("oversubscribed prefix code");
            }
         }
         if (left != 0) {
            throw new WebpException("incomplete prefix code");
         }

         int[] secondaryBits = new int[256];
         int tableSize = 256;
         if (maxLength > ROOT_BITS) {
            for (int symbol = 0; symbol < lengths.length; symbol++) {
               int length = lengths[symbol];
               if (length > ROOT_BITS) {
                  int code = canonicalCode(symbol, lengths, counts);
                  int root = reverse(code, length) & 255;
                  secondaryBits[root] = Math.max(secondaryBits[root], length - ROOT_BITS);
               }
            }
            for (int bits : secondaryBits) {
               if (bits != 0) {
                  tableSize += 1 << bits;
               }
            }
         }
         table = new int[tableSize];
         int[] secondaryOffsets = new int[256];
         int next = 256;
         for (int root = 0; root < 256; root++) {
            int bits = secondaryBits[root];
            if (bits != 0) {
               secondaryOffsets[root] = next;
               table[root] = 0x80000000 | (bits << 24) | next;
               next += 1 << bits;
            }
         }

         int[] nextCodes = new int[16];
         int code = 0;
         for (int length = 1; length <= 15; length++) {
            code = (code + (length == 1 ? 0 : counts[length - 1])) << (length == 1 ? 0 : 1);
            nextCodes[length] = code;
         }
         for (int symbol = 0; symbol < lengths.length; symbol++) {
            int length = lengths[symbol];
            if (length == 0) {
               continue;
            }
            int reversed = reverse(nextCodes[length]++, length);
            int entry = (length << 16) | symbol;
            if (length <= ROOT_BITS) {
               int step = 1 << length;
               for (int index = reversed; index < 256; index += step) {
                  table[index] = entry;
               }
            } else {
               int root = reversed & 255;
               int secondary = reversed >>> ROOT_BITS;
               int secondaryLength = length - ROOT_BITS;
               int step = 1 << secondaryLength;
               int offset = secondaryOffsets[root];
               int size = 1 << secondaryBits[root];
               for (int index = secondary; index < size; index += step) {
                  table[offset + index] = entry;
               }
            }
         }
      }

      private int read(Bits bits) throws WebpException {
         if (single >= 0) {
            return single;
         }
         int index = (int) bits.peekBits(ROOT_BITS);
         int entry = table[index];
         if (entry < 0) {
            int secondaryBits = (entry >>> 24) & 0x0f;
            int offset = entry & 0x00ffffff;
            index = offset + (((int) bits.peekBits(ROOT_BITS + secondaryBits) >>> ROOT_BITS)
               & ((1 << secondaryBits) - 1));
            entry = table[index];
         }
         int length = entry >>> 16;
         if (length == 0) {
            throw new WebpException("invalid prefix code");
         }
         bits.skipBits(length);
         return entry & 0xffff;
      }

      private static int canonicalCode(int target, int[] lengths, int[] counts) {
         int[] next = new int[16];
         int code = 0;
         for (int length = 1; length <= 15; length++) {
            code = (code + (length == 1 ? 0 : counts[length - 1])) << (length == 1 ? 0 : 1);
            next[length] = code;
         }
         for (int symbol = 0; symbol < target; symbol++) {
            if (lengths[symbol] != 0) {
               next[lengths[symbol]]++;
            }
         }
         return next[lengths[target]];
      }

      private static int reverse(int code, int length) {
         int reversed = 0;
         for (int i = 0; i < length; i++) {
            reversed = (reversed << 1) | (code & 1);
            code >>>= 1;
         }
         return reversed;
      }
   }

   private static final class Bits {
      private final byte[] data;
      private final int end;
      private int next;
      private long window;
      private int count;

      Bits(byte[] data, int start, int end) {
         this.data = data;
         this.next = start;
         this.end = end;
      }

      int readBits(int requested) throws WebpException {
         if (requested == 0) {
            return 0;
         }
         fill(requested);
         if (count < requested) {
            throw new WebpException("truncated VP8L bitstream");
         }
         int value = (int) (window & (0xffffffffL >>> (32 - requested)));
         window >>>= requested;
         count -= requested;
         return value;
      }

      int readSymbol(Huffman huffman) throws WebpException {
         return huffman.read(this);
      }

      long peekBits(int requested) {
         fill(requested);
         return window & (0xffffffffffffffffL >>> (64 - requested));
      }

      void skipBits(int skipped) throws WebpException {
         if (count < skipped) {
            throw new WebpException("truncated prefix code");
         }
         window >>>= skipped;
         count -= skipped;
      }

      private void fill(int requested) {
         while (count < requested && next < end && count <= 56) {
            window |= (long) (data[next++] & 0xff) << count;
            count += 8;
         }
      }
   }
}
