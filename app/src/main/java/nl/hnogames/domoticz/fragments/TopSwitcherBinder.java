package nl.hnogames.domoticz.fragments;

import android.app.Activity;
import android.view.MenuItem;

import androidx.fragment.app.Fragment;
import androidx.viewpager.widget.ViewPager;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import java.util.ArrayList;
import java.util.List;

import nl.hnogames.domoticz.MainActivity;

/**
 * Shared glue between a pager fragment (MainPager, TemperatureMainPager) and the wide-screen top
 * switcher of {@link MainActivity}. The fragment is the owner of the switcher, so calls from a pager
 * that has been replaced are ignored.
 */
final class TopSwitcherBinder {
    private TopSwitcherBinder() {
    }

    /** Builds the switcher from the bottom navigation menu and keeps it in sync with the pager. */
    static void show(Fragment owner, ViewPager pager, BottomNavigationView nav) {
        Activity a = owner.getActivity();
        if (!(a instanceof MainActivity)) return;
        List<MainActivity.SwitcherItem> items = new ArrayList<>();
        for (int i = 0; i < nav.getMenu().size(); i++) {
            MenuItem mi = nav.getMenu().getItem(i);
            items.add(new MainActivity.SwitcherItem(mi.getTitle(), mi.getIcon()));
        }
        // onPageSelected updates title, search and refresh
        ((MainActivity) a).showTopSwitcher(owner, items, pager.getCurrentItem(), pager::setCurrentItem);
    }

    static void select(Fragment owner, int position) {
        Activity a = owner.getActivity();
        if (a instanceof MainActivity) ((MainActivity) a).selectTopSwitcher(owner, position);
    }

    static void hide(Fragment owner) {
        Activity a = owner.getActivity();
        if (a instanceof MainActivity) ((MainActivity) a).hideTopSwitcher(owner);
    }
}
