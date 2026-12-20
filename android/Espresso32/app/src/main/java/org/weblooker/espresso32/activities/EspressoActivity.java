/*
 * Copyright 2021 Christian Eppler
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.weblooker.espresso32.activities;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.RatingBar;
import android.widget.TextView;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;

import org.weblooker.espresso32.R;
import org.weblooker.espresso32.entities.CoffeeEntity;
import org.weblooker.espresso32.entities.EspressoResultEntity;
import org.weblooker.espresso32.models.BleStatus;
import org.weblooker.espresso32.models.DiagramLine;
import org.weblooker.espresso32.models.EspressoDiagram;
import org.weblooker.espresso32.models.EspressoResult;
import org.weblooker.espresso32.models.EspressoResults;
import org.weblooker.espresso32.models.ScaleModus;
import org.weblooker.espresso32.models.ScaleStatus;
import org.weblooker.espresso32.services.ConnectionService;
import org.weblooker.espresso32.utils.DbUtil;
import org.weblooker.espresso32.utils.DiagrammSettings;
import org.weblooker.espresso32.utils.PreferencesUtil;
import org.weblooker.espresso32.utils.UiUtil;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

public class EspressoActivity extends AppCompatActivity {

    private static final long TIMER_UPDATE_INTERVAL_MS = 100L;

    private ConnectionService mConnectionService;
    private boolean mConnectionServiceBound = false;
    private MyBroadcastReceiver receiver = null;
    private static ArrayList<Entry> values = new ArrayList<>();
    private LineDataSet coffee_flow;
    private LineDataSet reference;
    private LineData data;
    private LineChart lineChart;
    private PreferencesUtil pref;
    private DbUtil dbUtil;
    private float perfectTime;
    private float ratio;
    private float minTime;
    private float maxTime;
    private float coffeeIn;
    private float coffeeOut;
    private float defaultCoffeeIn;
    private float coffeeInSelected;
    private float time;
    private String selectedCoffee = "unknown";
    private EspressoDiagram espressoDiagram;
    private boolean extractionActive;
    private boolean resultPending;
    private boolean profileLoading;
    private boolean scaleStateKnown;
    private int profileRequestVersion;

    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private boolean immediateSession;
    private boolean timerRunning;
    private boolean espressoModeSeen;
    private boolean measurementStarted;
    private boolean receiverRegistered;
    private long shotStartedAt;
    private float lastChartTime;
    private Entry waitingChartEntry;
    private DiagramLine waitingDiagramEntry;

    private final Runnable timerRunnable = new Runnable() {
        @Override
        public void run() {
            if (!timerRunning) return;

            float elapsedSeconds = getElapsedTimeSeconds();
            time = elapsedSeconds;
            updateTimerDisplay(elapsedSeconds);
            if (immediateSession && !measurementStarted) {
                // Grow one flat 0 g line without adding unbounded waiting points.
                updateWaitingChartPoint(elapsedSeconds);
            } else {
                updateChartTimeAxis(elapsedSeconds);
            }
            timerHandler.postDelayed(this, TIMER_UPDATE_INTERVAL_MS);
        }
    };

    private class MyBroadcastReceiver extends BroadcastReceiver {

        @Override
        public void onReceive(Context context, Intent intent) {
            String value;
            if (ConnectionService.ESPRESSO_WEIGHT_CHARACTERISTIC_UUID.equals(intent.getStringExtra("type"))) {
                Log.i("debug", "Nothing todo");
            }
            if (ConnectionService.WEIGHT_CHARACTERISTIC_UUID.equals(intent.getStringExtra("type"))) {
                value = intent.getStringExtra("value");
                handleWeightUpdate(value);
            }
            if (ConnectionService.SETTINGS_CHARACTERISTIC_UUID.equals(intent.getStringExtra("type"))) {
                value = intent.getStringExtra("value");
                scaleStateKnown = true;
                TextView textView = findViewById(R.id.espressoActivityModus);
                textView.setText(value);

                if (ScaleModus.ESPRESSO_MODUS.toString().equals(value)) {
                    espressoModeSeen = true;
                    extractionActive = true;
                    resultPending = false;
                }
                if (ScaleModus.WEIGHT_MODUS.toString().equals(value) && espressoModeSeen) {
                    finishExtraction();
                }
                updateControls();
            }
            if (ConnectionService.ESPRESSO_TIME_CHARACTERISTIC_UUID.equals(intent.getStringExtra("type"))) {
                value = intent.getStringExtra("value");
                if (!immediateSession && extractionActive && !resultPending && !profileLoading) {
                    handleEspressoResults(value);
                }
            }
            if (ConnectionService.STATUS_CHARACTERISTIC_UUID.equals(intent.getStringExtra("type"))) {
                value = intent.getStringExtra("value");
                scaleStateKnown = true;
                TextView textView = findViewById(R.id.espressoActivityStatus);
                textView.setText(value);

                TextView textViewNote = findViewById(R.id.espressoActivityNote);
                if (ScaleStatus.TARE.toString().equals(value)) {
                    textViewNote.setText(R.string.note_tar);
                }
                if (ScaleStatus.WAITING.toString().equals(value)) {
                    textViewNote.setText(R.string.note_waiting);
                }
                if (ScaleStatus.MEASSURE.toString().equals(value)) {
                    textViewNote.setText(R.string.note_espresso_progress);
                }
                if (ScaleStatus.READY.toString().equals(value)) {
                    textViewNote.setText(R.string.note_done);
                }
                if (ScaleStatus.TARE.toString().equals(value) ||
                        ScaleStatus.WAITING.toString().equals(value) ||
                        ScaleStatus.MEASSURE.toString().equals(value)) {
                    espressoModeSeen = true;
                    extractionActive = true;
                    resultPending = false;
                }
                if (immediateSession && timerRunning && ScaleStatus.MEASSURE.toString().equals(value)) {
                    // The firmware confirms sustained flow before entering MEASSURE.
                    measurementStarted = true;
                }
                if (ScaleStatus.READY.toString().equals(value) && espressoModeSeen) {
                    finishExtraction();
                }
                updateControls();
            }
            if (ConnectionService.CONNECTION_STATUS_INTEND_EXTRA_NAME.equals(intent.getStringExtra("type"))) {
                value = intent.getStringExtra("value");
                scaleStateKnown = false;
                if (BleStatus.CONNECTED.toString().equals(value)) {
                    if (mConnectionService != null) {
                        mConnectionService.refreshScaleState();
                    }
                } else {
                    finishExtraction();
                }
                updateControls();
            }
        }

    }

    private void setTimerColor(BigDecimal timeInSeconds, TextView textView) {
        BigDecimal minimum = BigDecimal.valueOf(minTime);
        BigDecimal maximum = BigDecimal.valueOf(maxTime);
        if (timeInSeconds.compareTo(minimum) < 0) {
            textView.setTextColor(Color.RED);
        }
        if (timeInSeconds.compareTo(minimum) >= 0 && timeInSeconds.compareTo(maximum) < 0) {
            textView.setTextColor(Color.BLACK);
        }
        if (timeInSeconds.compareTo(maximum) >= 0) {
            textView.setTextColor(Color.RED);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_espresso);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        espressoDiagram = new EspressoDiagram();
        pref = new PreferencesUtil(this.getApplicationContext());
        ratio = pref.getRatio();
        perfectTime = pref.getPerfectTime();
        minTime = pref.getMinTime();
        maxTime = pref.getMaxTime();
        coffeeIn = pref.getWeightOfCoffee();
        defaultCoffeeIn = pref.getDefaultCoffeeIn();
        receiver = new MyBroadcastReceiver();
        dbUtil = new DbUtil(this);
        AutoCompleteTextView coffeeNameField = findViewById(R.id.coffee);
        UiUtil.setupAutoCompleteTextView(coffeeNameField, dbUtil, pref, this::onCoffeeSelected);

        initChat();
        loadCoffeeProfile(coffeeNameField.getText().toString(), null);
        updateControls();
    }

    private void initChat() {
        initChat(true);
    }

    private void initChat(boolean consumeCoffeeWeight) {
        if (lineChart != null)
            lineChart.clear();
        if (coffee_flow != null)
            coffee_flow.clear();

        lineChart = DiagrammSettings.setConfiguration(findViewById(R.id.flowChart), minTime, maxTime);
        coffee_flow = DiagrammSettings.getCoffeeFlowDataSet(values);

        createCoffeeFlowReference(consumeCoffeeWeight);
        if (reference != null)
            data = new LineData(Arrays.asList(coffee_flow, reference));
        else
            data = new LineData(coffee_flow);
    }

    private void createCoffeeFlowReference(boolean consumeCoffeeWeight) {
        reference = null;
        coffeeInSelected = coffeeIn;

        if (coffeeIn <= 0.1 && defaultCoffeeIn <= 0.0)
            return;

        if (coffeeIn <= 0.1)
            coffeeInSelected = defaultCoffeeIn;
        if (perfectTime <= 0.0f)
            return;

        ArrayList<Entry> valuesRegression = new ArrayList<>();
        final int referencePointCount = 100;
        for (int i = 0; i <= referencePointCount; i++) {
            float fraction = i / (float) referencePointCount;
            float referenceTime = perfectTime * fraction;
            float referenceWeight = coffeeInSelected * ratio * fraction;
            valuesRegression.add(new Entry(referenceTime, referenceWeight));
            espressoDiagram.addReferenceValue(referenceTime, referenceWeight);
        }
        reference = DiagrammSettings.getReferenceDataSet(valuesRegression);

        if (consumeCoffeeWeight) {
            // Set back to default value
            pref.setWeightOfCoffee(0.0f);
        }
    }

    private void onCoffeeSelected(String coffeeName) {
        if (extractionActive || resultPending || profileLoading) return;
        loadCoffeeProfile(coffeeName, null);
    }

    private void loadCoffeeProfile(String name, Runnable onLoaded) {
        loadCoffeeProfile(name, onLoaded, null);
    }

    private void loadCoffeeProfile(String name, Runnable onLoaded, Runnable onError) {
        final String coffeeName = name == null ? "" : name.trim();
        final int request = ++profileRequestVersion;

        if (coffeeName.isEmpty()) {
            if (!extractionActive && (onLoaded != null || !resultPending)) {
                selectedCoffee = coffeeName;
                applyGlobalSettings();
                rebuildChartForProfile();
                if (onLoaded != null) {
                    onLoaded.run();
                }
            }
            return;
        }

        dbUtil.getCoffee(coffeeName).whenComplete((profile, error) -> runOnUiThread(() -> {
            if (request != profileRequestVersion || isDestroyed()) return;
            if (extractionActive) {
                if (onError != null) onError.run();
                return;
            }
            if (resultPending && onLoaded == null) return;
            if (error != null && onError != null) {
                onError.run();
                return;
            }

            selectedCoffee = coffeeName;
            if (error == null && profile != null) {
                applyCoffeeSettings(profile);
            } else {
                applyGlobalSettings();
            }
            rebuildChartForProfile();
            if (onLoaded != null) {
                onLoaded.run();
            }
        }));
    }

    private void applyGlobalSettings() {
        ratio = pref.getRatio();
        perfectTime = pref.getPerfectTime();
        minTime = pref.getMinTime();
        maxTime = pref.getMaxTime();
        defaultCoffeeIn = pref.getDefaultCoffeeIn();
    }

    private void applyCoffeeSettings(CoffeeEntity profile) {
        ratio = valueOrDefault(profile.getRatio(), pref.getRatio());
        perfectTime = valueOrDefault(profile.getPerfectTime(), pref.getPerfectTime());
        minTime = valueOrDefault(profile.getMinTime(), pref.getMinTime());
        maxTime = valueOrDefault(profile.getMaxTime(), pref.getMaxTime());
        defaultCoffeeIn = valueOrDefault(profile.getDefaultCoffeeIn(), pref.getDefaultCoffeeIn());
    }

    private float valueOrDefault(Float value, float fallback) {
        return value == null ? fallback : value;
    }

    private void rebuildChartForProfile() {
        if (lineChart == null || extractionActive) return;
        values = new ArrayList<>();
        espressoDiagram = new EspressoDiagram();
        waitingChartEntry = null;
        waitingDiagramEntry = null;
        initChat(false);
    }

    private void finishExtraction() {
        boolean hadShot = extractionActive || espressoModeSeen || timerRunning;
        extractionActive = false;
        if (hadShot) {
            resultPending = true;
            Button storeButton = findViewById(R.id.store);
            storeButton.setVisibility(View.VISIBLE);
            RatingBar ratingView = findViewById(R.id.rating);
            ratingView.setIsIndicator(false);
        }
        if (immediateSession && timerRunning) {
            stopImmediateTimer();
        }
        updateControls();
    }

    private void updateControls() {
        boolean connected = mConnectionService != null &&
                BleStatus.CONNECTED.toString().equals(mConnectionService.connectionStatus());

        Button startButton = findViewById(R.id.espressoModus);
        if (startButton != null) {
            startButton.setEnabled(connected && scaleStateKnown && !extractionActive && !profileLoading);
        }

        AutoCompleteTextView coffeeNameField = findViewById(R.id.coffee);
        if (coffeeNameField != null) {
            coffeeNameField.setEnabled(!extractionActive && !profileLoading && !resultPending);
        }

        Button storeButton = findViewById(R.id.store);
        if (storeButton != null) {
            storeButton.setEnabled(resultPending && !extractionActive && !profileLoading);
        }
    }

    private float getElapsedTimeSeconds() {
        return Math.max(0f, (SystemClock.elapsedRealtime() - shotStartedAt) / 1000.0f);
    }

    private void updateTimerDisplay(float timeSeconds) {
        BigDecimal timeInSeconds = BigDecimal.valueOf(timeSeconds)
                .setScale(2, RoundingMode.HALF_UP);
        updateTimerDisplay(timeInSeconds);
    }

    private void updateTimerDisplay(BigDecimal timeInSeconds) {
        TextView textViewTime = findViewById(R.id.espressoActivityTime);
        setTimerColor(timeInSeconds, textViewTime);
        textViewTime.setText(timeInSeconds + "s");
    }

    private void handleWeightUpdate(String value) {
        if (!immediateSession || !timerRunning || !measurementStarted) return;

        float weight;
        try {
            weight = Float.parseFloat(value);
        } catch (NumberFormatException e) {
            return;
        }
        if (Float.isNaN(weight) || Float.isInfinite(weight)) return;

        float sampleTime = getElapsedTimeSeconds();
        if (sampleTime < lastChartTime) return;

        float normalizedWeight = Math.max(0f, weight);
        addImmediateChartPoint(sampleTime, normalizedWeight);
        coffeeOut = normalizedWeight;
        updateWeightDisplay(normalizedWeight);
    }

    private void addImmediateChartPoint(float sampleTime, float weight) {
        if (sampleTime < lastChartTime) return;
        updateLineChart(weight, sampleTime);
        lastChartTime = sampleTime;
    }

    private void updateWaitingChartPoint(float sampleTime) {
        if (waitingChartEntry == null || waitingDiagramEntry == null) return;
        waitingChartEntry.setX(sampleTime);
        waitingDiagramEntry.setX(sampleTime);
        lastChartTime = sampleTime;
        updateChartTimeAxis(sampleTime);
    }

    private void updateWeightDisplay(float weight) {
        TextView textViewWeight = findViewById(R.id.espressoActivityWeight);
        TextView textViewRatio = findViewById(R.id.espressoActivityRatio);
        float currentRatio = weight / coffeeInSelected;
        textViewWeight.setText(weight + "g");
        textViewRatio.setText(String.format(Locale.forLanguageTag("EN"), "%.2f", currentRatio));
    }

    private void handleEspressoResults(String value) {
        // Immediate sessions use live weight notifications and the phone clock.
        // Late JSON packets must not change their chart or saved result.
        if (immediateSession || !extractionActive || resultPending || profileLoading) return;

        ObjectMapper objectMapper = new ObjectMapper();
        EspressoResults espressoResults;
        try {
            espressoResults = objectMapper.readValue(value, EspressoResults.class);
        } catch (JsonProcessingException e) {
            e.printStackTrace();
            return;
        }

        if (espressoResults.getResults() == null) return;

        for (EspressoResult result : espressoResults.getResults()) {
            BigDecimal timeInSeconds = new BigDecimal(result.getT())
                    .divide(new BigDecimal("1000.0"), MathContext.DECIMAL128)
                    .setScale(2, RoundingMode.HALF_UP);
            float sampleTime = timeInSeconds.floatValue();
            float weight = result.getW();

            updateTimerDisplay(timeInSeconds);
            updateWeightDisplay(weight);
            updateLineChart(weight, sampleTime);
            coffeeOut = weight;
            time = sampleTime;
        }
    }

    private void startImmediateTimer() {
        immediateSession = true;
        timerRunning = true;
        espressoModeSeen = false;
        measurementStarted = false;
        lastChartTime = 0f;
        waitingChartEntry = null;
        waitingDiagramEntry = null;
        shotStartedAt = SystemClock.elapsedRealtime();
        coffeeOut = 0f;
        time = 0f;

        updateTimerDisplay(0f);
        // Keep a fixed origin and one movable endpoint for the waiting line.
        updateLineChart(0f, 0f);
        updateLineChart(0f, 0f);
        waitingChartEntry = coffee_flow.getEntryForIndex(coffee_flow.getEntryCount() - 1);
        waitingDiagramEntry = espressoDiagram.getCoffeeFlow()
                .get(espressoDiagram.getCoffeeFlow().size() - 1);
        timerHandler.removeCallbacks(timerRunnable);
        timerHandler.post(timerRunnable);
    }

    private void stopImmediateTimer() {
        if (!timerRunning) return;

        float elapsedSeconds = getElapsedTimeSeconds();
        timerRunning = false;
        timerHandler.removeCallbacks(timerRunnable);
        time = elapsedSeconds;
        if (!measurementStarted) {
            updateWaitingChartPoint(elapsedSeconds);
        } else if (elapsedSeconds > lastChartTime) {
            // Use the same phone-clock endpoint for the display, saved time and chart.
            addImmediateChartPoint(elapsedSeconds, coffeeOut);
        }
        updateTimerDisplay(elapsedSeconds);
        updateChartTimeAxis(elapsedSeconds);
    }

    private void resetTimingSession() {
        timerHandler.removeCallbacks(timerRunnable);
        timerRunning = false;
        extractionActive = false;
        resultPending = false;
        immediateSession = false;
        espressoModeSeen = false;
        measurementStarted = false;
        lastChartTime = 0f;
        waitingChartEntry = null;
        waitingDiagramEntry = null;
    }

    private void updateChartTimeAxis(float time) {
        float maxValue = lineChart.getXAxis().getAxisMaximum();
        if (time > maxValue) {
            lineChart.getXAxis().setAxisMaximum(time + 1);
        }

        if (lineChart.getData() == null || lineChart.getData().getDataSets().size() == 0) {
            lineChart.setData(data);
        }
        lineChart.notifyDataSetChanged();
        lineChart.invalidate();
    }

    private void updateLineChart(Float weight, Float time) {
        data.getDataSetByIndex(0).addEntry(new Entry(time, weight));
        espressoDiagram.addCoffeeFlowValue(time, weight);

        float maxValue = lineChart.getAxisLeft().getAxisMaximum();
        if (weight > maxValue) {
            lineChart.getAxisLeft().setAxisMaximum(weight + 1);
        }
        updateChartTimeAxis(time);
    }

    @Override
    protected void onStart() {
        super.onStart();
        registerReceiver();
        Intent intent = new Intent(this, ConnectionService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
        bindService(intent, mServiceConnection, Context.BIND_AUTO_CREATE);
        if (timerRunning) {
            timerHandler.removeCallbacks(timerRunnable);
            timerHandler.post(timerRunnable);
        }
    }

    @Override
    protected void onStop() {
        if (!timerRunning && !extractionActive && !profileLoading) {
            timerHandler.removeCallbacks(timerRunnable);
            unregisterReceiver();
        }
        super.onStop();
        if (mConnectionServiceBound) {
            unbindService(mServiceConnection);
            mConnectionServiceBound = false;
        }
    }

    private final ServiceConnection mServiceConnection = new ServiceConnection() {
        @Override
        public void onServiceDisconnected(ComponentName name) {
            mConnectionServiceBound = false;
            scaleStateKnown = false;
            finishExtraction();
        }

        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            ConnectionService.ConnectionServiceBinder myBinder = (ConnectionService.ConnectionServiceBinder) service;
            mConnectionService = myBinder.getService();
            mConnectionServiceBound = true;
            scaleStateKnown = false;
            mConnectionService.refreshScaleState();
            updateControls();
        }
    };

    @Override
    protected void onDestroy() {
        profileRequestVersion++;
        profileLoading = false;
        resetTimingSession();
        unregisterReceiver();
        super.onDestroy();
    }

    public void espressoModus(View view) {
        if (extractionActive || profileLoading) return;

        profileLoading = true;
        updateControls();
        AutoCompleteTextView coffeeNameField = findViewById(R.id.coffee);
        String requestedName = coffeeNameField.getText().toString().trim();
        loadCoffeeProfile(requestedName, () -> {
            profileLoading = false;
            startEspressoShot(requestedName);
        }, this::onProfileStartError);
    }

    private void onProfileStartError() {
        profileLoading = false;
        updateControls();
        UiUtil.makeToast(this, getString(R.string.coffee_load_failed));
    }

    private void startEspressoShot(String requestedName) {
        if (extractionActive || mConnectionService == null) {
            onProfileStartError();
            return;
        }

        selectedCoffee = requestedName;
        resetTimingSession();
        extractionActive = true;
        updateControls();
        cleanupScreen();
        if (coffeeIn >= 0.5) { // If the value is less it make no sense to show
            ((TextView) findViewById(R.id.espressoActivityCoffeeIn)).setText(String.format("%.2fg", coffeeIn));
        } else if (defaultCoffeeIn >= 0.0) {
            ((TextView) findViewById(R.id.espressoActivityCoffeeIn)).setText(String.format("(~%.2fg)", defaultCoffeeIn));
        } else {
            ((TextView) findViewById(R.id.espressoActivityCoffeeIn)).setText("-");
        }

        if (pref.isStartTimerImmediately()) {
            startImmediateTimer();
        }
        if (!mConnectionService.setEspressoModus()) {
            extractionActive = false;
            espressoModeSeen = false;
            resultPending = false;
            updateControls();
            if (timerRunning) {
                stopImmediateTimer();
            }
        }
        updateControls();
    }

    private void registerReceiver() {
        if (receiverRegistered) return;
        if (receiver == null) {
            receiver = new MyBroadcastReceiver();
        }
        ContextCompat.registerReceiver(this, receiver, new IntentFilter(ConnectionService.ACTION),
                ContextCompat.RECEIVER_EXPORTED);
        receiverRegistered = true;
    }

    private void unregisterReceiver() {
        try {
            if (receiverRegistered && receiver != null) {
                this.unregisterReceiver(receiver);
            }
        } catch (Exception e) {
            // Nothing to do
        } finally {
            receiverRegistered = false;
            receiver = null;
        }
    }

    private void cleanupScreen() {
        ((TextView) findViewById(R.id.espressoActivityWeight)).setText("");
        ((TextView) findViewById(R.id.espressoActivityTime)).setText("");
        ((TextView) findViewById(R.id.espressoActivityRatio)).setText("");
        Button storeButton = findViewById(R.id.store);
        storeButton.setVisibility(View.INVISIBLE);
        storeButton.setEnabled(false);
        values = new ArrayList<>();
        espressoDiagram = new EspressoDiagram();
        initChat();
    }

    public void storeResult(View view) {
        if (!resultPending) return;

        AutoCompleteTextView autoCompleteView = findViewById(R.id.coffee);
        String resultCoffee = selectedCoffee == null ? "" : selectedCoffee.trim();
        if (resultCoffee.isEmpty()) {
            resultCoffee = autoCompleteView.getText().toString().trim();
        }
        selectedCoffee = resultCoffee;
        UiUtil.storeCoffeeIfNotExists(autoCompleteView, dbUtil);
        pref.setLastSelectedCoffee(selectedCoffee);

        RatingBar ratingView = findViewById(R.id.rating);
        Button storeButton = findViewById(R.id.store);

        ObjectMapper mapper = new ObjectMapper();
        EspressoResultEntity result = new EspressoResultEntity();
        result.setCoffeeOut(this.coffeeOut);
        result.setCoffeeIn(this.coffeeInSelected);
        result.setRatioSet(this.ratio);
        result.setRatio(this.coffeeOut / this.coffeeInSelected);
        result.setDate(new Date().getTime());
        result.setTime(this.time);
        result.setPerfectTime(this.perfectTime);
        result.setUuid(UUID.randomUUID().toString());
        result.setRating(ratingView.getRating());
        result.setMaxTime(this.maxTime);
        result.setMinTime(this.minTime);
        result.setCoffee(selectedCoffee);
        espressoDiagram.setMaxDiagramX(lineChart.getXAxis().getAxisMaximum());
        espressoDiagram.setMinDiagramX(lineChart.getXAxis().getAxisMinimum());
        espressoDiagram.setMaxDiagramY(lineChart.getAxisLeft().getAxisMaximum());
        espressoDiagram.setMinDiagramY(lineChart.getAxisLeft().getAxisMinimum());

        try {
            result.setChartData(mapper.writeValueAsString(espressoDiagram));
        } catch (JsonProcessingException e) {
            e.printStackTrace();
        }
        dbUtil.storeEspressoResult(result);
        storeButton.setEnabled(false);
        resultPending = false;
        espressoModeSeen = false;
        updateControls();
    }

}