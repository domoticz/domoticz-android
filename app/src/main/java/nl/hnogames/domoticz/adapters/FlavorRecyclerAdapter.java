
package nl.hnogames.domoticz.adapters;

import android.app.Activity;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.PorterDuff;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.OvalShape;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.StyleRes;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.DynamicColors;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.theme.AppTheme;
import nl.hnogames.domoticz.theme.ThemeManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Project: ThemeEngineTest
 * Package: nl.hnogames.domoticz.adapters
 * Created by drew.heavner on 6/8/16.
 */

public class FlavorRecyclerAdapter extends RecyclerView.Adapter<FlavorRecyclerAdapter.FlavorViewHolder> {

    /***********************************************************************************************
     *
     * Variables
     *
     */

    private final LayoutInflater mInflater;
    private final List<AppTheme> mItems;

    private OnItemClickListener mItemClickListener;
    private AppTheme mCurrentFlavor;

    public FlavorRecyclerAdapter(Activity activity) {
        setHasStableIds(true);
        mInflater = activity.getLayoutInflater();
        mItems = new ArrayList<>();
    }

    /***********************************************************************************************
     *
     * Helper Methods
     *
     */

    public void setItemClickListener(OnItemClickListener itemClickListener) {
        this.mItemClickListener = itemClickListener;
    }

    public void setCurrentFlavor(AppTheme currentFlavor) {
        int previousIndex = -1;
        if (mCurrentFlavor != null) previousIndex = mItems.indexOf(mCurrentFlavor);

        // Set the current flavor
        mCurrentFlavor = currentFlavor;

        // Update old position if existed
        if (previousIndex != -1) {
            notifyItemChanged(previousIndex);
        }

        // Update the new position
        int index = mItems.indexOf(mCurrentFlavor);
        if (index != -1) {
            notifyItemChanged(index);
        }

    }

    public void addAll(List<AppTheme> flavors) {
        mItems.clear();
        mItems.addAll(flavors);
        notifyDataSetChanged();
    }

    /***********************************************************************************************
     *
     * Adapter Methods
     *
     */

