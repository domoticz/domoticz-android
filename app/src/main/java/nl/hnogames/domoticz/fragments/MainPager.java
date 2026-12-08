
package nl.hnogames.domoticz.fragments;

import android.content.Context;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RelativeLayout;

import java.util.ArrayList;
import java.util.List;

import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentStatePagerAdapter;
import androidx.viewpager.widget.ViewPager;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import nl.hnogames.domoticz.MainActivity;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.app.DomoticzCardFragment;
import nl.hnogames.domoticz.app.DomoticzDashboardFragment;
import nl.hnogames.domoticz.app.DomoticzRecyclerFragment;
import nl.hnogames.domoticz.app.RefreshFragment;
import nl.hnogames.domoticz.interfaces.DomoticzFragmentListener;
import nl.hnogames.domoticz.utils.InsetsUtil;
import nl.hnogames.domoticz.utils.SharedPrefUtil;

public class MainPager extends RefreshFragment implements DomoticzFragmentListener {
    private static final String TAG = MainPager.class.getSimpleName();
    private Context context;
    private FragmentStatePagerAdapter adapterViewPager;
    private BottomNavigationView bottomNavigation;
    private ViewPager vpPager;
    private SharedPrefUtil mSharedPrefs;
    private RelativeLayout root;
    private int startupScreen = 0;
    private boolean useTopSwitcher;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Override
    public void RefreshFragment() {
        try {
            Fragment f = (Fragment) vpPager
                    .getAdapter()
                    .instantiateItem(vpPager, vpPager.getCurrentItem());
            if (f instanceof DomoticzRecyclerFragment) {
                ((DomoticzRecyclerFragment) f).refreshFragment();
            } else if (f instanceof DomoticzCardFragment) {
                ((DomoticzCardFragment) f).refreshFragment();
            } else if (f instanceof DomoticzDashboardFragment) {
                ((DomoticzDashboardFragment) f).refreshFragment();
            } else if (f instanceof RefreshFragment) {
                ((RefreshFragment) f).RefreshFragment();
            }
        } catch (Exception ex) {
        }
    }

    @Override
    public void Filter(String newText) {
        try {
            Fragment n = (Fragment) vpPager
                    .getAdapter()
                    .instantiateItem(vpPager, vpPager.getCurrentItem());
            if (n instanceof DomoticzDashboardFragment) {
                ((DomoticzDashboardFragment) n).Filter(newText);
            } else if (n instanceof DomoticzRecyclerFragment) {
                ((DomoticzRecyclerFragment) n).Filter(newText);
            } else if (n instanceof RefreshFragment) {
                ((RefreshFragment) n).Filter(newText);
            }
        } catch (Exception ex) {
        }
    }

    @Override
    public void sortFragment(String selectedSort) {
        try {
            Fragment f = (Fragment) vpPager
                    .getAdapter()
                    .instantiateItem(vpPager, vpPager.getCurrentItem());
            if (f instanceof DomoticzRecyclerFragment) {
                ((DomoticzRecyclerFragment) f).sortFragment(selectedSort);
            } else if (f instanceof DomoticzDashboardFragment) {
                ((DomoticzDashboardFragment) f).sortFragment(selectedSort);
            } else if (f instanceof RefreshFragment) {
                ((RefreshFragment) f).sortFragment(selectedSort);
            }
        } catch (Exception ex) {
        }
    }

    @Override
    public View onCreateView(LayoutInflater inflater,
                             ViewGroup container,
                             Bundle savedInstanceState) {
        if (mSharedPrefs == null)
            mSharedPrefs = new SharedPrefUtil(getActivity());
        root = (RelativeLayout) inflater.inflate(R.layout.mainpager, null);
        initViews();
        return root;
    }

