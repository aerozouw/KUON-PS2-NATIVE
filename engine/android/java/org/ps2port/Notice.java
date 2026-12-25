/*
 * (Kuon patch.) As the app opens: where to download it from, on black, faded
 * in and out by itself (a tap goes on sooner). And the GitHub mark that opens
 * the port's page in the player's browser.
 */
package org.ps2port;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.net.Uri;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Notice {
    static final String PAGE = "github.com/aerozouw/KUON-PS2-NATIVE";
    private static final int FADE = 700, STAYS = 5000;     // ms

    private Notice() { }

    /* `after` runs once, when the notice is gone. */
    static void show(Activity activity, Runnable after) {
        if (activity.isFinishing() || activity.isDestroyed()) { after.run(); return; }
        final Dialog dialog = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog.setCancelable(false);
        final float dp = activity.getResources().getDisplayMetrics().density;
        final LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        page.setBackgroundColor(0xFF000000);
        final int side = Math.round(48 * dp);
        page.setPadding(side, 0, side, 0);
        final LinearLayout words = new LinearLayout(activity);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setGravity(Gravity.CENTER_HORIZONTAL);
        final TextView head = line(activity, "Download only from my GitHub", 24, 0xFFE3B565);
        head.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        final TextView why = line(activity, "Do not download this app from piracy websites.\n"
                                            + "Their copies may have viruses hidden inside.", 16, 0xFFF1E9DE);
        why.setPadding(0, Math.round(14 * dp), 0, Math.round(14 * dp));
        words.addView(head);
        words.addView(why);
        words.addView(line(activity, PAGE, 14, 0xFFB5A898));
        page.addView(words);
        final boolean[] going = {false};
        final Runnable leave = () -> {
            if (going[0]) return;
            going[0] = true;
            words.animate().alpha(0).setDuration(FADE).withEndAction(dialog::dismiss).start();
        };
        page.setOnClickListener(v -> leave.run());
        dialog.setContentView(page);
        dialog.setOnDismissListener(d -> after.run());
        fill(dialog);
        words.setAlpha(0);
        dialog.show();
        words.animate().alpha(1).setDuration(FADE).start();
        page.postDelayed(leave, FADE + STAYS);
    }

    private static TextView line(Context context, String said, float size, int colour) {
        final TextView view = new TextView(context);
        view.setText(said);
        view.setTextColor(colour);
        view.setGravity(Gravity.CENTER);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        return view;
    }

    /* A dialog over the whole screen, the cutout and the system's bars too. */
    static void fill(Dialog dialog) {
        final Window window = dialog.getWindow();
        if (window == null) return;
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        final WindowManager.LayoutParams how = window.getAttributes();
        how.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        window.setAttributes(how);
        window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    /* GitHub's mark; a tap opens the port's page in the browser. */
    static final class GitHub extends View {
        private static final String MARK =
            "M8 0C3.58 0 0 3.58 0 8c0 3.54 2.29 6.53 5.47 7.59.4.07.55-.17.55-.38 0-.19-.01-.82-.01-1.49-2.01.37-2.53-.49"
            + "-2.69-.94-.09-.23-.48-.94-.82-1.13-.28-.15-.68-.52-.01-.53.63-.01 1.08.58 1.23.82.72 1.21 1.87.87 2.33.66"
            + ".07-.52.28-.87.51-1.07-1.78-.2-3.64-.89-3.64-3.95 0-.87.31-1.59.82-2.15-.08-.2-.36-1.02.08-2.12 0 0 .67-.21"
            + " 2.2.82.64-.18 1.32-.27 2-.27.68 0 1.36.09 2 .27 1.53-1.04 2.2-.82 2.2-.82.44 1.1.16 1.92.08 2.12.51.56.82"
            + " 1.27.82 2.15 0 3.07-1.87 3.75-3.65 3.95.29.25.54.73.54 1.48 0 1.07-.01 1.93-.01 2.2 0 .21.15.46.55.38"
            + "C13.71 14.53 16 11.54 16 8 16 3.58 12.42 0 8 0";
        private final Path mark = path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        GitHub(Context context) {
            super(context);
            setContentDescription("Open the GitHub page");
            paint.setColor(0xFFF1E9DE);
            setOnClickListener(v -> {
                try {
                    context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://" + PAGE)));
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(context, "No browser found: " + PAGE, Toast.LENGTH_LONG).show();
                }
            });
        }

        /* The curves of an SVG path: M, then C and c alone. */
        private static Path path() {
            final Path path = new Path();
            final Matcher part = Pattern.compile("([MCc])|(-?(?:\\d+\\.\\d+|\\.\\d+|\\d+))").matcher(MARK);
            final float[] n = new float[6];
            float x = 0, y = 0;
            char how = 'M';
            int have = 0;
            while (part.find()) {
                if (part.group(1) != null) { how = part.group(1).charAt(0); continue; }
                n[have++] = Float.parseFloat(part.group(2));
                if (how == 'M' && have == 2) {
                    path.moveTo(x = n[0], y = n[1]);
                    have = 0;
                } else if (have == 6) {
                    if (how == 'c') for (int i = 0; i < 6; i += 2) { n[i] += x; n[i + 1] += y; }
                    path.cubicTo(n[0], n[1], n[2], n[3], x = n[4], y = n[5]);
                    have = 0;
                }
            }
            path.close();
            return path;
        }

        @Override protected void onDraw(Canvas canvas) {
            // (28 of its 44 dp: the rest is for the finger.)
            final float size = Math.min(getWidth(), getHeight()) * 28f / 44;
            canvas.translate((getWidth() - size) / 2, (getHeight() - size) / 2);
            canvas.scale(size / 16, size / 16);
            canvas.drawPath(mark, paint);
        }
    }
}