    @Override
    public FlavorViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        return FlavorViewHolder.create(mInflater, parent);
    }

    @Override
    public void onBindViewHolder(final FlavorViewHolder holder, final int position) {
        final AppTheme item = mItems.get(position);

        holder.itemView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mItemClickListener != null)
                    mItemClickListener.onItemClicked(v, item, holder.getAdapterPosition());
            }
        });

        holder.bind(item, item.equals(mCurrentFlavor));
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @Override
    public long getItemId(int position) {
        AppTheme item = mItems.get(position);
        if (item != null) {
            return item.getIndex();
        }
        return super.getItemId(position);
    }

    /***********************************************************************************************
     *
     * Listeners
     *
     */

    public interface OnItemClickListener {
        void onItemClicked(View view, AppTheme item, int position);
    }

    /***********************************************************************************************
     *
     * ViewHolder
     *
     */

    static class FlavorViewHolder extends RecyclerView.ViewHolder implements View.OnClickListener {

        TextView mTitle;
        ImageView mPrimary, mDark, mAccent;
        ImageView mIndicator;
        ViewGroup mOptionsGroup;
        com.google.android.material.button.MaterialButton mOptSystem, mOptOff, mOptOn;

        FlavorViewHolder(View itemView) {
            super(itemView);
            mTitle = itemView.findViewById(R.id.title);
            mPrimary = itemView.findViewById(R.id.primaryColor);
            mDark = itemView.findViewById(R.id.primaryColorDark);
            mAccent = itemView.findViewById(R.id.accentColor);
            mIndicator = itemView.findViewById(R.id.indicator);
            mOptionsGroup = itemView.findViewById(R.id.daynight_options);
            mOptSystem = mOptionsGroup.findViewById(R.id.opt_system);
            mOptOff = mOptionsGroup.findViewById(R.id.opt_off);
            mOptOn = mOptionsGroup.findViewById(R.id.opt_on);
        }

        static FlavorViewHolder create(LayoutInflater inflater, ViewGroup parent) {
            View view = inflater.inflate(R.layout.item_layout_flavor, parent, false);
            return new FlavorViewHolder(view);
        }

        void bind(AppTheme flavor, boolean isCurrentFlavor) {
            mTitle.setText(flavor.getNameRes());

            // Pull colors
            int primary, primaryDark, accent;
            if (flavor == AppTheme.DYNAMIC) {
                // The dynamic colours only exist in a context wrapped with the dynamic overlay
                Context dynamic = DynamicColors.wrapContextIfAvailable(itemView.getContext(), flavor.getStyleRes());
                primary = getColorAttr(dynamic, androidx.appcompat.R.attr.colorPrimary);
                primaryDark = getColorAttr(dynamic, com.google.android.material.R.attr.colorPrimaryContainer);
                accent = getColorAttr(dynamic, com.google.android.material.R.attr.colorTertiary);
            } else {
                primary = getColorAttr(itemView.getContext(), flavor.getStyleRes(), androidx.appcompat.R.attr.colorPrimary);
                primaryDark = getColorAttr(itemView.getContext(), flavor.getStyleRes(), androidx.appcompat.R.attr.colorPrimaryDark);
                accent = getColorAttr(itemView.getContext(), flavor.getStyleRes(), androidx.appcompat.R.attr.colorAccent);
            }

            // Set Colors
            mPrimary.setBackground(generateDrawable(primary));
            mDark.setBackground(generateDrawable(primaryDark));
            mAccent.setBackground(generateDrawable(accent));

            // Set indicator visibility
            mIndicator.setVisibility(isCurrentFlavor ? View.VISIBLE : View.GONE);
            mOptionsGroup.setVisibility(flavor.isDayNight() && isCurrentFlavor ? View.VISIBLE : View.GONE);

            // Set the current option as selected
            int mode = ThemeManager.getNightMode(itemView.getContext());
            bindOptions(mode);

        }

        /** Resolves a colour attribute from the given style (0 when it is not defined). */
        static int getColorAttr(Context context, @StyleRes int style, int attr) {
            TypedArray a = context.obtainStyledAttributes(style, new int[]{attr});
            int color = a.getColor(0, 0);
            a.recycle();
            return color;
        }

        /** Resolves a colour attribute from the context theme (0 when it is not defined). */
        static int getColorAttr(Context context, int attr) {
            TypedArray a = context.obtainStyledAttributes(new int[]{attr});
            int color = a.getColor(0, 0);
            a.recycle();
            return color;
        }

        static int dipToPx(Context context, float dp) {
            return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp,
                    context.getResources().getDisplayMetrics());
        }

        ShapeDrawable generateDrawable(@ColorInt int color) {
            ShapeDrawable d = new ShapeDrawable(new OvalShape());
            d.setIntrinsicWidth(dipToPx(itemView.getContext(), 24));
            d.setIntrinsicHeight(dipToPx(itemView.getContext(), 24));
            d.setColorFilter(color, PorterDuff.Mode.SRC_ATOP);
            return d;
        }

        void checkMode(com.google.android.material.button.MaterialButton btn, int mode, int desired) {
            int color = getColorAttr(itemView.getContext(), mode == desired ? androidx.appcompat.R.attr.colorAccent : android.R.attr.textColorPrimary);
            btn.setTextColor(color);
            btn.setOnClickListener(this);
        }

        void bindOptions(int mode) {
            checkMode(mOptSystem, mode, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
            checkMode(mOptOff, mode, AppCompatDelegate.MODE_NIGHT_NO);
            checkMode(mOptOn, mode, AppCompatDelegate.MODE_NIGHT_YES);
        }

        @SuppressWarnings("WrongConstant")
        @Override
        public void onClick(View v) {
            int i = v.getId();
            int mode = 0;
            if (i == R.id.opt_system) {
                mode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
            } else if (i == R.id.opt_off) {
                mode = AppCompatDelegate.MODE_NIGHT_NO;
            } else if (i == R.id.opt_on) {
                mode = AppCompatDelegate.MODE_NIGHT_YES;
            }

            ThemeManager.setNightMode(itemView.getContext(), mode);
            ThemeManager.applyNightMode(itemView.getContext());
            bindOptions(mode);
        }
    }
}
