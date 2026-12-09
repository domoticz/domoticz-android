package nl.hnogames.domoticz.utils;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.ContextThemeWrapper;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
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
 * The tint behaviour (on/off colours, recycling) has no unit test because it needs Robolectric.
 */
public final class DeviceIconBinder {
    private DeviceIconBinder() {
    }

    /**
     * Shows the filled (on) or outlined/idle (off) variant of the icon and remembers the pair on the view,
     * so {@link #setOn(ImageView, boolean)} can switch it later without recomputing the mapping.
     * On uses the row's own tint; off uses colorOnSurfaceVariant (grey), because several pairs have the same
     * outline and fill glyph and the tint is then the only difference.
     */
    public static void bind(@NonNull ImageView view, @NonNull DomoticzIcons.DeviceIcon icon, boolean on) {
        view.setTag(R.id.device_icon_pair, icon);
        show(view, icon.forState(on), on);
    }

    /**
     * Shows the filled (on) or outlined (off) variant with an explicit tint. Used by the device card, which colours
     * the glyph from its icon-cell role. The view is not remembered for {@link #setOn(ImageView, boolean)}.
     */
    public static void bind(@NonNull ImageView view, @NonNull DomoticzIcons.DeviceIcon icon, boolean on, @ColorInt int tint) {
        view.setTag(R.id.device_icon_pair, null);
        ImageViewCompat.setImageTintList(view, ColorStateList.valueOf(tint));
        view.setImageResource(icon.forState(on));
    }

    /**
     * Shows a fixed icon that has no on/off state (always the on tint).
     */
    public static void bind(@NonNull ImageView view, @DrawableRes int res) {
        view.setTag(R.id.device_icon_pair, null);
        show(view, res, true);
    }

    /**
     * Switches a view previously bound with {@link #bind(ImageView, DomoticzIcons.DeviceIcon, boolean)} to the on or off variant.
     */
    public static void setOn(@NonNull ImageView view, boolean on) {
        Object pair = view.getTag(R.id.device_icon_pair);
        if (pair instanceof DomoticzIcons.DeviceIcon)
            show(view, ((DomoticzIcons.DeviceIcon) pair).forState(on), on);
    }

    private static void show(ImageView view, @DrawableRes int res, boolean on) {
        // The row's layout tint (app:tint, normally colorAccent) is the "on" tint. It is read once, before the
        // first off bind replaces it, and kept on the view so recycled rows always start from the same colour.
        ColorStateList onTint = (ColorStateList) view.getTag(R.id.device_icon_on_tint);
        if (onTint == null) {
            onTint = ImageViewCompat.getImageTintList(view);
            if (onTint == null)
                onTint = ColorStateList.valueOf(MaterialColors.getColor(view, androidx.appcompat.R.attr.colorControlNormal, Color.GRAY));
            view.setTag(R.id.device_icon_on_tint, onTint);
        }
        ColorStateList tint = on ? onTint
                : ColorStateList.valueOf(MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY));
        ImageViewCompat.setImageTintList(view, tint);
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
