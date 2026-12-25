/*
 * A port's Android activity: SDL's, with the player's disc image chosen in
 * the system's file picker (and kept: asked for once), the files a PC port
 * keeps beside its executable in the app's own folder, and on-screen
 * controls over the picture - a small button shows and hides them.
 *
 * The native side (engine/host/src/main.cpp, __ANDROID__) asks for the disc
 * with pickDisc() from its own thread, and is told what the touch controls
 * hold through nativeTouchPad().
 */
package org.ps2port;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.res.Configuration;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.InputDevice;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import org.libsdl.app.SDLActivity;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

public class PortActivity extends SDLActivity {
    private static final String TAG = "ps2port";
    private static final int PICK_DISC = 0x5032;
    private static final String KEY_DISC = "disc_uri";
    private static final String KEY_TOUCH = "touch_controls";

    private final Object picking = new Object();
    private Uri picked;                 // the picker's answer (null: cancelled)
    private boolean answered;
    private ParcelFileDescriptor disc;  // the image's, kept open while the game runs
    private boolean firstAsk = true;

    private TouchControls touch;

    /* The game's library (SDL built into it). */
    @Override
    protected String[] getLibraries() {
        String library = "main";
        try {
            ApplicationInfo info = getPackageManager().getApplicationInfo(getPackageName(), PackageManager.GET_META_DATA);
            if (info.metaData != null && info.metaData.getString("ps2port.library") != null)
                library = info.metaData.getString("ps2port.library");
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        return new String[] {library};
    }

    /* The folder the port keeps its files in (pc_settings.ini, the memory
       card, the log, a texture pack, custom songs): the app's own on the
       shared storage, which a file manager or a PC over USB can reach. */
    @Override
    protected String[] getArguments() {
        File dir = getExternalFilesDir(null);
        if (dir == null) dir = getFilesDir();
        dir.mkdirs();
        // (SDL asks for these on the game's own thread, before the game reads its settings.)
        // (Kuon patch: first where to download the app from, each time.)
        final CountDownLatch done = new CountDownLatch(1);
        final boolean ask = getPreferences(MODE_PRIVATE).getBoolean(KEY_GRAPHICS, true);
        runOnUiThread(() -> Notice.show(this, () -> {
            if (ask) askGraphics(true, done::countDown);
            else done.countDown();
        }));
        try { done.await(); } catch (InterruptedException ignored) { }
        return new String[] {"--android-home", dir.getAbsolutePath()};
    }

    /* (Kuon patch.) The graphics settings, asked at the start and from the
       controls' editor: kept in pc_settings.ini, the game's own file, which
       it reads as it starts. `shown_rate`: 30 shows every second picture;
       the game steps and draws each blank all the same. `resolution`: whole
       multiples of the PS2's 640x448. */
    private static final String KEY_GRAPHICS = "ask_graphics";
    private static final String[] RESOLUTIONS = {"original", "2x", "3x"};

    private void askGraphics(boolean starting, Runnable after) {
        if (isFinishing() || isDestroyed()) { after.run(); return; }
        final StartMenu menu = new StartMenu(this, "Settings",
                                             new File(settingsFile().getParentFile(), "banner.png").getPath());
        menu.two();
        final int[] rate = menu.choice("Frame rate", null, new String[] {"30 FPS", "60 FPS"},
                                       "30".equals(setting("shown_rate", "60")) ? 0 : 1);
        final int[] again = menu.choice("Show at start", null, new String[] {"Yes", "No"},
                                        getPreferences(MODE_PRIVATE).getBoolean(KEY_GRAPHICS, true) ? 0 : 1);
        final int now = Arrays.asList(RESOLUTIONS).indexOf(setting("resolution", "original"));
        final int[] quality = menu.choice("Resolution", "Higher looks sharper but runs hotter.",
                                          new String[] {"480p", "720p", "1080p"}, Math.max(0, now));
        menu.two();
        final int[] stick = menu.choice("Movement stick", "Floating follows your thumb.",
                                        new String[] {"Fixed", "Floating"}, touch != null && touch.isStickFree() ? 1 : 0);
        final boolean load = "on".equals(setting("fps_detail", "off"));
        final int[] figures = menu.choice("Performance display", "Full adds CPU and GPU load.",
                                          new String[] {"Off", "FPS", "Full"},
                                          !"on".equals(setting("fps_counter", "off")) ? 0 : load ? 2 : 1);
        final Runnable keep = () -> {
            // (In the game: at once. Before the file is written: the engine writes its own there too.)
            if (!starting) nativePerformance(figures[0] > 0, figures[0] == 2);
            Map<String, String> chosen = new LinkedHashMap<>();
            chosen.put("shown_rate", rate[0] == 0 ? "30" : "60");
            chosen.put("resolution", RESOLUTIONS[quality[0]]);
            chosen.put("fps_counter", figures[0] > 0 ? "on" : "off");
            chosen.put("fps_detail", figures[0] == 2 ? "on" : "off");
            writeSettings(chosen);
            getPreferences(MODE_PRIVATE).edit().putBoolean(KEY_GRAPHICS, again[0] == 0).apply();
            if (touch != null) touch.setStickFree(stick[0] == 1);
        };
        // (The start's: on to the game, or on to it with the controls' editor open.)
        if (starting && touch != null)
            menu.buttons(new String[] {"Start game", "Edit buttons"},
                         new Runnable[] {keep, () -> { keep.run(); touch.openEditor(); }});
        else if (starting) menu.buttons(new String[] {"Start game"}, new Runnable[] {keep});
        else menu.buttons(new String[] {"Save", "Cancel"}, new Runnable[] {() -> {
                keep.run();
                Toast.makeText(this, "Frame rate and resolution apply the next time you open the game.",
                               Toast.LENGTH_LONG).show();
            }, () -> { }});
        menu.show(after);
    }

    private File settingsFile() {
        File dir = getExternalFilesDir(null);
        return new File(dir != null ? dir : getFilesDir(), "pc_settings.ini");
    }

    private List<String> settingLines() {
        try {
            return new ArrayList<>(Files.readAllLines(settingsFile().toPath(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            return new ArrayList<>();       // (none yet)
        }
    }

    private String setting(String key, String otherwise) {
        for (String line : settingLines())
            if (line.startsWith(key + "=")) return line.substring(key.length() + 1).trim();
        return otherwise;
    }

    private void writeSettings(Map<String, String> chosen) {
        List<String> lines = settingLines();
        for (Map.Entry<String, String> one : chosen.entrySet()) {
            lines.removeIf(line -> line.startsWith(one.getKey() + "="));
            lines.add(one.getKey() + "=" + one.getValue());
        }
        try {
            Files.write(settingsFile().toPath(), lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            Log.w(TAG, "cannot write the settings: " + e);
            Toast.makeText(this, "The settings could not be saved.", Toast.LENGTH_LONG).show();
        }
    }

    private WifiManager.MulticastLock lanLock;

    @Override
    protected void onDestroy() {
        if (lanLock != null && lanLock.isHeld()) lanLock.release();
        super.onDestroy();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (mLayout == null) return;      // SDL refused to start (its own message shown)
        touch = new TouchControls(this);
        mLayout.addView(touch, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                          ViewGroup.LayoutParams.MATCH_PARENT));
        SharedPreferences prefs = getPreferences(MODE_PRIVATE);
        final boolean shown = prefs.getBoolean(KEY_TOUCH, !ControllerPresent());
        touch.setShown(shown);
        nativeTouchShown(shown);
        tellKeyboard(getResources().getConfiguration());
        // LAN play: the Wi-Fi's broadcasts let in (a lobby found by a UDP
        // broadcast; many phones' Wi-Fi drops them otherwise).
        try {
            WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            if (wifi != null) {
                lanLock = wifi.createMulticastLock("ps2port-lan");
                lanLock.setReferenceCounted(false);
                lanLock.acquire();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "no multicast lock: " + e);
        }
        touch.setListener(new TouchControls.Listener() {
            @Override public void onPad(int buttons, int lx, int ly, int rx, int ry) {
                nativeTouchPad(buttons, lx, ly, rx, ry);
            }
            @Override public void onShownChanged(boolean shown) {
                getPreferences(MODE_PRIVATE).edit().putBoolean(KEY_TOUCH, shown).apply();
                nativeTouchPad(0, 0x80, 0x80, 0x80, 0x80);
                nativeTouchShown(shown);
            }
            /* F12, the engine's capture of the next frame, for looking into a wrong picture. */
            @Override public void onCapture() {
                onNativeKeyDown(android.view.KeyEvent.KEYCODE_F12);
                onNativeKeyUp(android.view.KeyEvent.KEYCODE_F12);
                Toast.makeText(PortActivity.this, "Frame recorded.", Toast.LENGTH_SHORT).show();
            }
            @Override public void onGraphics() {
                askGraphics(false, () -> { });
            }
        });
        if (!prefs.getBoolean("told_editor", false)) {
            prefs.edit().putBoolean("told_editor", true).apply();
            Toast.makeText(this, "Tap the sliders button at the top to edit the buttons.", Toast.LENGTH_LONG).show();
        }
    }

    /* The touch controls shown or hidden from the game's settings (called
       from native, on the game's thread): as the toggle button does. */
    public void setTouchShown(final boolean on) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (touch == null) return;
                touch.setShown(on);
                getPreferences(MODE_PRIVATE).edit().putBoolean(KEY_TOUCH, on).apply();
                nativeTouchPad(0, 0x80, 0x80, 0x80, 0x80);
                nativeTouchShown(on);
            }
        });
    }

