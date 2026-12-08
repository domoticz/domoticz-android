
package nl.hnogames.domoticz.fragments;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.core.util.Pair;

import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.interfaces.datasets.ILineDataSet;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.MaterialDatePicker;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.ui.dialog.DialogFactory;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.ui.GraphMarkerView;
import nl.hnogames.domoticz.utils.MaterialColorPalette;
import nl.hnogames.domoticzapi.Containers.GraphPointInfo;
import nl.hnogames.domoticzapi.Containers.TemperatureInfo;
import nl.hnogames.domoticzapi.Interfaces.GraphDataReceiver;
import nl.hnogames.domoticzapi.Interfaces.TemperatureReceiver;

public class TempGraphs extends BaseGraphFragment {

    @SuppressWarnings("unused")
    private static final String TAG = TempGraphs.class.getSimpleName();
    private final boolean graphChill = false;
    private final boolean graphDew = false;
    private Context context;
    private ArrayList<TemperatureInfo> mTempInfos;
    private boolean graphTemp = true;
    private boolean graphHum = false;
    private boolean graphBaro = false;
    private boolean graphSet = false;
    private Integer[] selectedDevices;
    private HashMap<String, ArrayList<GraphPointInfo>> mGraphList;
    private LineChart chart;
    private View root;
    private Context mContext;
    private Integer[] selectedFilters;
    private String firstDateStr = "";
    private String endDateStr = "";
    private Pair<Long, Long> selectionDates = null;

    @Override
    public void onConnectionOk() {
    }

    @Override
    public void onConnectionFailed() {
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        mContext = context;
        onAttachFragment(this);
        this.context = context;
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        onAttachFragment(this);
        super.onActivityCreated(savedInstanceState);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setHasOptionsMenu(true);

        SetDefaultDateRange();
        GetTempDevices();
    }

    public void SetDefaultDateRange() {
        Calendar cal = Calendar.getInstance();
        SimpleDateFormat sdf2 = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());

        Date currentTime = cal.getTime();
        cal.add(Calendar.DATE, -5);
        Date prefTime = cal.getTime();
        selectionDates = new Pair<>(prefTime.getTime(), currentTime.getTime());

