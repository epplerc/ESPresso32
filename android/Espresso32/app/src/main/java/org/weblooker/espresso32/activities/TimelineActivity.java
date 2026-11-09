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

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MenuItem;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;

import org.weblooker.espresso32.R;
import org.weblooker.espresso32.adapter.TimelineRowAdapter;
import org.weblooker.espresso32.models.UiMenuEntries;
import org.weblooker.espresso32.utils.DbUtil;
import org.weblooker.espresso32.utils.UiUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

public class TimelineActivity extends AppCompatActivity {

    private TimelineRowAdapter adapter;
    private DbUtil dbUtil;
    private AutoCompleteTextView filterEditText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_timeline);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        dbUtil = new DbUtil(this);

        RecyclerView recyclerView = findViewById(R.id.recyclerView);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        adapter = new TimelineRowAdapter(this, new ArrayList<>());
        recyclerView.setAdapter(adapter);

        // Setup filter
        setupFilter();

        // Load all entries initially 
        loadAllResults();
    }

    private void setupFilter() {
        filterEditText = findViewById(R.id.filter_coffee_name);
        
        // Use the utility method that properly sets up autocomplete for timeline
        UiUtil.setupAutoCompleteTextViewFoTimeline(filterEditText, dbUtil);
        
        // Set up Enter key to trigger filtering (without newlines)
        filterEditText.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH ||
                (event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER)) {
                // Trigger filtering when Enter is pressed
                String filterText = filterEditText.getText().toString();
                filterResults(filterText);
                return true;
            }
            return false;
        });
        
        // Handle item selection from dropdown to immediately apply the filter
        filterEditText.setOnItemClickListener((parent, view, position, id) -> {
            String selectedCoffee = (String) parent.getItemAtPosition(position);
            filterEditText.setText(selectedCoffee);  // Set text to show in field
            filterResults(selectedCoffee);  // Apply the filtering immediately when selecting from dropdown
        });
        
        // Make sure we use proper theme colors for autocomplete dropdown
        filterEditText.post(() -> {
            if (filterEditText.getDropDownBackground() != null) {
                // Try to apply a color to make text visible in dark mode 
                // This is a fallback, but the best approach would be using proper themes
            }
        });
    }
    
    private void populateCoffeeNamesAutocomplete() {
        dbUtil.getAllEspressoResults().whenComplete((list, err) -> {
            if (err != null) return;
            
            List<String> coffeeNames = new ArrayList<>();
            for (org.weblooker.espresso32.entities.EspressoResultEntity result : list) {
                String coffeeName = result.getCoffee();
                if (coffeeName != null && !coffeeName.isEmpty() && !coffeeNames.contains(coffeeName)) {
                    coffeeNames.add(coffeeName);
                }
            }
            
            // Create adapter with the collected names
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line, coffeeNames.toArray(new String[0]));
                
            // Set the adapter to filterEditText directly - ensure proper setup
            if (filterEditText != null) {
                filterEditText.setAdapter(adapter);
                // Ensure threshold is set for autocomplete to work properly  
                filterEditText.setThreshold(1);
                filterEditText.setOnItemClickListener((parent, view, position, id) -> {
                    // Handle item selection from dropdown
                    String selectedCoffee = (String) parent.getItemAtPosition(position);
                    filterEditText.setText(selectedCoffee);
                    filterResults(selectedCoffee); // Apply the filter immediately when selecting an item
                });
            }
        });
    }

    private void loadAllResults() {
        dbUtil.getAllEspressoResults().whenComplete((list, err) -> {
            if (err != null) return;
            
            adapter.setEspressoResultEntities(list);
            // Ensure UI updates on main thread
            runOnUiThread(() -> {
                adapter.notifyDataSetChanged();
            });
        }).join();
    }
    
    private void filterResults(String filterText) {
        // If we want to filter by coffee name
        if (filterText == null || filterText.trim().isEmpty()) {
            // Load all results when no filter is applied
            loadAllResults();
        } else {
            // Filter based on coffee name 
            dbUtil.getAllEspressoResults().whenComplete((list, err) -> {
                if (err != null) return;
                
                List<org.weblooker.espresso32.entities.EspressoResultEntity> filteredList = new ArrayList<>();
                for (org.weblooker.espresso32.entities.EspressoResultEntity result : list) {
                    String coffeeName = result.getCoffee();
                    if (coffeeName != null && coffeeName.toLowerCase().contains(filterText.toLowerCase())) {
                        filteredList.add(result);
                    }
                }
                
                adapter.setEspressoResultEntities(filteredList);
                // Ensure the UI updates immediately after filtering
                runOnUiThread(() -> {
                    adapter.notifyDataSetChanged();
                });
            });
        }
    }

    @Override
    public boolean onContextItemSelected(MenuItem item) {
        if (item.getTitle() == UiMenuEntries.Delete.toString()) {
            int itemId = item.getItemId();
            adapter.deleteElement(itemId);
        } else if (item.getTitle() == UiMenuEntries.Edit.toString()) {
            int itemId = item.getItemId();
            RecyclerView recyclerView = findViewById(R.id.recyclerView);
            adapter.editElement(itemId, (TimelineRowAdapter.ViewHolder) recyclerView.findViewHolderForAdapterPosition(itemId));
        } else {
            return false;
        }
        return true;
    }


}