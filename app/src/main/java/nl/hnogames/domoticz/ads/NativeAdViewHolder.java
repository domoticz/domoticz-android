package nl.hnogames.domoticz.ads;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.StaggeredGridLayoutManager;

import com.google.android.gms.ads.nativead.NativeAd;

import nl.hnogames.domoticz.R;

/** Holder of the native ad item. The item takes no space until an ad is available. */
public class NativeAdViewHolder extends RecyclerView.ViewHolder {
    private final TemplateView adView;
    private Boolean shown = null; // null until the first bind
    private final int marginLeft, marginTop, marginRight, marginBottom;

    public NativeAdViewHolder(View itemView) {
        super(itemView);
        adView = itemView.findViewById(R.id.adview);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) itemView.getLayoutParams();
        // In a StaggeredGridLayoutManager the ad takes the whole row too (grid managers use AdSpanSizeLookup).
        if (lp instanceof StaggeredGridLayoutManager.LayoutParams)
            ((StaggeredGridLayoutManager.LayoutParams) lp).setFullSpan(true);
        marginLeft = lp.leftMargin;
        marginTop = lp.topMargin;
        marginRight = lp.rightMargin;
        marginBottom = lp.bottomMargin;
    }

    /** Shows [ad], or hides the whole item (gone, zero height, no margins) when it is null. */
    public void bind(@Nullable NativeAd ad) {
        boolean show = ad != null;
        if (shown == null || shown != show) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) itemView.getLayoutParams();
            if (show) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                lp.setMargins(marginLeft, marginTop, marginRight, marginBottom);
            } else {
                lp.height = 0;
                lp.setMargins(0, 0, 0, 0);
            }
            itemView.setLayoutParams(lp);
            itemView.setVisibility(show ? View.VISIBLE : View.GONE);
            shown = show;
        }
        if (!show)
            return;
        adView.setStyles(new NativeTemplateStyle.Builder().build());
        adView.setNativeAd(ad);
        adView.setVisibility(View.VISIBLE);
    }
}
