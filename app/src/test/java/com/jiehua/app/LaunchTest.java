package com.jiehua.app;

import static org.junit.Assert.assertNotNull;

import android.app.Activity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {24, 34})
public class LaunchTest {

    @Test
    public void mainActivityStarts() {
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        assertNotNull(c.get().findViewById(android.R.id.content));
    }

    @Test
    public void settingsStarts() {
        ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup();
        assertNotNull(c.get().findViewById(android.R.id.content));
    }

    @Test
    public void wizardStarts() {
        ActivityController<SetupWizardActivity> c = Robolectric.buildActivity(SetupWizardActivity.class).setup();
        assertNotNull(c.get().findViewById(android.R.id.content));
    }
}
