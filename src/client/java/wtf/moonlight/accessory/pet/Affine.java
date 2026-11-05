package wtf.moonlight.accessory.pet;

/** 3×4 仿射矩阵（行主序：m[0..3] 第一行，平移在第 4 列）与几个小工具。 */
final class Affine {
   private Affine() {
   }

   static float[] identity() {
      return new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0};
   }

   /** 3×3 旋转 Rz·Ry·Rx（先绕 X 再 Y 再 Z，GeckoLib 的骨骼顺序），角度为度。 */
   static float[] rotation(float rx, float ry, float rz) {
      double a = Math.toRadians(rx), b = Math.toRadians(ry), c = Math.toRadians(rz);
      float ca = (float)Math.cos(a), sa = (float)Math.sin(a);
      float cb = (float)Math.cos(b), sb = (float)Math.sin(b);
      float cc = (float)Math.cos(c), sc = (float)Math.sin(c);
      return new float[]{
         cc * cb, cc * sb * sa - sc * ca, cc * sb * ca + sc * sa,
         sc * cb, sc * sb * sa + cc * ca, sc * sb * ca - cc * sa,
         -sb, cb * sa, cb * ca
      };
   }

   static float[] rotateAbout(float[] p, float[] o, float[] m) {
      float x = p[0] - o[0], y = p[1] - o[1], z = p[2] - o[2];
      return new float[]{
         m[0] * x + m[1] * y + m[2] * z + o[0],
         m[3] * x + m[4] * y + m[5] * z + o[1],
         m[6] * x + m[7] * y + m[8] * z + o[2]
      };
   }

   /** 四边形法线 (v2 - v0) × (v3 - v1)，已归一化。q 每顶点 8 个 float。 */
   static float[] quadNormal(float[] q) {
      float ax = q[16] - q[0], ay = q[17] - q[1], az = q[18] - q[2];
      float bx = q[24] - q[8], by = q[25] - q[9], bz = q[26] - q[10];
      float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
      float len = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
      return len < 1.0E-8F ? new float[]{0, 1, 0} : new float[]{nx / len, ny / len, nz / len};
   }

   /**
    * 骨骼局部变换：T(位置) · T(枢轴) · R(旋转) · S(缩放) · T(-枢轴)，写入 out。
    * rot 为度（G 系），pos 为像素。
    */
   static void local(float[] out, float[] pivot, float rx, float ry, float rz, float px, float py, float pz, float sx, float sy, float sz) {
      float[] r = rotation(rx, ry, rz);
      for (int row = 0; row < 3; row++) {
         out[row * 4] = r[row * 3] * sx;
         out[row * 4 + 1] = r[row * 3 + 1] * sy;
         out[row * 4 + 2] = r[row * 3 + 2] * sz;
         // 平移 = pos + pivot - (R·S)·pivot
         out[row * 4 + 3] = (row == 0 ? px : row == 1 ? py : pz) + pivot[row]
            - (out[row * 4] * pivot[0] + out[row * 4 + 1] * pivot[1] + out[row * 4 + 2] * pivot[2]);
      }
   }

   /** out = a · b。 */
   static void mul(float[] out, float[] a, float[] b) {
      float[] o = new float[12];
      for (int row = 0; row < 3; row++) {
         for (int col = 0; col < 4; col++) {
            float v = a[row * 4] * b[col] + a[row * 4 + 1] * b[4 + col] + a[row * 4 + 2] * b[8 + col];
            if (col == 3) {
               v += a[row * 4 + 3];
            }

            o[row * 4 + col] = v;
         }
      }

      System.arraycopy(o, 0, out, 0, 12);
   }
}
