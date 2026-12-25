/*
 * (Kuon patch.) The settings before the game starts, over the whole screen:
 * the game's own title picture behind, the choices on the right. The picture
 * is the player's (banner.png in the app's folder, taken from their own game):
 * none is in the app, and without it the back is plain.
 */
package org.ps2port;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class StartMenu {
    private static final int BACK = 0xFF0B0706, GOLD = 0xFFE3B565, INK = 0xFFF1E9DE, DIM = 0xFFB5A898;

    private final Context context;
    private final float dp;
    private final Dialog dialog;
    private final LinearLayout list, foot;
    private LinearLayout pair;          // where the next choice goes, two side by side

    StartMenu(Context context, String title, String picture) {
        this.context = context;
        dp = context.getResources().getDisplayMetrics().density;
        dialog = new Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog.setCancelable(false);
        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(px(16), px(10), px(28), px(4));
        foot = new LinearLayout(context);
        foot.setPadding(px(16), px(6), px(28), px(12));
        final TextView head = words(title, 22, INK);
        head.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        // (At the right end, the way to the port's page on GitHub.)
        final LinearLayout top = new LinearLayout(context);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(head, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        top.addView(new Notice.GitHub(context), new LinearLayout.LayoutParams(px(44), px(44)));
        list.addView(top);
        final ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        list.setGravity(Gravity.CENTER_VERTICAL);
        scroll.addView(list, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                        ViewGroup.LayoutParams.WRAP_CONTENT));
        final FrameLayout all = new FrameLayout(context);
        all.addView(new Banner(context, picture));
        final LinearLayout halves = new LinearLayout(context);
        // (The choices roll where the screen is low; the buttons below them stay.)
        final LinearLayout side = new LinearLayout(context);
        side.setOrientation(LinearLayout.VERTICAL);
        side.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        side.addView(foot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                                         ViewGroup.LayoutParams.WRAP_CONTENT));
        halves.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 0.54f));
        halves.addView(side, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.46f));
        all.addView(halves);
        dialog.setContentView(all);
    }

    private int px(float d) { return Math.round(d * dp); }

    private TextView words(String said, float size, int colour) {
        final TextView view = new TextView(context);
        view.setText(said);
        view.setTextColor(colour);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        return view;
    }

    private GradientDrawable plate(int inside, int edge) {
        final GradientDrawable plate = new GradientDrawable();
        plate.setColor(inside);
        plate.setCornerRadius(px(8));
        plate.setStroke(Math.max(1, px(1)), edge);
        return plate;
    }

    /* The next two choices side by side. */
    void two() {
        pair = new LinearLayout(context);
        list.addView(pair);
    }

    /* A setting: its name, a word on it, one choice of a few. The answer: the chosen one's place. */
    int[] choice(String name, String about, String[] names, int now) {
        final int[] chosen = {now};
        LinearLayout list = this.list;
        if (pair != null) {
            list = new LinearLayout(context);
            list.setOrientation(LinearLayout.VERTICAL);
            final LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (pair.getChildCount() > 0) half.leftMargin = px(16);
            pair.addView(list, half);
            if (pair.getChildCount() == 2) pair = null;
        }
        final TextView title = words(name, 14, GOLD);
        title.setPadding(0, px(9), 0, 0);
        list.addView(title);
        if (about != null) list.addView(words(about, 12, DIM));
        final LinearLayout row = new LinearLayout(context);
        row.setPadding(0, px(5), 0, 0);
        final TextView[] all = new TextView[names.length];
        final Runnable show = () -> {
            for (int i = 0; i < all.length; ++i) {
                final boolean on = i == chosen[0];
                all[i].setBackground(on ? plate(0xFF8E2A1C, GOLD) : plate(0xB0201815, 0x60FFFFFF));
                all[i].setTextColor(on ? 0xFFFFFFFF : INK);
                all[i].setSelected(on);
            }
        };
        for (int i = 0; i < names.length; ++i) {
            final int which = i;
            all[i] = words(names[i], 14, INK);
            all[i].setGravity(Gravity.CENTER);
            all[i].setMinHeight(px(42));
            all[i].setOnClickListener(v -> { chosen[0] = which; show.run(); });
            final LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) place.leftMargin = px(8);
            row.addView(all[i], place);
        }
        show.run();
        list.addView(row);
        return chosen;
    }

    /* The buttons at the foot: the first is the one to go on with. */
    void buttons(String[] names, Runnable[] does) {
        final LinearLayout row = foot;
        for (int i = 0; i < names.length; ++i) {
            final Runnable act = does[i];
            final TextView one = words(names[i], 16, i == 0 ? 0xFF1A0F08 : INK);
            one.setTypeface(Typeface.DEFAULT_BOLD);
            one.setGravity(Gravity.CENTER);
            one.setMinHeight(px(48));
            one.setBackground(i == 0 ? plate(GOLD, GOLD) : plate(0xB0201815, 0xA0FFFFFF));
            one.setOnClickListener(v -> { act.run(); dialog.dismiss(); });
            final LinearLayout.LayoutParams place =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, i == 0 ? 1.4f : 1);
            if (i > 0) place.leftMargin = px(8);
            row.addView(one, place);
        }
    }

    void show(Runnable after) {
        dialog.setOnDismissListener(d -> after.run());
        final Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            final WindowManager.LayoutParams how = window.getAttributes();
            how.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(how);
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
        dialog.show();
    }

    /* The title picture, the screen's height, at the left; it goes dark towards the choices. */
    private static final class Banner extends View {
        private final Bitmap picture;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG), shade = new Paint();
        private final RectF where = new RectF();

        Banner(Context context, String path) {
            super(context);
            picture = BitmapFactory.decodeFile(path);       // (null: none there)
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            // (4:3, as a television shows the PS2's picture.)
            where.set(0, 0, Math.min(w, h * 4f / 3), h);
            final float a = where.right * 0.84f, b = where.right * 0.99f;
            shade.setShader(new LinearGradient(a, 0, b, 0, BACK & 0xFFFFFF, BACK, Shader.TileMode.CLAMP));
        }

        @Override protected void onDraw(Canvas canvas) {
            canvas.drawColor(BACK);
            if (picture != null) {
                canvas.drawBitmap(picture, null, where, paint);
                canvas.drawRect(0, 0, getWidth(), getHeight(), shade);
            }
        }
    }
}
