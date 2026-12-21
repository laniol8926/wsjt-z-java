package com.wsjtz.android;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.HashMap;
import java.util.Map;

/**
 * Config screen: My Call / My Grid (substituted into MainActivity's Tx
 * macro templates) and which connected audio input device to capture
 * from -- useful once more than one input (e.g. a radio's USB sound
 * interface, alongside the phone's own mic) is available. This is a
 * device picker, not a rig/CAT control picker -- that doesn't exist
 * anywhere in this port yet.
 */
public final class SettingsActivity extends AppCompatActivity {
    private EditText myCallInput;
    private EditText myGridInput;
    private RadioGroup audioDeviceGroup;
    private final Map<Integer, AudioDeviceInfo> deviceByButtonId = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        myCallInput = findViewById(R.id.myCallInput);
        myGridInput = findViewById(R.id.myGridInput);
        audioDeviceGroup = findViewById(R.id.audioDeviceGroup);

        myCallInput.setText(StationSettings.myCall(this));
        myGridInput.setText(StationSettings.myGrid(this));

        findViewById(R.id.refreshDevicesButton).setOnClickListener(v -> populateAudioDevices());
        findViewById(R.id.saveButton).setOnClickListener(v -> save());

        populateAudioDevices();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void populateAudioDevices() {
        audioDeviceGroup.removeAllViews();
        deviceByButtonId.clear();

        int preferredId = StationSettings.preferredAudioDeviceId(this);

        RadioButton defaultOption = new RadioButton(this);
        defaultOption.setId(View.generateViewId());
        defaultOption.setText("System default");
        defaultOption.setChecked(preferredId == StationSettings.NO_DEVICE_ID);
        audioDeviceGroup.addView(defaultOption);

        AudioManager audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        for (AudioDeviceInfo device : audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
            RadioButton option = new RadioButton(this);
            option.setId(View.generateViewId());
            option.setText(deviceLabel(device));
            option.setChecked(device.getId() == preferredId);
            audioDeviceGroup.addView(option);
            deviceByButtonId.put(option.getId(), device);
        }
    }

    private static String deviceLabel(AudioDeviceInfo device) {
        CharSequence productName = device.getProductName();
        String name = (productName == null || productName.length() == 0)
                ? "Unnamed device" : productName.toString();
        return name + " (" + deviceTypeLabel(device.getType()) + ")";
    }

    private static String deviceTypeLabel(int type) {
        switch (type) {
            case AudioDeviceInfo.TYPE_BUILTIN_MIC:
                return "built-in mic";
            case AudioDeviceInfo.TYPE_USB_DEVICE:
                return "USB";
            case AudioDeviceInfo.TYPE_USB_HEADSET:
                return "USB audio";
            case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                return "wired headset";
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
                return "Bluetooth";
            default:
                return "device";
        }
    }

    private void save() {
        String call = myCallInput.getText().toString();
        String grid = myGridInput.getText().toString();

        int checkedId = audioDeviceGroup.getCheckedRadioButtonId();
        AudioDeviceInfo device = deviceByButtonId.get(checkedId);
        int deviceId = (device != null) ? device.getId() : StationSettings.NO_DEVICE_ID;

        StationSettings.save(this, call, grid, deviceId);
        Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show();
        finish();
    }
}