    /* Whether a physical keyboard is attached (its key bindings shown then):
       told to native at the start and as it changes - asked from the game's
       thread it could not be (a fiber's stack, which ART takes for overflow). */
    private void tellKeyboard(Configuration config) {
        nativeKeyboard(config.keyboard == Configuration.KEYBOARD_QWERTY
                       && config.hardKeyboardHidden != Configuration.HARDKEYBOARDHIDDEN_YES);
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        tellKeyboard(config);
    }

    /* The phone's tilt, held as a wheel (a port's gyro steering): the
       accelerometer's reading, smoothed, turned to the screen's way round,
       and its sideways part as an angle - clockwise, right side down,
       positive - told to native while the app is in front. */
    private SensorManager sensors;
    private final float[] gravity = new float[3];
    private boolean gravityKnown = false;
    private final SensorEventListener tilt = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent event) {
            final float smoothing = 0.25f;      // of each reading taken: the hand's shake left out
            for (int i = 0; i < 3; ++i)
                gravity[i] = gravityKnown ? gravity[i] + smoothing * (event.values[i] - gravity[i]) : event.values[i];
            gravityKnown = true;
            float x;                            // the screen's x (its right), in the reading's terms
            switch (getWindowManager().getDefaultDisplay().getRotation()) {
                case Surface.ROTATION_90: x = -gravity[1]; break;
                case Surface.ROTATION_180: x = -gravity[0]; break;
                case Surface.ROTATION_270: x = gravity[1]; break;
                default: x = gravity[0]; break;
            }
            final float g = (float) Math.sqrt(gravity[0] * gravity[0] + gravity[1] * gravity[1] + gravity[2] * gravity[2]);
            if (g < 1.0f) return;               // falling, or no reading yet
            // The reading points up: right side down, the screen's x points
            // up a little less - negative.
            nativeTilt((float) Math.toDegrees(Math.asin(Math.max(-1.0f, Math.min(1.0f, -x / g)))));
        }
        @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }
    };

    @Override
    protected void onResume() {
        super.onResume();
        if (sensors == null) sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        Sensor accelerometer = sensors != null ? sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
        gravityKnown = false;
        if (accelerometer != null) sensors.registerListener(tilt, accelerometer, SensorManager.SENSOR_DELAY_GAME);
    }

    @Override
    protected void onPause() {
        if (sensors != null) sensors.unregisterListener(tilt);
        super.onPause();
    }

    /* Whether a game controller is connected (the touch controls start hidden then). */
    private static boolean ControllerPresent() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            if (device == null || device.isVirtual()) continue;
            int sources = device.getSources();
            if ((sources & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (sources & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK)
                return true;
        }
        return false;
    }

    /* Called by the native side, on its own thread: the disc image as a path
       it can open ("/proc/self/fd/N", the picked document's descriptor), ""
       when the player cancels. `rejected`: the last answer was not the
       game's disc (said to the player, and asked again). The image chosen
       before is answered without asking, while it can still be opened. */
    public String pickDisc(final String rejected, final String gameName) {
        SharedPreferences prefs = getPreferences(MODE_PRIVATE);
        if (rejected != null && !rejected.isEmpty()) {
            prefs.edit().remove(KEY_DISC).apply();
            closeDisc();
            runOnUiThread(() -> Toast.makeText(this, "This is not an image of the " + gameName + " disc.",
                                               Toast.LENGTH_LONG).show());
        } else if (firstAsk) {
            String saved = prefs.getString(KEY_DISC, null);
            if (saved != null) {
                String path = open(Uri.parse(saved));
                if (path != null) { firstAsk = false; return path; }
                prefs.edit().remove(KEY_DISC).apply();
            }
        }
        firstAsk = false;
        synchronized (picking) {
            answered = false;
            picked = null;
            runOnUiThread(() -> {
                if (rejected == null || rejected.isEmpty()) {
                    new AlertDialog.Builder(this)
                        .setTitle(gameName)
                        .setMessage("Choose your own " + gameName + " disc image (.iso) - it stays on your device; "
                                    + "the game reads it from there.")
                        .setCancelable(false)
                        .setPositiveButton("Choose", (d, w) -> launchPicker())
                        .setNegativeButton("Quit", (d, w) -> answer(null))
                        .show();
                } else {
                    launchPicker();
                }
            });
            while (!answered) {
                try { picking.wait(); } catch (InterruptedException e) { return ""; }
            }
        }
        if (picked == null) return "";
        try {
            getContentResolver().takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException e) {
            Log.w(TAG, "no lasting permission for " + picked + ": " + e);
        }
        String path = open(picked);
        if (path == null) return pickDisc("", gameName);
        prefs.edit().putString(KEY_DISC, picked.toString()).apply();
        return path;
    }

    private void launchPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, PICK_DISC);
        } catch (Exception e) {
            Toast.makeText(this, "No file picker on this device.", Toast.LENGTH_LONG).show();
            answer(null);
        }
    }

    private void answer(Uri uri) {
        synchronized (picking) {
            picked = uri;
            answered = true;
            picking.notifyAll();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == PICK_DISC) {
            answer(resultCode == RESULT_OK && data != null ? data.getData() : null);
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    /* The document opened for reading, as a path to its descriptor. */
    private String open(Uri uri) {
        closeDisc();
        try {
            disc = getContentResolver().openFileDescriptor(uri, "r");
            if (disc == null) return null;
            Log.i(TAG, "disc " + uri + " open as fd " + disc.getFd() + ", " + disc.getStatSize() + " bytes");
            return "fd:" + disc.getFd();
        } catch (Exception e) {
            Log.w(TAG, "cannot open " + uri + ": " + e);
            return null;
        }
    }

    private void closeDisc() {
        if (disc == null) return;
        try { disc.close(); } catch (Exception ignored) { }
        disc = null;
    }

    /* The touch controls' state: libpad's button bits (Select L3 R3 Start Up
       Right Down Left L2 R2 L1 R1 Triangle Circle Cross Square), the left
       and right sticks 0-255 (0x80 centred). */
    public static native void nativeTouchPad(int buttons, int lx, int ly, int rx, int ry);
    /* Whether they are shown (a controller among the game's then). */
    public static native void nativeTouchShown(boolean shown);
    /* What the performance display shows: the pictures a second, the load too. */
    public static native void nativePerformance(boolean fps, boolean load);
    /* Whether a physical keyboard is attached. */
    public static native void nativeKeyboard(boolean present);
    /* The phone's tilt as a wheel, in degrees (right side down: positive). */
    public static native void nativeTilt(float degrees);
}
