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

package org.weblooker.espresso32.utils;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Toast;

import org.weblooker.espresso32.R;
import org.weblooker.espresso32.entities.CoffeeEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class UiUtil {

    public interface CoffeeSelectionListener {
        void onCoffeeSelected(String coffeeName);
    }

    public static void setupAutoCompleteTextViewFoTimeline(final AutoCompleteTextView autoCompleteTextView, DbUtil dbUtil) {
        // Create empty list to populate later
        List<String> coffeeList = new ArrayList<>();
        
        // Use a custom layout for dropdown items  
        ArrayAdapter<String> adapter = new ArrayAdapter<>
                (autoCompleteTextView.getContext(), R.layout.custom_dropdown_item, coffeeList);

        autoCompleteTextView.clearFocus();
        autoCompleteTextView.setThreshold(1);  // Show suggestions immediately
        // Remove hardcoded black color - let system handle theme colors properly
        // autoCompleteTextView.setTextColor(Color.BLACK);
        autoCompleteTextView.setAdapter(adapter);

        // Prevent newlines in the input field
        autoCompleteTextView.setHorizontallyScrolling(true);
        autoCompleteTextView.setMaxLines(1);
        
        // Handle item selection from dropdown  
        autoCompleteTextView.setOnItemClickListener((parent, view1, position, id) -> {
            InputMethodManager inputMethodManager = (InputMethodManager) view1.getContext().getSystemService(view1.getContext().INPUT_METHOD_SERVICE);
            inputMethodManager.hideSoftInputFromWindow(view1.getApplicationWindowToken(), 0);
        });
        
        // Handle Enter key press
        autoCompleteTextView.setOnEditorActionListener((v, action, event) -> {
            if ((event != null && (event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) ||
                    (action == EditorInfo.IME_ACTION_SEARCH)) {
                // Return true to consume the event and prevent default behavior 
                return true;
            }
            return false;
        });

        // Populate coffee names from database
        dbUtil.getAllEspressoResults().whenComplete((results, ex) -> {
            if (ex != null) return; 
            
            List<String> collect = results.stream()
                .map(org.weblooker.espresso32.entities.EspressoResultEntity::getCoffee)
                .filter(name -> name != null && !name.isEmpty())
                .distinct()  // Remove duplicates
                .collect(Collectors.toList());
            
            coffeeList.clear();  // Clear and add new items
            coffeeList.addAll(collect);
            
            // Update the adapter on UI thread - this should work since we're in whenComplete context 
            if (autoCompleteTextView != null) {
                // Since adapter is already set, we can update it by calling notifyDataSetChanged()
                // but to be more certain about visibility, we need to reassign or just call notify
                adapter.notifyDataSetChanged();
            }
        });
    }

    public static void setupAutoCompleteTextView(final AutoCompleteTextView autoCompleteTextView, DbUtil dbUtil, PreferencesUtil pref) {
        setupAutoCompleteTextView(autoCompleteTextView, dbUtil, pref, null);
    }

    public static void setupAutoCompleteTextView(final AutoCompleteTextView autoCompleteTextView, DbUtil dbUtil,
                                                 PreferencesUtil pref, CoffeeSelectionListener selectionListener) {
        List<String> coffeeList = new ArrayList<>();
        ArrayAdapter<String> adapter = new ArrayAdapter<>
                (autoCompleteTextView.getContext(), android.R.layout.select_dialog_item, coffeeList);

        autoCompleteTextView.clearFocus();
        autoCompleteTextView.setThreshold(0);
        autoCompleteTextView.setTextColor(Color.BLACK);
        autoCompleteTextView.setAdapter(adapter);
        autoCompleteTextView.setText(pref.getLastSelectedCoffee(), false);
        autoCompleteTextView.setSelection(pref.getLastSelectedCoffee().length());

        // Prevent newlines in the input field
        autoCompleteTextView.setHorizontallyScrolling(true);
        autoCompleteTextView.setMaxLines(1);

        autoCompleteTextView.setOnClickListener((view2) -> autoCompleteTextView.setCursorVisible(true));
        autoCompleteTextView.setOnItemClickListener((parent, view, position, id) -> {
            String coffeeName = autoCompleteTextView.getText().toString().trim();
            storeCoffeeIfNotExists(autoCompleteTextView, dbUtil);
            pref.setLastSelectedCoffee(coffeeName);
            autoCompleteTextView.setCursorVisible(false);
            if (selectionListener != null && !coffeeName.isEmpty()) {
                selectionListener.onCoffeeSelected(coffeeName);
            }

            InputMethodManager inputMethodManager = (InputMethodManager) view.getContext().getSystemService(view.getContext().INPUT_METHOD_SERVICE);
            inputMethodManager.hideSoftInputFromWindow(view.getApplicationWindowToken(), 0);
        });
        autoCompleteTextView.setOnEditorActionListener((v, action, event) -> {
            if ((event != null && (event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) ||
                    (action == EditorInfo.IME_ACTION_DONE) ||
                    (action == EditorInfo.IME_ACTION_SEARCH)) {
                String coffeeName = autoCompleteTextView.getText().toString().trim();
                autoCompleteTextView.setCursorVisible(false);
                pref.setLastSelectedCoffee(coffeeName);
                if (selectionListener != null && !coffeeName.isEmpty()) {
                    selectionListener.onCoffeeSelected(coffeeName);
                }
                return true;
            }
            return false;
        });

        dbUtil.getAllCoffee().whenComplete((el, ex) -> {
            if (ex != null) return;
            List<String> collect = el.stream().map(CoffeeEntity::getName).collect(Collectors.toList());
            autoCompleteTextView.post(() -> {
                coffeeList.clear();
                coffeeList.addAll(collect);
                adapter.notifyDataSetChanged();
            });
        });
    }

    public static void storeCoffeeIfNotExists(AutoCompleteTextView view, DbUtil dbUtil) {
        String coffeeName = view.getText().toString().trim();
        if (coffeeName.isEmpty()) return;

        dbUtil.getCoffee(coffeeName).whenComplete((coffee, ex) -> {
            if (ex == null && coffee == null) {
                CoffeeEntity coffeeEntity = new CoffeeEntity();
                coffeeEntity.setName(coffeeName);
                dbUtil.storeCoffeeIfNotExists(coffeeEntity);
            }
        });
    }

    public static void makeToast(Context context, String message) {
        Toast toast = Toast.makeText(context, message, Toast.LENGTH_LONG);
        toast.setGravity(Gravity.TOP | Gravity.CENTER, 0, 0);
        toast.show();
    }
}