    @Override
    public void onDestroyView() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).clearBottomBarOwner(this);
            ((MainActivity) getActivity()).hideTopSwitcher(this);
        }
        super.onDestroyView();
    }

    @NonNull
    private void initViews() {
        vpPager = root.findViewById(R.id.vpPager);
        bottomNavigation = root.findViewById(R.id.BottomNavigation);
        useTopSwitcher = getActivity() instanceof MainActivity && getResources().getBoolean(R.bool.use_top_switcher);
        if (useTopSwitcher) {
            // Wide screen: the switcher lives in the app bar; the pager fills to the bottom and the list applies the bottom inset
            bottomNavigation.setVisibility(View.GONE);
            RelativeLayout.LayoutParams lp = (RelativeLayout.LayoutParams) vpPager.getLayoutParams();
            lp.removeRule(RelativeLayout.ABOVE);
            lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            vpPager.setLayoutParams(lp);
        } else {
            // The bar extends under the navigation bar; the activity then skips its own bottom inset
            InsetsUtil.padBottomForBottomBar(bottomNavigation);
            if (getActivity() instanceof MainActivity)
                ((MainActivity) getActivity()).setBottomBarOwner(this);
        }
        adapterViewPager = new MainPagerAdapter(((AppCompatActivity) context), 3);
        vpPager.setAdapter(adapterViewPager);
        vpPager.addOnPageChangeListener(new ViewPager.OnPageChangeListener() {
            @Override
            public void onPageScrolled(int position, float v, int i1) {
            }

            @Override
            public void onPageSelected(int position) {
                bottomNavigation.getMenu().getItem(position).setChecked(true);
                if (useTopSwitcher)
                    ((MainActivity) getActivity()).selectTopSwitcher(position);
                SetTitle(GetTitle(position));
                if (getActivity() instanceof MainActivity)
                    ((MainActivity) getActivity()).clearSearch();
                RefreshFragment();
            }

            @Override
            public void onPageScrollStateChanged(int i) {
            }
        });

        vpPager.setCurrentItem(startupScreen);
        SetTitle(GetTitle(startupScreen));
        if (useTopSwitcher) {
            List<MainActivity.SwitcherItem> items = new ArrayList<>();
            for (int i = 0; i < bottomNavigation.getMenu().size(); i++) {
                MenuItem mi = bottomNavigation.getMenu().getItem(i);
                items.add(new MainActivity.SwitcherItem(mi.getTitle(), mi.getIcon()));
            }
            ((MainActivity) getActivity()).showTopSwitcher(this, items, vpPager.getCurrentItem(), position -> vpPager.setCurrentItem(position)); // onPageSelected updates title, search and refresh
        }
        bottomNavigation.setOnNavigationItemSelectedListener(new BottomNavigationView.OnNavigationItemSelectedListener() {
            @Override
            public boolean onNavigationItemSelected(@NonNull MenuItem item) {
                int itemId = item.getItemId();
                if (itemId == R.id.bbn_dashboard) {
                    vpPager.setCurrentItem(0);
                    SetTitle(GetTitle(0));
                } else if (itemId == R.id.bbn_switches) {
                    vpPager.setCurrentItem(1);
                    SetTitle(GetTitle(1));
                } else if (itemId == R.id.bbn_scenes) {
                    vpPager.setCurrentItem(2);
                    SetTitle(GetTitle(2));
                }
                if (getActivity() instanceof MainActivity)
                    ((MainActivity) getActivity()).clearSearch();
                RefreshFragment();
                return false;
            }
        });
    }

    public int GetTitle(int position) {
        switch (position) {
            case 0:
                return R.string.title_dashboard;
            case 1:
                return R.string.title_switches;
            case 2:
                return R.string.title_scenes;
            default:
                return R.string.title_dashboard;
        }
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        this.context = context;
        SetTitle(R.string.title_dashboard);
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        onAttachFragment(this);
        super.onActivityCreated(savedInstanceState);
    }

    private void SetTitle(int title) {
        if (getActionBar() != null)
            getActionBar().setTitle(title);
    }

    public ActionBar getActionBar() {
        return ((AppCompatActivity) context).getSupportActionBar();
    }

    @Override
    public void onConnectionOk() {
        Log.i(TAG, "Connection OK MainPager");
    }

    @Override
    public void onConnectionFailed() {
        Log.i(TAG, "Connection Failed MainPager");
    }

    public void SetStartupScreen(int screen) {
        startupScreen = screen;
    }

    public static class MainPagerAdapter extends FragmentStatePagerAdapter {
        private final int mCount;

        public MainPagerAdapter(final AppCompatActivity activity, int count) {
            super(activity.getSupportFragmentManager());
            this.mCount = count;
        }

        // Returns total number of pages
        @Override
        public int getCount() {
            return mCount;
        }

        // Returns the fragment to display for that page
        @Override
        public Fragment getItem(int position) {
            switch (position) {
                case 0:
                    return new Dashboard();
                case 1:
                    return new Switches();
                case 2:
                    return new Scenes();
                default:
                    return null;
            }
        }

        // Returns the page title for the top indicator
        @Override
        public CharSequence getPageTitle(int position) {
            return "Page " + position;
        }
    }
}