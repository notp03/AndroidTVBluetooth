package com.saihgupr.btcontrol;

import android.app.Activity;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class PopupConnectActivity extends Activity {

    private static final String PREFS = "bt_popup_prefs";
    private static final String KEY_DEFAULT_MAC = "default_mac";
    private static final String ACTION_CONNECT = "com.saihgupr.btcontrol.ACTION_CONNECT";
    private static final String ACTION_DISCONNECT = "com.saihgupr.btcontrol.ACTION_DISCONNECT";
    private static final String RECEIVER_CLASS = "com.saihgupr.btcontrol.BluetoothControlReceiver";

    private BluetoothAdapter btAdapter;
    private BluetoothA2dp a2dpProxy;
    private SharedPreferences prefs;

    private TextView statusView;
    private Button disconnectBtn;
    private LinearLayout listContainer;
    private boolean autoConnectHandled = false;

    private final BluetoothProfile.ServiceListener profileListener =
            new BluetoothProfile.ServiceListener() {
                @Override
                public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    if (profile == BluetoothProfile.A2DP) {
                        a2dpProxy = (BluetoothA2dp) proxy;
                        refreshUi(true);
                    }
                }

                @Override
                public void onServiceDisconnected(int profile) {
                    if (profile == BluetoothProfile.A2DP) {
                        a2dpProxy = null;
                    }
                }
            };

    private final BroadcastReceiver btStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED.equals(intent.getAction())) {
                refreshUi(false);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        btAdapter = BluetoothAdapter.getDefaultAdapter();

        buildLayout();

        if (getWindow() != null) {
            getWindow().setLayout(dp(540), ViewGroup.LayoutParams.WRAP_CONTENT);
            getWindow().setGravity(Gravity.CENTER);
        }

        IntentFilter filter = new IntentFilter(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(btStateReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(btStateReceiver, filter);
        }

        if (btAdapter == null || !btAdapter.isEnabled()) {
            statusView.setText("Bluetooth is OFF");
            return;
        }
        if (!hasBtPermission()) {
            statusView.setText("Missing BLUETOOTH_CONNECT permission");
            return;
        }

        btAdapter.getProfileProxy(this, profileListener, BluetoothProfile.A2DP);
        refreshUi(false);
    }

    private void buildLayout() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(22), dp(18), dp(22), dp(18));

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.parseColor("#F0181C24"));
        cardBg.setCornerRadius(dp(16));
        cardBg.setStroke(dp(1), Color.parseColor("#44FFFFFF"));
        card.setBackground(cardBg);

        // Header row
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("Bluetooth Audio");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(title, titleLp);

        Button closeBtn = makeActionButton("Close", "#2E3440", "#4C566A");
        closeBtn.setOnClickListener(v -> finish());
        header.addView(closeBtn);
        card.addView(header);

        // Status subtitle
        statusView = new TextView(this);
        statusView.setText("Checking Bluetooth devices...");
        statusView.setTextColor(Color.parseColor("#A8B3CF"));
        statusView.setTextSize(14);
        statusView.setPadding(0, dp(6), 0, dp(12));
        card.addView(statusView);

        // Quick Disconnect button (shown when any headset is connected)
        disconnectBtn = makeActionButton("Disconnect", "#B71C1C", "#EF5350");
        disconnectBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams discLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        discLp.bottomMargin = dp(12);
        card.addView(disconnectBtn, discLp);

        // Scrollable device list
        ScrollView scroll = new ScrollView(this);
        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listContainer);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        card.addView(scroll, scrollLp);

        // Footer hint
        TextView hint = new TextView(this);
        hint.setText("OK: Connect / Disconnect   •   Hold OK: Set ★ DEFAULT   •   Back: Close");
        hint.setTextColor(Color.parseColor("#7A8499"));
        hint.setTextSize(12);
        hint.setPadding(0, dp(10), 0, 0);
        card.addView(hint);

        setContentView(card);
    }

    private void refreshUi(boolean allowAutoConnect) {
        if (btAdapter == null || !hasBtPermission()) return;

        List<BluetoothDevice> connected = new ArrayList<>();
        Set<String> connectedMacs = new HashSet<>();
        if (a2dpProxy != null) {
            try {
                connected.addAll(a2dpProxy.getConnectedDevices());
                for (BluetoothDevice d : connected) {
                    connectedMacs.add(d.getAddress());
                }
            } catch (SecurityException ignored) {
            }
        }

        String defaultMac = prefs.getString(KEY_DEFAULT_MAC, null);
        List<BluetoothDevice> paired = getAudioPairedDevices();

        // Sort: ★ DEFAULT first, then connected, then alphabetical
        Collections.sort(paired, (a, b) -> {
            boolean aDef = a.getAddress().equals(defaultMac);
            boolean bDef = b.getAddress().equals(defaultMac);
            if (aDef != bDef) return aDef ? -1 : 1;
            boolean aConn = connectedMacs.contains(a.getAddress());
            boolean bConn = connectedMacs.contains(b.getAddress());
            if (aConn != bConn) return aConn ? -1 : 1;
            return safeName(a).compareToIgnoreCase(safeName(b));
        });

        // Auto-connect default device on initial open if not already connected
        boolean triggeredAuto = false;
        if (allowAutoConnect && !autoConnectHandled) {
            autoConnectHandled = true;
            if (defaultMac != null && !connectedMacs.contains(defaultMac)) {
                for (BluetoothDevice d : paired) {
                    if (defaultMac.equals(d.getAddress())) {
                        sendBtBroadcast(ACTION_CONNECT, d);
                        statusView.setText("Connecting to " + safeName(d) + "...");
                        statusView.setTextColor(Color.parseColor("#64B5F6"));
                        triggeredAuto = true;
                        break;
                    }
                }
            }
        }

        // Top Disconnect button & status text
        if (!connected.isEmpty()) {
            BluetoothDevice primary = connected.get(0);
            if (!triggeredAuto) {
                statusView.setText("Connected: " + safeName(primary));
                statusView.setTextColor(Color.parseColor("#81C784"));
            }
            disconnectBtn.setText("Disconnect  " + safeName(primary));
            disconnectBtn.setVisibility(View.VISIBLE);
            disconnectBtn.setOnClickListener(v -> {
                for (BluetoothDevice d : connected) {
                    sendBtBroadcast(ACTION_DISCONNECT, d);
                }
                statusView.setText("Disconnecting...");
                statusView.setTextColor(Color.parseColor("#FFB74D"));
            });
        } else {
            disconnectBtn.setVisibility(View.GONE);
            if (!triggeredAuto) {
                statusView.setText(defaultMac == null
                        ? "No default set — hold OK on a headset below"
                        : "Not connected");
                statusView.setTextColor(Color.parseColor("#A8B3CF"));
            }
        }

        // Populate device rows
        listContainer.removeAllViews();
        if (paired.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No paired Bluetooth headphones found.");
            empty.setTextColor(Color.parseColor("#A8B3CF"));
            empty.setPadding(dp(8), dp(12), dp(8), dp(12));
            listContainer.addView(empty);
            return;
        }

        View firstFocusTarget = (disconnectBtn.getVisibility() == View.VISIBLE) ? disconnectBtn : null;

        for (BluetoothDevice device : paired) {
            boolean isConnected = connectedMacs.contains(device.getAddress());
            boolean isDefault = device.getAddress().equals(defaultMac);

            StringBuilder label = new StringBuilder();
            if (isDefault) label.append("★ ");
            label.append(safeName(device));
            if (isConnected) label.append("   [CONNECTED]");

            Button row = makeActionButton(
                    label.toString(),
                    isConnected ? "#1B4332" : "#252B36",
                    "#2979FF"
            );
            row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);

            row.setOnClickListener(v -> {
                if (isConnected) {
                    sendBtBroadcast(ACTION_DISCONNECT, device);
                    statusView.setText("Disconnecting " + safeName(device) + "...");
                    statusView.setTextColor(Color.parseColor("#FFB74D"));
                } else {
                    sendBtBroadcast(ACTION_CONNECT, device);
                    statusView.setText("Connecting to " + safeName(device) + "...");
                    statusView.setTextColor(Color.parseColor("#64B5F6"));
                }
            });

            row.setOnLongClickListener(v -> {
                prefs.edit().putString(KEY_DEFAULT_MAC, device.getAddress()).apply();
                Toast.makeText(this, "★ Default set: " + safeName(device), Toast.LENGTH_SHORT).show();
                refreshUi(false);
                return true;
            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(8);
            listContainer.addView(row, lp);

            if (firstFocusTarget == null) {
                firstFocusTarget = row;
            }
        }

        if (allowAutoConnect && firstFocusTarget != null) {
            firstFocusTarget.requestFocus();
        }
    }

    private List<BluetoothDevice> getAudioPairedDevices() {
        List<BluetoothDevice> audioOnly = new ArrayList<>();
        List<BluetoothDevice> all = new ArrayList<>();
        try {
            Set<BluetoothDevice> bonded = btAdapter.getBondedDevices();
            if (bonded != null) {
                for (BluetoothDevice d : bonded) {
                    all.add(d);
                    BluetoothClass cls = d.getBluetoothClass();
                    if (cls == null
                            || cls.getMajorDeviceClass() == BluetoothClass.Device.Major.AUDIO_VIDEO
                            || cls.getMajorDeviceClass() == BluetoothClass.Device.Major.UNCATEGORIZED) {
                        audioOnly.add(d);
                    }
                }
            }
        } catch (SecurityException ignored) {
        }
        return audioOnly.isEmpty() ? all : audioOnly;
    }

    private void sendBtBroadcast(String action, BluetoothDevice device) {
        Intent intent = new Intent(action);
        intent.setClassName(getPackageName(), RECEIVER_CLASS);
        intent.putExtra("address", device.getAddress());
        intent.putExtra("name", safeName(device));
        sendBroadcast(intent);
    }

    private Button makeActionButton(String text, String normalHex, String focusedHex) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(16);
        btn.setPadding(dp(16), dp(12), dp(16), dp(12));
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(false);

        GradientDrawable normal = new GradientDrawable();
        normal.setColor(Color.parseColor(normalHex));
        normal.setCornerRadius(dp(10));

        GradientDrawable focused = new GradientDrawable();
        focused.setColor(Color.parseColor(focusedHex));
        focused.setCornerRadius(dp(10));
        focused.setStroke(dp(2), Color.WHITE);

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{android.R.attr.state_pressed}, focused);
        states.addState(new int[]{}, normal);
        btn.setBackground(states);
        return btn;
    }

    private String safeName(BluetoothDevice d) {
        try {
            String n = d.getName();
            return (n != null && !n.trim().isEmpty()) ? n : d.getAddress();
        } catch (SecurityException e) {
            return d.getAddress();
        }
    }

    private boolean hasBtPermission() {
        if (Build.VERSION.SDK_INT >= 31) {
            return checkSelfPermission("android.permission.BLUETOOTH_CONNECT")
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            unregisterReceiver(btStateReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        if (btAdapter != null && a2dpProxy != null) {
            btAdapter.closeProfileProxy(BluetoothProfile.A2DP, a2dpProxy);
        }
    }
}
