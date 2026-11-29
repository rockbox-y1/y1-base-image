package org.y1helm.launcher;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.BitmapDrawable;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

public final class UiTweaks {

    private static final Map<String, Bitmap> SOURCE = new HashMap<String, Bitmap>();
    private static final Map<String, Bitmap> PAINTED = new HashMap<String, Bitmap>();

    private UiTweaks() {
    }

    public static Bitmap tintedBitmap(Context context, int resource, int dp, int color) {
        Resources res = context.getResources();
        int px = Math.round(dp * res.getDisplayMetrics().density);
        String paintedKey = resource + "@" + px + "/" + Integer.toHexString(color);
        Bitmap painted = PAINTED.get(paintedKey);
        if (painted != null) {
            return painted;
        }
        String sourceKey = resource + "@" + px;
        Bitmap source = SOURCE.get(sourceKey);
        if (source == null) {
        BitmapFactory.Options inlined_decode_options_0 = new BitmapFactory.Options();
        inlined_decode_options_0.inScaled = false;
            source = (BitmapFactory.decodeResource(res, resource, inlined_decode_options_0));
            if (source == null) {
                return null;
            }
            if (source.getWidth() != px || source.getHeight() != px) {
                source = Bitmap.createScaledBitmap(source, px, px, true);
            }
            SOURCE.put(sourceKey, source);
        }
        Bitmap out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        paint.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
        canvas.drawBitmap(source, 0, 0, paint);
        PAINTED.put(paintedKey, out);
        return out;
    }

    public static void setGlyph(ImageView view, int resource, int dp, int color) {
        Bitmap bitmap = tintedBitmap(view.getContext(), resource, dp, color);
        view.setImageDrawable(bitmap == null ? null
                : new BitmapDrawable(view.getResources(), bitmap));
    }

    /** A dark offset under text keeps small letters readable */
    public static void shadow(TextView view) {
        view.setShadowLayer(0, 0, 1, 0xA0000000);
    }



}
