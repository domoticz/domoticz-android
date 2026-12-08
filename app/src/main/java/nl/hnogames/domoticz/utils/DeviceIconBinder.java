package nl.hnogames.domoticz.utils;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.ContextThemeWrapper;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.color.MaterialColors;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticzapi.DomoticzIcons;

/**
 * Binds device icons (local vector resources) synchronously: no Picasso, no flicker on recycled rows.
 * Rows keep the tint from their layout ({@code app:tint}); an ImageView without one gets colorControlNormal.
 */
public final class DeviceIconBinder {
    private DeviceIconBinder() {
    }

    /**
     * Shows the filled (on) or outlined/idle (off) variant of the icon and remembers the pair on the view,
     * so {@link #setOn(ImageView, boolean)} can switch it later without recomputing the mapping.
     */
    public static void bind(@NonNull ImageView view, @NonNull DomoticzIcons.DeviceIcon icon, boolean on) {
        view.setTag(R.id.device_icon_pair, icon);
        show(view, icon.forState(on));
    }

    /**
     * Shows a fixed icon that has no on/off state.
     */
    public static void bind(@NonNull ImageView view, @DrawableRes int res) {
        view.setTag(R.id.device_icon_pair, null);
        show(view, res);
    }

    /**
     * Switches a view previously bound with {@link #bind(ImageView, DomoticzIcons.DeviceIcon, boolean)} to the on or off variant.
     */
    public static void setOn(@NonNull ImageView view, boolean on) {
        Object pair = view.getTag(R.id.device_icon_pair);
        if (pair instanceof DomoticzIcons.DeviceIcon)
            show(view, ((DomoticzIcons.DeviceIcon) pair).forState(on));
    }

    private static void show(ImageView view, @DrawableRes int res) {
        if (ImageViewCompat.getImageTintList(view) == null) {
            int color = MaterialColors.getColor(view, androidx.appcompat.R.attr.colorControlNormal);
            ImageViewCompat.setImageTintList(view, ColorStateList.valueOf(color));
        }
        view.setImageResource(res);
    }

    /**
     * Renders an icon to a bitmap tinted with an explicit colour, for RemoteViews and notifications.
     * The vectors tint with the theme attribute colorControlNormal, which the remote process cannot
     * resolve, so they are rendered here, in the app process, with the app theme.
     *
     * @return the bitmap, or null when the drawable cannot be loaded
     */
    @Nullable
    public static Bitmap renderTinted(@NonNull Context context, @DrawableRes int res, @ColorInt int color, int sizePx) {
        try {
            Context themed = new ContextThemeWrapper(context, R.style.AppTheme_Launch);
            Drawable drawable = AppCompatResources.getDrawable(themed, res);
            if (drawable == null) return null;
            drawable = DrawableCompat.wrap(drawable.mutate());
            DrawableCompat.setTint(drawable, color);
            Bitmap bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, sizePx, sizePx);
            drawable.draw(canvas);
            return bitmap;
        } catch (Exception e) {
            return null;
        }
    }
}
