package org.weblooker.espresso32;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.Test;
import org.weblooker.espresso32.entities.CoffeeEntity;
import org.weblooker.espresso32.models.Settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class CoffeeProfileTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    public void oldCoffeeBackupLeavesProfileValuesUnset() throws Exception {
        CoffeeEntity coffee = objectMapper.readValue(
                "{\"name\":\"Existing\",\"notes\":\"Note\",\"rating\":4.5}",
                CoffeeEntity.class);

        assertEquals("Existing", coffee.getName());
        assertEquals("Note", coffee.getNotes());
        assertEquals(4.5f, coffee.getRating(), 0.0f);
        assertNull(coffee.getRatio());
        assertNull(coffee.getPerfectTime());
        assertNull(coffee.getMinTime());
        assertNull(coffee.getMaxTime());
        assertNull(coffee.getDefaultCoffeeIn());
    }

    @Test
    public void coffeeProfileValuesRoundTrip() throws Exception {
        CoffeeEntity coffee = new CoffeeEntity();
        coffee.setName("Profile");
        coffee.setRatio(2.5f);
        coffee.setPerfectTime(28.0f);
        coffee.setMinTime(24.0f);
        coffee.setMaxTime(32.0f);
        coffee.setDefaultCoffeeIn(18.0f);
        coffee.setNotes("Chocolate and caramel\nSecond line");

        CoffeeEntity restored = objectMapper.readValue(
                objectMapper.writeValueAsString(coffee), CoffeeEntity.class);

        assertEquals(Float.valueOf(2.5f), restored.getRatio());
        assertEquals(Float.valueOf(28.0f), restored.getPerfectTime());
        assertEquals(Float.valueOf(24.0f), restored.getMinTime());
        assertEquals(Float.valueOf(32.0f), restored.getMaxTime());
        assertEquals(Float.valueOf(18.0f), restored.getDefaultCoffeeIn());
        assertEquals("Chocolate and caramel\nSecond line", restored.getNotes());
    }

    @Test
    public void oldSettingsBackupLeavesImmediateTimerUnset() throws Exception {
        Settings settings = objectMapper.readValue("{}", Settings.class);

        assertNull(settings.isStartTimerImmediately());
    }
}