        firstDateStr = sdf2.format(prefTime);
        endDateStr = sdf2.format(currentTime);
    }

    public void GetTypes() {
        try {
            if (!canShowDialog()) {
                return;
            }
            if (selectedFilters == null) {
                selectedFilters = new Integer[1];
                selectedFilters[0] = 0;
            }
            String[] items = new String[4];
            items[0] = getString(R.string.temperature);
            items[1] = getString(R.string.set_point);
            items[2] = getString(R.string.humidity);
            items[3] = getString(R.string.barometer);
            DialogFactory.multiChoice(context, context.getString(R.string.filter),
                    java.util.Arrays.<CharSequence>asList(items),
                    DialogFactory.toChecked(items.length, selectedFilters),
                    context.getString(R.string.ok), context.getString(R.string.cancel), checked -> {
                        Integer[] which = DialogFactory.checkedIndices(checked);
                        selectedFilters = which;
                        if (which.length > 0) {
                            graphTemp = false;
                            for (Integer w : which) {
                                String name = items[w];
                                if (name.equals(getString(R.string.temperature)))
                                    graphTemp = true;
                                if (name.equals(getString(R.string.set_point)))
                                    graphSet = true;
                                if (name.equals(getString(R.string.humidity)))
                                    graphHum = true;
                                if (name.equals(getString(R.string.barometer)))
                                    graphBaro = true;
                            }
                            LoadData();
                        } else
                            Toast.makeText(context, context.getString(R.string.filter_graph_empty), Toast.LENGTH_SHORT).show();
                    });
        } catch (Exception ex) {
        }
    }

    public void GetTempDevices() {
        StaticHelper.getDomoticz(mContext).getTemperatures(new TemperatureReceiver() {
            @Override
            public void onReceiveTemperatures(ArrayList<TemperatureInfo> mTemperatureInfos) {
                mTempInfos = mTemperatureInfos;
                if (!canShowDialog() || mTempInfos == null || mTempInfos.isEmpty()) {
                    return;
                }
                String[] items = new String[mTempInfos.size()];
                for (int i = 0; i < mTempInfos.size(); i++)
                    items[i] = mTempInfos.get(i).getName();

                DialogFactory.multiChoice(context, context.getString(R.string.filter_devices),
                        java.util.Arrays.<CharSequence>asList(items),
                        DialogFactory.toChecked(items.length, selectedDevices),
                        context.getString(R.string.ok), context.getString(R.string.cancel), checked -> {
                            selectedDevices = DialogFactory.checkedIndices(checked);
                            LoadData();
                            if (selectedFilters == null)
                                GetTypes();
                        });
            }

            @Override
            public void onError(Exception error) {
            }
        });
    }

    public void setUpGraphView() {
        setupChartAppearance(chart, context);
        GraphMarkerView markerView = new GraphMarkerView(context, range.equals("day") || range.equals("minute"));
        markerView.setChartView(chart);
        chart.setMarker(markerView);
        XAxis xAxis = chart.getXAxis();
        if (range.equals("minute")) {
            xAxis.setValueFormatter(createHourMinuteFormatter());
        } else {
            xAxis.setValueFormatter(createDateTimeFormatter());
        }
    }

    private boolean canShowDialog() {
        if (!isAdded()) {
            return false;
        }
        Activity activity = getActivity();
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }

    public void LoadData() {
        setUpGraphView();
        mGraphList = new HashMap<>();
        if (selectedDevices != null && selectedDevices.length > 0) {
            for (int c : selectedDevices)
                getGraphs(mTempInfos.get(c).getIdx(), mTempInfos.get(c).getName());
        } else {
            Toast.makeText(context, context.getString(R.string.filter_graph_empty), Toast.LENGTH_SHORT).show();
        }
    }

    @SuppressLint("InflateParams")
    @Override
    public View onCreateView(LayoutInflater inflater,
                             ViewGroup container,
                             Bundle savedInstanceState) {
        root = inflater.inflate(R.layout.dialog_temp_graphs, null);
        chart = root.findViewById(R.id.chart);
        setUpGraphView();
        return root;
    }

    private void getGraphs(final int idx, final String name) {
        new Thread() {
            @Override
            public void run() {
                StaticHelper.getDomoticz(context).getTempGraphData(idx, firstDateStr + "T" + endDateStr, range.equals("day") ? 0 : 1,
                        graphTemp, graphChill, graphHum, graphBaro, graphDew, graphSet, new GraphDataReceiver() {
                            @Override
                            public void onReceive(ArrayList<GraphPointInfo> grphPoints) {
                                try {
                                    mGraphList.put(name, grphPoints);
                                    LineData columnData = generateData(root);
                                    if (columnData != null) {
                                        chart.setData(columnData);
                                        chart.invalidate(); // refresh
                                        getActivity().runOnUiThread(() -> {
                                            chart.setVisibility(View.VISIBLE);
                                            chart.animateX(1000);
                                            if (getActivity() != null)
                                                getActivity().invalidateOptionsMenu();
                                        });
                                    }
                                } catch (Exception ex) {
                                    if (ex.getMessage() != null)
                                        Log.e(this.getClass().getSimpleName(), ex.getMessage());
                                }
                            }

                            @Override

                            public void onError(Exception ex) {
                            }
                        });
            }
        }.start();
    }

    @SuppressWarnings("SpellCheckingInspection")
    private LineData generateData(View view) {
        try {
            ArrayList<ILineDataSet> dataSets = new ArrayList<>();
            for (Map.Entry<String, ArrayList<GraphPointInfo>> list : mGraphList.entrySet()) {
                List<LineDataSet> entries = new ArrayList<>();

                List<Entry> valuest = new ArrayList<>();
                List<Entry> valuestMin = new ArrayList<>();
                List<Entry> valuestMax = new ArrayList<>();

                List<Entry> valuesse = new ArrayList<>();
                List<Entry> valueshu = new ArrayList<>();
                List<Entry> valuesba = new ArrayList<>();

                boolean addHumidity = false;
                boolean addBarometer = false;
                boolean addTemperature = false;
                boolean addTemperatureRange = false;
                boolean addSetpoint = false;
                Calendar mydate = Calendar.getInstance();

                for (GraphPointInfo g : list.getValue()) {
                    try {
                        try {
                            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
                            mydate.setTime(sdf.parse(g.getDateTime()));
                        } catch (ParseException e) {
                            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
                            mydate.setTime(sdf.parse(g.getDateTime()));
                        }

                        if (!Float.isNaN(g.getTemperature())) {
                            addTemperature = true;
                            valuest.add(new Entry(mydate.getTimeInMillis(), g.getTemperature()));

                            if (g.hasTemperatureRange()) {
                                addTemperatureRange = true;
                                valuestMax.add(new Entry(mydate.getTimeInMillis(), g.getTemperatureMax()));
                                valuestMin.add(new Entry(mydate.getTimeInMillis(), g.getTemperatureMin()));
                            }
                        }

                        if (!Float.isNaN(g.getSetPoint())) {
                            addSetpoint = true;
                            valuesse.add(new Entry(mydate.getTimeInMillis(), g.getSetPoint()));
                        }

                        if (isValidGraphValue(g.getBarometer())) {
                            addBarometer = true;
                            try {
                                valuesba.add(new Entry(mydate.getTimeInMillis(), Integer.parseInt(g.getBarometer())));
                            } catch (Exception ex) {
                                valuesba.add(new Entry(mydate.getTimeInMillis(), Float.parseFloat(g.getBarometer())));
                            }
                        }

                        if (isValidGraphValue(g.getHumidity())) {
                            addHumidity = true;
                            try {
                                valueshu.add(new Entry(mydate.getTimeInMillis(), Integer.parseInt(g.getHumidity())));
                            } catch (Exception ex) {
                                valuesba.add(new Entry(mydate.getTimeInMillis(), Float.parseFloat(g.getHumidity())));
                            }
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }

                if (addTemperature) {
                    LineDataSet dataSet = new LineDataSet(valuest, list.getKey() + " " + getString(R.string.temperature)); // add entries to dataset
                    dataSet.setColor(MaterialColorPalette.getRandomColor("600"));
                    dataSet.setLineWidth(2);
                    dataSet.setDrawCircles(false);
                    dataSet.setMode(smoothMode());
                    entries.add(dataSet);

                    if (addSetpoint) {
                        dataSet = new LineDataSet(valuesse, list.getKey() + " " + getString(R.string.set_point)); // add entries to dataset
                        dataSet.setColor(MaterialColorPalette.getRandomColor("600"));
                        dataSet.setLineWidth(2);
                        dataSet.setDrawCircles(false);
                        dataSet.setMode(LineDataSet.Mode.LINEAR); // set point is a discrete step, not smooth
                        entries.add(dataSet);
                    }

                    if (addTemperatureRange) {
                        dataSet = new LineDataSet(valuestMax, list.getKey() + " " + "Max"); // add entries to dataset
                        dataSet.setColor(MaterialColorPalette.getRandomColor("600"));
                        dataSet.setLineWidth(2);
                        dataSet.setDrawCircles(false);
                        dataSet.setMode(smoothMode());
                        dataSet.setDrawFilled(true);
                        dataSet.setFillColor(MaterialColorPalette.getRandomColor("300"));
                        entries.add(dataSet);

                        dataSet = new LineDataSet(valuestMin, list.getKey() + " " + "Min"); // add entries to dataset
                        dataSet.setColor(MaterialColorPalette.getRandomColor("600"));
                        dataSet.setLineWidth(2);
                        dataSet.setDrawCircles(false);
                        dataSet.setMode(smoothMode());
                        dataSet.setFillAlpha(255);
                        dataSet.setFillColor(MaterialColorPalette.getRandomColor("300"));
                        dataSet.setDrawFilled(true);
                        entries.add(dataSet);
                    }
                }

                if (addHumidity) {
                    LineDataSet dataSet = new LineDataSet(valueshu, list.getKey() + " " + getString(R.string.humidity)); // add entries to dataset
                    dataSet.setColor(MaterialColorPalette.getRandomColor("600"));
                    dataSet.setLineWidth(2);
                    dataSet.setDrawCircles(false);
                    dataSet.setMode(smoothMode()); // humidity changes gradually
                    entries.add(dataSet);
                }

                if (addBarometer) {
                    LineDataSet dataSet = new LineDataSet(valuesba, list.getKey() + " " + getString(R.string.barometer)); // add entries to dataset
                    dataSet.setColor(MaterialColorPalette.getRandomColor("600"));
                    dataSet.setLineWidth(2);
                    dataSet.setDrawCircles(false);
                    dataSet.setMode(smoothMode()); // barometer changes slowly
                    entries.add(dataSet);
                }

                dataSets.addAll(entries);
            }

            LineData lineChartData = new LineData(dataSets);
            lineChartData.setHighlightEnabled(true);
            lineChartData.setDrawValues(false);
            return lineChartData;
        } catch (Exception ex) {
            return null;
        }
    }

    @Override
    public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        inflater.inflate(R.menu.menu_temp_graph_sort, menu);
        super.onCreateOptionsMenu(menu, inflater);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.action_sort) {
            GetTypes();
            return true;
        } else if (itemId == R.id.action_set_chart_devices) {
            GetTempDevices();
            return true;
        } else if (itemId == R.id.action_set_range) {
            MaterialDatePicker.Builder builder = MaterialDatePicker.Builder.dateRangePicker();
            CalendarConstraints.Builder constraintsBuilder = new CalendarConstraints.Builder();
            builder.setCalendarConstraints(constraintsBuilder.build());
            if (selectionDates != null)
                builder.setSelection(selectionDates);
            final MaterialDatePicker<Pair<Long, Long>> picker = builder.build();
            picker.addOnPositiveButtonClickListener(selection -> {
                long firstDateLong = selection.first;
                Date firstDate = new Date(firstDateLong);
                long endDateLong = selection.second;
                Date endDate = new Date(endDateLong);
                SimpleDateFormat sdf2 = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
                firstDateStr = sdf2.format(firstDate);
                endDateStr = sdf2.format(endDate);
                if (firstDateStr.equals(endDateStr))
                    range = "minute";
                else
                    range = "day";

                selectionDates = selection;
                picker.dismiss();
                LoadData();
            });
            picker.show(getActivity().getSupportFragmentManager(), picker.toString());
            return true;
        }
        return false;
    }
}
