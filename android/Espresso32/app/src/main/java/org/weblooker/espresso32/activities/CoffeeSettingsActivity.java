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

import android.database.sqlite.SQLiteConstraintException;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;

import org.weblooker.espresso32.R;
import org.weblooker.espresso32.entities.CoffeeEntity;
import org.weblooker.espresso32.utils.DbUtil;
import org.weblooker.espresso32.utils.PreferencesUtil;
import org.weblooker.espresso32.utils.UiUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

public class CoffeeSettingsActivity extends AppCompatActivity {

    private final List<CoffeeEntity> coffeeProfiles = new ArrayList<>();
    private DbUtil dbUtil;
    private PreferencesUtil preferencesUtil;
    private ArrayAdapter<String> profileAdapter;
    private Spinner profileSpinner;
    private EditText nameField;
    private EditText ratioField;
    private EditText perfectTimeField;
    private EditText minTimeField;
    private EditText maxTimeField;
    private EditText defaultCoffeeInField;
    private EditText notesField;
    private Button saveButton;
    private Button deleteButton;
    private CoffeeEntity editingProfile;
    private boolean changingSelection;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_coffee_settings);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        dbUtil = new DbUtil(this);
        preferencesUtil = new PreferencesUtil(getApplicationContext());
        profileSpinner = findViewById(R.id.coffeeProfileSpinner);
        nameField = findViewById(R.id.coffeeProfileName);
        ratioField = findViewById(R.id.coffeeProfileRatio);
        perfectTimeField = findViewById(R.id.coffeeProfilePerfectTime);
        minTimeField = findViewById(R.id.coffeeProfileMinTime);
        maxTimeField = findViewById(R.id.coffeeProfileMaxTime);
        defaultCoffeeInField = findViewById(R.id.coffeeProfileDefaultCoffeeIn);
        notesField = findViewById(R.id.coffeeProfileNotes);
        saveButton = findViewById(R.id.saveCoffeeProfile);
        deleteButton = findViewById(R.id.deleteCoffeeProfile);

        profileAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, new ArrayList<>());
        profileAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        profileSpinner.setAdapter(profileAdapter);
        profileSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (changingSelection) return;
                if (position == 0) {
                    showNewProfile();
                } else {
                    showProfile(position - 1);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                // Keep the current editor contents.
            }
        });

        loadProfiles(null);
    }

    private void loadProfiles(String selectedName) {
        dbUtil.getAllCoffee().whenComplete((profiles, error) -> runOnUiThread(() -> {
            if (isDestroyed()) return;
            if (error != null) {
                UiUtil.makeToast(this, getString(R.string.coffee_load_failed));
                return;
            }

            coffeeProfiles.clear();
            coffeeProfiles.addAll(profiles);
            List<String> names = new ArrayList<>();
            names.add(getString(R.string.coffee_new_profile));
            int selectedIndex = 0;
            for (int i = 0; i < coffeeProfiles.size(); i++) {
                String name = coffeeProfiles.get(i).getName();
                names.add(name);
                if (name.equals(selectedName)) {
                    selectedIndex = i + 1;
                }
            }

            profileAdapter.clear();
            profileAdapter.addAll(names);
            profileAdapter.notifyDataSetChanged();
            changingSelection = true;
            profileSpinner.setSelection(selectedIndex);
            changingSelection = false;
            if (selectedIndex == 0) {
                showNewProfile();
            } else {
                showProfile(selectedIndex - 1);
            }
        }));
    }

    private void showProfile(int index) {
        if (index < 0 || index >= coffeeProfiles.size()) return;

        editingProfile = coffeeProfiles.get(index);
        nameField.setText(editingProfile.getName());
        nameField.setEnabled(false);
        setOptionalValue(ratioField, editingProfile.getRatio());
        setOptionalValue(perfectTimeField, editingProfile.getPerfectTime());
        setOptionalValue(minTimeField, editingProfile.getMinTime());
        setOptionalValue(maxTimeField, editingProfile.getMaxTime());
        setOptionalValue(defaultCoffeeInField, editingProfile.getDefaultCoffeeIn());
        notesField.setText(editingProfile.getNotes() == null ? "" : editingProfile.getNotes());
        deleteButton.setVisibility(View.VISIBLE);
    }

    private void showNewProfile() {
        editingProfile = null;
        nameField.setText("");
        nameField.setEnabled(true);
        ratioField.setText("");
        perfectTimeField.setText("");
        minTimeField.setText("");
        maxTimeField.setText("");
        defaultCoffeeInField.setText("");
        notesField.setText("");
        deleteButton.setVisibility(View.GONE);
    }

    private void setOptionalValue(EditText field, Float value) {
        field.setText(value == null ? "" : value.toString());
    }

    public void saveCoffeeProfile(View view) {
        String name = editingProfile == null
                ? nameField.getText().toString().trim()
                : editingProfile.getName();
        if (name.isEmpty()) {
            UiUtil.makeToast(this, getString(R.string.coffee_name_required));
            return;
        }
        if (editingProfile == null && findProfile(name) != null) {
            UiUtil.makeToast(this, getString(R.string.coffee_name_exists));
            return;
        }

        Float ratio;
        Float perfectTime;
        Float minTime;
        Float maxTime;
        Float defaultCoffeeIn;
        try {
            ratio = readOptionalPositiveValue(ratioField);
            perfectTime = readOptionalPositiveValue(perfectTimeField);
            minTime = readOptionalPositiveValue(minTimeField);
            maxTime = readOptionalPositiveValue(maxTimeField);
            defaultCoffeeIn = readOptionalPositiveValue(defaultCoffeeInField);
        } catch (IllegalArgumentException e) {
            UiUtil.makeToast(this, getString(R.string.coffee_invalid_value));
            return;
        }

        float effectiveMinTime = minTime == null ? preferencesUtil.getMinTime() : minTime;
        float effectiveMaxTime = maxTime == null ? preferencesUtil.getMaxTime() : maxTime;
        if (effectiveMinTime > effectiveMaxTime) {
            UiUtil.makeToast(this, getString(R.string.coffee_invalid_time_range));
            return;
        }

        boolean creating = editingProfile == null;
        CoffeeEntity profile = creating ? new CoffeeEntity() : editingProfile;
        if (creating) {
            profile.setName(name);
        }
        profile.setRatio(ratio);
        profile.setPerfectTime(perfectTime);
        profile.setMinTime(minTime);
        profile.setMaxTime(maxTime);
        profile.setDefaultCoffeeIn(defaultCoffeeIn);
        String notes = notesField.getText().toString().trim();
        profile.setNotes(notes.isEmpty() ? null : notes);

        setSaving(true);
        CompletableFuture<Void> write = creating
                ? dbUtil.createCoffee(profile)
                : dbUtil.storeCoffee(profile);
        write.whenComplete((unused, error) -> runOnUiThread(() -> {
            if (isDestroyed()) return;
            setSaving(false);
            if (error != null) {
                if (creating && isConstraintViolation(error)) {
                    UiUtil.makeToast(this, getString(R.string.coffee_name_exists));
                } else {
                    UiUtil.makeToast(this, getString(R.string.coffee_save_failed));
                }
                return;
            }
            UiUtil.makeToast(this, getString(R.string.coffee_saved));
            loadProfiles(name);
        }));
    }

    public void deleteCoffeeProfile(View view) {
        if (editingProfile == null) return;

        String name = editingProfile.getName();
        new AlertDialog.Builder(this)
                .setTitle(R.string.coffee_delete)
                .setMessage(getString(R.string.coffee_delete_confirm, name))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.coffee_delete, (dialog, which) -> deleteProfile())
                .show();
    }

    private void deleteProfile() {
        CoffeeEntity profile = editingProfile;
        if (profile == null) return;

        setSaving(true);
        dbUtil.deleteCoffee(profile).whenComplete((unused, error) -> runOnUiThread(() -> {
            if (isDestroyed()) return;
            setSaving(false);
            if (error != null) {
                UiUtil.makeToast(this, getString(R.string.coffee_delete_failed));
                return;
            }
            UiUtil.makeToast(this, getString(R.string.coffee_deleted));
            loadProfiles(null);
        }));
    }

    private CoffeeEntity findProfile(String name) {
        for (CoffeeEntity profile : coffeeProfiles) {
            if (profile.getName().equals(name)) {
                return profile;
            }
        }
        return null;
    }

    private Float readOptionalPositiveValue(EditText field) {
        String value = field.getText().toString().trim();
        if (value.isEmpty()) return null;

        try {
            float parsed = Float.parseFloat(value);
            if (Float.isNaN(parsed) || Float.isInfinite(parsed) || parsed <= 0f) {
                throw new IllegalArgumentException();
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(e);
        }
    }

    private boolean isConstraintViolation(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof SQLiteConstraintException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private void setSaving(boolean saving) {
        saveButton.setEnabled(!saving);
        deleteButton.setEnabled(!saving);
        profileSpinner.setEnabled(!saving);
        nameField.setEnabled(!saving && editingProfile == null);
    }
}
