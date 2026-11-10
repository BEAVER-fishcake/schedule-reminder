package com.moshang.schedule;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** 相册图片 → 长边压缩 → 摆正方向 → JPEG → data URL（给视觉模型用） */
public final class ImageUtil {

    /** 长边上限。1400px 够看清课表/通知截图上的字，压完一般在 200KB 以内 */
    public static final int MAX_EDGE = 1400;
    /** 气泡与附件条里显示的小图边长 */
    public static final int THUMB_EDGE = 260;
    /** JPEG 初始质量；超过体积上限会逐级降质 */
    public static final int QUALITY = 80;
    /** base64 前的字节上限，太大有些网关会直接拒 */
    private static final int MAX_BYTES = 900 * 1024;

    private ImageUtil() {
    }

    /** 编码结果：dataUrl 交给模型，thumb 给界面显示 */
    public static class Encoded {
        public final String dataUrl;
        public final Bitmap thumb;
        public final int width;
        public final int height;
        public final int bytes;

        Encoded(String dataUrl, Bitmap thumb, int w, int h, int bytes) {
            this.dataUrl = dataUrl;
            this.thumb = thumb;
            this.width = w;
            this.height = h;
            this.bytes = bytes;
        }
    }

    /** 在子线程调用 */
    public static Encoded encode(Context ctx, Uri uri) throws Exception {
        if (uri == null) throw new Exception("没有选中图片");
        Bitmap bmp = decodeScaled(ctx, uri);
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            int q = QUALITY;
            bmp.compress(Bitmap.CompressFormat.JPEG, q, bos);
            while (bos.size() > MAX_BYTES && q > 40) {
                q -= 10;
                bos.reset();
                bmp.compress(Bitmap.CompressFormat.JPEG, q, bos);
            }
            byte[] jpg = bos.toByteArray();
            if (jpg.length == 0) throw new Exception("图片编码失败");
            String url = "data:image/jpeg;base64," + Base64.encodeToString(jpg, Base64.NO_WRAP);

            Bitmap thumb = scaleDown(bmp, THUMB_EDGE);
            if (thumb == bmp) {
                // 小图会原样返回，不能让它跟原件一起被回收
                thumb = bmp.copy(Bitmap.Config.ARGB_8888, false);
                if (thumb == null) throw new Exception("缩略图生成失败");
            }
            return new Encoded(url, thumb, bmp.getWidth(), bmp.getHeight(), jpg.length);
        } finally {
            if (!bmp.isRecycled()) bmp.recycle();
        }
    }

    /** 两段解码：先读尺寸定采样率，再真正解码，避免大图 OOM */
    private static Bitmap decodeScaled(Context ctx, Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        InputStream in = ctx.getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("打不开这张图片");
        try {
            BitmapFactory.decodeStream(in, null, bounds);
        } finally {
            closeQuietly(in);
        }
        int w = bounds.outWidth;
        int h = bounds.outHeight;
        if (w <= 0 || h <= 0) throw new Exception("这不是一张能识别的图片");

        int sample = 1;
        while (Math.max(w, h) / (sample * 2) >= MAX_EDGE) sample *= 2;

        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inSampleSize = sample;
        Bitmap raw;
        in = ctx.getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("打不开这张图片");
        try {
            raw = BitmapFactory.decodeStream(in, null, opt);
        } finally {
            closeQuietly(in);
        }
        if (raw == null) throw new Exception("图片解码失败，格式可能不受支持");

        int deg = rotationOf(ctx, uri);
        Bitmap upright = rotate(raw, deg);
        return scaleDown(upright, MAX_EDGE);
    }

    /** 相册里的照片常靠 EXIF 记录方向，不摆正会让模型看到横躺的图 */
    private static int rotationOf(Context ctx, Uri uri) {
        InputStream in = null;
        try {
            in = ctx.getContentResolver().openInputStream(uri);
            if (in == null) return 0;
            ExifInterface ex = new ExifInterface(in);
            int o = ex.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            if (o == ExifInterface.ORIENTATION_ROTATE_90) return 90;
            if (o == ExifInterface.ORIENTATION_ROTATE_180) return 180;
            if (o == ExifInterface.ORIENTATION_ROTATE_270) return 270;
            return 0;
        } catch (Throwable t) {
            return 0;
        } finally {
            closeQuietly(in);
        }
    }

    private static Bitmap rotate(Bitmap src, int deg) {
        if (deg == 0) return src;
        Matrix m = new Matrix();
        m.postRotate(deg);
        Bitmap out = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
        if (out != src) src.recycle();
        return out;
    }

    private static Bitmap scaleDown(Bitmap src, int maxEdge) {
        int w = src.getWidth();
        int h = src.getHeight();
        int longEdge = Math.max(w, h);
        if (longEdge <= maxEdge) return src;
        float k = (float) maxEdge / longEdge;
        int nw = Math.max(1, Math.round(w * k));
        int nh = Math.max(1, Math.round(h * k));
        Bitmap out = Bitmap.createScaledBitmap(src, nw, nh, true);
        if (out != src) src.recycle();
        return out;
    }

    private static void closeQuietly(InputStream in) {
        if (in == null) return;
        try {
            in.close();
        } catch (Exception ignored) {
        }
    }
}
