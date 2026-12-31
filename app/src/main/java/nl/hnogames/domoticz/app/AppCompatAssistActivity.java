package nl.hnogames.domoticz.app;

import android.app.assist.AssistContent;
import android.content.Intent;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.AppBarLayout;

import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.security.AppLock;
import nl.hnogames.domoticz.utils.InsetsUtil;

import nl.hnogames.domoticz.theme.ThemeManager;

import org.json.JSONException;
import org.json.JSONObject;

public class AppCompatAssistActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // The theme must be set before super.onCreate so it is in effect when the window is created
        ThemeManager.apply(this);
        // Enable edge-to-edge display for Android 15+ compatibility
        EdgeToEdge.enable(this);
        ThemeManager.updateStatusBarContrast(this);
        super.onCreate(savedInstanceState);
    }

    /** The app lock allows longer for a trip to another app which the app started itself. */
    @Override
    public void startActivityForResult(@NonNull Intent intent, int requestCode, @Nullable Bundle options) {
        super.startActivityForResult(intent, requestCode, options);
        // after super: a start which failed is no trip
        AppLock.startingForResult(this, intent, requestCode);
    }

    @Override
    public void setContentView(int layoutResID) {
        super.setContentView(layoutResID);
        applyWindowInsets();
    }

    /**
     * Edge-to-edge insets for the standard "toolbar screen": a CoordinatorLayout with an AppBarLayout
     * (R.id.appBar) and one scrolling sibling (ScrollingViewBehavior).
     * <ul>
     * <li>The AppBarLayout handles the top inset itself (fitsSystemWindows), so the toolbar sits below
     * the status bar while its background is drawn behind it.</li>
     * <li>The toolbar gets the landscape cutout / side bar padding.</li>
     * <li>The scrolling content gets the bottom (navigation bar, keyboard) and horizontal padding with
     * clipToPadding off, so it scrolls behind the transparent bars but its last row stays reachable.</li>
     * </ul>
     * Activities with a different structure override this (see MainActivity) instead of relying on
     * view names.
     */
    protected void applyWindowInsets() {
        AppBarLayout appBar = findViewById(R.id.appBar);
        if (appBar == null) {
            return;
        }
        InsetsUtil.applyTopToAppBar(appBar);

        View toolbar = appBar.findViewById(R.id.toolbar);
        if (toolbar != null && toolbar.getParent() == appBar) {
            InsetsUtil.padHorizontalCutout(toolbar);
        }

        if (appBar.getParent() instanceof CoordinatorLayout) {
            CoordinatorLayout coordinator = (CoordinatorLayout) appBar.getParent();
            for (int i = 0; i < coordinator.getChildCount(); i++) {
                View child = coordinator.getChildAt(i);
                if (child == appBar) continue;
                CoordinatorLayout.LayoutParams lp = (CoordinatorLayout.LayoutParams) child.getLayoutParams();
                if (lp.getBehavior() instanceof AppBarLayout.ScrollingViewBehavior) {
                    if (child.getId() == R.id.main && child instanceof ViewGroup) {
                        // Fragment host: a hosted list may take over the bottom inset, see InsetsUtil.padBottomForHostedList
                        InsetsUtil.padHostedContent((ViewGroup) child);
                    } else if (child instanceof NestedScrollView || child instanceof AbsListView || child instanceof RecyclerView) {
                        InsetsUtil.padScrollingContent(child);
                    } else {
                        InsetsUtil.padContainer(child);
                    }
                }
            }
        }
    }

    /**
     * For screens that profit from the whole display (graphs, floorplan, camera): hide the system bars
     * while a phone is in landscape. Call after setContentView.
     */
    protected void enableImmersiveInPhoneLandscape() {
        InsetsUtil.immersiveInPhoneLandscape(getWindow(), getWindow().getDecorView());
    }

    @Override
    public void onProvideAssistContent(AssistContent outContent) {
        super.onProvideAssistContent(outContent);
        try {
            outContent.setStructuredData(
                    new JSONObject()
                            .put("@type", "SoftwareApplication")
                            .put("author", "Domoticz")
                            .put("name", "Domoticz")
                            .put("id", "http://www.domoticz.com")
                            .put("description", "Domoticz is a very light weight home automation system that lets you monitor and configure miscellaneous devices, including lights, switches, various sensors/meters like temperature, rainfall, wind, ultraviolet (UV) radiation, electricity usage/production, gas consumption, water consumption and many more."
                            ).toString()
            );
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }
}
