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

package org.weblooker.espresso32.entities;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity
public class CoffeeEntity {

    @PrimaryKey
    @NonNull
    @ColumnInfo(name = "name")
    private String name;

    @ColumnInfo(name = "notes")
    private String notes;

    @ColumnInfo(name = "rating")
    private float rating;

    @ColumnInfo(name = "ratio")
    private Float ratio;

    @ColumnInfo(name = "perfect_time")
    private Float perfectTime;

    @ColumnInfo(name = "min_time")
    private Float minTime;

    @ColumnInfo(name = "max_time")
    private Float maxTime;

    @ColumnInfo(name = "default_coffee_in")
    private Float defaultCoffeeIn;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public float getRating() {
        return rating;
    }

    public void setRating(float rating) {
        this.rating = rating;
    }

    public Float getRatio() {
        return ratio;
    }

    public void setRatio(Float ratio) {
        this.ratio = ratio;
    }

    public Float getPerfectTime() {
        return perfectTime;
    }

    public void setPerfectTime(Float perfectTime) {
        this.perfectTime = perfectTime;
    }

    public Float getMinTime() {
        return minTime;
    }

    public void setMinTime(Float minTime) {
        this.minTime = minTime;
    }

    public Float getMaxTime() {
        return maxTime;
    }

    public void setMaxTime(Float maxTime) {
        this.maxTime = maxTime;
    }

    public Float getDefaultCoffeeIn() {
        return defaultCoffeeIn;
    }

    public void setDefaultCoffeeIn(Float defaultCoffeeIn) {
        this.defaultCoffeeIn = defaultCoffeeIn;
    }
}
