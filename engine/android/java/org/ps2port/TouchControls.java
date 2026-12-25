/*
 * On-screen controls over the game's picture, drawn by the system's
 * compositor over SDL's surface (the game's renderer never sees them) and
 * redrawn only when a touch changes them. The small button at the top: a tap
 * goes from the few controls to all of them, to none. The one beside it
 * (or the first, held) opens the editor (each control moved with a finger, made larger or smaller, left
 * out; the opacity of all). Hidden, every touch but that button's goes
 * through to the game (SDL's touch and mouse events).
 *
 * (Kuon patch.) The buttons carry what they do in Kuon, not the pad's marks,
 * read from the game's code (SLUS-21007): circle held runs (MyThkPad),
 * cross acts, square and triangle use the two equipped items
 * (CheckMyAttackState, GetMyEquip), R1 concentrates (MyActConcentrate), R2
 * with square or triangle ends a summoning (EneEraseFriend), start pauses
 * (PadControl), select and L1 open two menu screens (KnMenuMng_Update).
 * Nothing in the walking game was found to read L2: with "all" only.
 */
package org.ps2port;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

public class TouchControls extends View {
    public interface Listener {
        void onPad(int buttons, int lx, int ly, int rx, int ry);
        void onShownChanged(boolean shown);
        void onGraphics();
        void onCapture();
    }

    // libpad's bits.
    static final int SELECT = 1 << 0, L3 = 1 << 1, R3 = 1 << 2, START = 1 << 3;
    static final int UP = 1 << 4, RIGHT = 1 << 5, DOWN = 1 << 6, LEFT = 1 << 7;
    static final int L2 = 1 << 8, R2 = 1 << 9, L1 = 1 << 10, R1 = 1 << 11;
    static final int TRIANGLE = 1 << 12, CIRCLE = 1 << 13, CROSS = 1 << 14, SQUARE = 1 << 15;

    private static final int BUTTON = 0, STICK = 1, DPAD = 2;

    /* A control: its centre and radius as fractions of the view's height
       (x from the left, the right edge or the middle), or the player's own
       place once moved in the editor. */
    private static final class Control {
        final int kind, bit; final String key, name; final char from; final float fx, fy, fr; final boolean few;
        boolean moved, out;             // moved by the player; left out by the player
        float px, py, scale = 1;        // the player's place, fractions of the view's width and height
        float cx, cy, r;                // in pixels
        float dx, dy; int pointer = -1; // a stick's
        float ox, oy;                   // ...and where it was taken: its centre, or the finger's place (a free one)
        Control(int kind, int bit, String key, String name, char from, float fx, float fy, float fr, boolean few) {
            this.kind = kind; this.bit = bit; this.key = key; this.name = name; this.from = from;
            this.fx = fx; this.fy = fy; this.fr = fr; this.few = few;
        }
        boolean hit(float x, float y) { return Math.hypot(x - cx, y - cy) <= r * (kind == BUTTON ? 1.18f : 1.27f); }
        int x() { return Math.max(0, Math.min(255, Math.round(128 + 127 * dx / r))); }
        int y() { return Math.max(0, Math.min(255, Math.round(128 + 127 * dy / r))); }
        void centre() { pointer = -1; dx = dy = 0; }
    }

    private final Control left = new Control(STICK, 0, "stick_left", "Move", 'l', 0.21f, 0.66f, 0.17f, true);
    private final Control right = new Control(STICK, 0, "stick_right", "Right stick", 'r', 0.75f, 0.86f, 0.10f, false);
    private final Control dpad = new Control(DPAD, 0, "dpad", "D-pad", 'l', 0.53f, 0.42f, 0.13f, false);
    private final Control[] controls = {
        left, right, dpad,
        new Control(BUTTON, SQUARE, "square", "Item 1", 'r', 0.45f, 0.60f, 0.082f, true),
        new Control(BUTTON, TRIANGLE, "triangle", "Item 2", 'r', 0.29f, 0.43f, 0.082f, true),
        new Control(BUTTON, CROSS, "cross", "Action", 'r', 0.29f, 0.77f, 0.082f, true),
        new Control(BUTTON, CIRCLE, "circle", "Run", 'r', 0.12f, 0.60f, 0.092f, true),
        new Control(BUTTON, R1, "r1", "Focus", 'r', 0.11f, 0.30f, 0.070f, true),
        new Control(BUTTON, R2, "r2", "Dismiss summon", 'r', 0.11f, 0.11f, 0.062f, true),
        new Control(BUTTON, SELECT, "select", "SELECT", 'l', 0.10f, 0.11f, 0.062f, true),
        new Control(BUTTON, L1, "l1", "L1", 'l', 0.28f, 0.11f, 0.062f, true),
        new Control(BUTTON, L2, "l2", "L2", 'l', 0.10f, 0.29f, 0.062f, false),
        new Control(BUTTON, START, "start", "Pause", 'm', 0f, 0.93f, 0.052f, true),
    };

    private static final String[] BAR = {"Smaller", "Larger", "Hide", "Fade", "Brighten", "Stick", "Reset", "Settings", "Record", "Done"};
    private final RectF[] bar = new RectF[BAR.length];
    private boolean editing;
    private Control chosen;
    private int dragPointer = -1;
    private float dragX, dragY;

    private boolean full;               // all the controls, or the few
    private boolean shown = true;
    private int held;                   // the buttons held
    private float opacity = 1;
    private boolean free;               // the left stick: where the finger comes down, or in its place
    private Listener listener;
    private final SharedPreferences prefs;

    // The show/hide button.
    private final RectF toggle = new RectF();
    private int togglePointer = -1;
    private final RectF gear = new RectF();     // the editor's, beside it
    private final Runnable openEditor = new Runnable() {
        @Override public void run() {
            togglePointer = -1;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            edit(true);
        }
    };

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();

    public TouchControls(Context context) {
        super(context);
        line.setStyle(Paint.Style.STROKE);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        setFocusable(false);
        for (int i = 0; i < bar.length; ++i) bar[i] = new RectF();
        prefs = context.getSharedPreferences("touch_layout", Context.MODE_PRIVATE);
        Load();
    }

    public void setListener(Listener listener) { this.listener = listener; }

    public boolean isStickFree() { return free; }

    public void setStickFree(boolean on) {
        free = on;
        LetGo();
        prefs.edit().putBoolean("stick_free", on).apply();
        invalidate();
    }

    public void openEditor() { edit(true); }

    public void setShown(boolean on) {
        shown = on;
        if (!on) editing = false;
        LetGo();
        invalidate();
    }

    private void LetGo() {
        held = 0;
        left.centre();
        right.centre();
    }

    /* The editor: the game is told of no button meanwhile. */
    private void edit(boolean on) {
        if (on && !shown) {
            setShown(true);
            if (listener != null) listener.onShownChanged(true);
        }
        editing = on;
        chosen = null;
        dragPointer = -1;
        LetGo();
        if (listener != null) listener.onPad(0, 128, 128, 128, 128);
        if (!on) Save();
        invalidate();
    }

    // ---------------------------------------------------------------- the player's layout

    private void Load() {
        opacity = Math.max(0.2f, Math.min(1.6f, prefs.getFloat("opacity", 1)));
        free = prefs.getBoolean("stick_free", false);
        for (Control c : controls) {
            c.moved = prefs.contains(c.key + ".x");
            c.px = prefs.getFloat(c.key + ".x", 0);
            c.py = prefs.getFloat(c.key + ".y", 0);
            c.scale = Math.max(0.5f, Math.min(2.5f, prefs.getFloat(c.key + ".scale", 1)));
            c.out = prefs.getBoolean(c.key + ".out", false);
        }
    }

    private void Save() {
        final SharedPreferences.Editor e = prefs.edit().clear().putFloat("opacity", opacity)
            .putBoolean("stick_free", free);
        for (Control c : controls) {
            if (c.moved) e.putFloat(c.key + ".x", c.px).putFloat(c.key + ".y", c.py);
            if (c.scale != 1) e.putFloat(c.key + ".scale", c.scale);
            if (c.out) e.putBoolean(c.key + ".out", true);
        }
        e.apply();
    }

    private void Reset() {
        prefs.edit().clear().apply();
        chosen = null;
        Load();
    }

    private void Place() {
        final int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        final float unit = Math.min(h, w * 0.6f);
        for (Control c : controls) {
            c.r = c.fr * unit * c.scale;
            if (c.moved) {
                c.cx = c.px * w;
                c.cy = c.py * h;
            } else {
                c.cx = c.from == 'r' ? w - c.fx * unit : c.from == 'm' ? w / 2f + c.fx * unit : c.fx * unit;
                c.cy = c.fy * h;
            }
            // Whole on the screen, whatever its size.
            c.cx = Math.max(c.r, Math.min(w - c.r, c.cx));
            c.cy = Math.max(c.r, Math.min(h - c.r, c.cy));
        }
        final float tw = 0.16f * unit, th = 0.07f * unit;
        toggle.set(w / 2f - tw / 2, 0.012f * h, w / 2f + tw / 2, 0.012f * h + th);
        gear.set(toggle.right + th * 0.35f, toggle.top, toggle.right + th * 1.65f, toggle.bottom);
        final float bw = 0.17f * unit, bh = 0.10f * unit, gap = 0.012f * unit;
        final int row = bar.length / 2;
        for (int i = 0; i < bar.length; ++i) {
            final float x = w / 2f - (row * bw + (row - 1) * gap) / 2 + (i % row) * (bw + gap);
            final float y = h * 0.40f + (i / row) * (bh + gap);
            bar[i].set(x, y, x + bw, y + bh);
        }
        line.setStrokeWidth(Math.max(2f, unit * 0.005f));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) { Place(); }

    /* Drawn and touched now. In the editor those left out too, to be had back. */
    private boolean Live(Control c) { return (c.few || full) && (!c.out || editing); }

    // ---------------------------------------------------------------- touches

    /* Whether a touch takes the free left stick: the left of the screen, below its top, on no other control. */
    private boolean TakesFree(float x, float y) {
        if (!free || !Live(left) || left.pointer >= 0) return false;
        final Control under = At(x, y);
        return under == left || (under == null && x < getWidth() * 0.42f && y > getHeight() * 0.22f);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        final int action = e.getActionMasked(), index = e.getActionIndex();
        final boolean down = action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN;
        final boolean up = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP;
        final boolean cancel = action == MotionEvent.ACTION_CANCEL;

        if (editing) return EditTouch(e, action, index, down, up, cancel);

        // The show/hide button: a tap as it is let go, held the editor.
        if (down && togglePointer < 0 && toggle.contains(e.getX(index), e.getY(index))) {
            togglePointer = e.getPointerId(index);
            postDelayed(openEditor, ViewConfiguration.getLongPressTimeout() + 200);
            return true;
        }
        if (cancel || (up && togglePointer >= 0 && e.getPointerId(index) == togglePointer)) {
            removeCallbacks(openEditor);
            togglePointer = -1;
            if (!cancel) {
                if (shown && !full) {
                    full = true;
                    setShown(true);
                } else {
                    full = false;
                    setShown(!shown);
                }
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (listener != null) listener.onShownChanged(shown);
                return true;
            }
        }
        if (down && shown && gear.contains(e.getX(index), e.getY(index))) {
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            removeCallbacks(openEditor);
            togglePointer = -1;
            edit(true);
            return true;
        }
        if (!shown) return togglePointer >= 0;      // to the game, unless the button is held
        // A first touch on none of the controls is the game's (the menus
        // take a tap as the mouse's click).
        if (action == MotionEvent.ACTION_DOWN && At(e.getX(index), e.getY(index)) == null &&
            !TakesFree(e.getX(index), e.getY(index))) return false;

        // The sticks follow the touch that took them; every other touch
        // presses what it is over (sliding from one button to the next).
        final Control[] sticks = {left, right};
        if (down && TakesFree(e.getX(index), e.getY(index))) {
            left.pointer = e.getPointerId(index);
            left.ox = Math.max(left.r, Math.min(getWidth() - left.r, e.getX(index)));
            left.oy = Math.max(left.r, Math.min(getHeight() - left.r, e.getY(index)));
        } else if (down) {
            for (Control s : sticks)
                if (Live(s) && s.pointer < 0 && s.hit(e.getX(index), e.getY(index))) {
                    s.pointer = e.getPointerId(index);
                    s.ox = s.cx;
                    s.oy = s.cy;
                    break;
                }
        }
        if (up || cancel)
            for (Control s : sticks)
                if (cancel || s.pointer == e.getPointerId(index)) s.centre();
        int now = 0;
        for (int i = 0; i < e.getPointerCount() && !cancel; ++i) {
            final int id = e.getPointerId(i);
            if ((up && i == index) || id == togglePointer) continue;
            final float x = e.getX(i), y = e.getY(i);
            final Control taken = id == left.pointer ? left : id == right.pointer ? right : null;
            if (taken != null) {
                float dx = x - taken.ox, dy = y - taken.oy;
                final float d = (float) Math.hypot(dx, dy);
                if (d > taken.r) { dx *= taken.r / d; dy *= taken.r / d; }
                taken.dx = dx; taken.dy = dy;
                continue;
            }
            for (Control c : controls) {
                if (!Live(c)) continue;
                if (c.kind == DPAD) now |= DpadAt(x, y);
                else if (c.kind == BUTTON && c.hit(x, y)) now |= c.bit;
            }
        }
        if ((now & ~held) != 0) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        held = now;
        if (listener != null) listener.onPad(held, left.x(), left.y(), right.x(), right.y());
        invalidate();
        return true;
    }

    private boolean EditTouch(MotionEvent e, int action, int index, boolean down, boolean up, boolean cancel) {
        final float x = e.getX(index), y = e.getY(index);
        if (down && dragPointer < 0) {
            for (int i = 0; i < bar.length; ++i)
                if (bar[i].contains(x, y)) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    Press(i);
                    return true;
                }
            chosen = At(x, y);
            if (chosen != null) {
                dragPointer = e.getPointerId(index);
                dragX = x - chosen.cx;
                dragY = y - chosen.cy;
            }
        } else if (action == MotionEvent.ACTION_MOVE && dragPointer >= 0 && chosen != null) {
            final int i = e.findPointerIndex(dragPointer);
            if (i >= 0) {
                final float nx = e.getX(i) - dragX, ny = e.getY(i) - dragY;
                // (A tap that trembles only chooses.)
                if (chosen.moved || Math.hypot(nx - chosen.cx, ny - chosen.cy) > getHeight() * 0.015f) {
                    chosen.moved = true;
                    chosen.px = Math.max(0, Math.min(1, nx / getWidth()));
                    chosen.py = Math.max(0, Math.min(1, ny / getHeight()));
                    Place();
                }
            }
        } else if (cancel || (up && e.getPointerId(index) == dragPointer)) {
            dragPointer = -1;
        }
        invalidate();
        return true;
    }

    private void Press(int i) {
        switch (i) {
            case 0: if (chosen != null) chosen.scale = Math.max(0.5f, chosen.scale - 0.1f); break;
            case 1: if (chosen != null) chosen.scale = Math.min(2.5f, chosen.scale + 0.1f); break;
            case 2: if (chosen != null) chosen.out = !chosen.out; break;
            case 3: opacity = Math.max(0.2f, opacity - 0.2f); break;
            case 4: opacity = Math.min(1.6f, opacity + 0.2f); break;
            case 5: free = !free; break;
            case 6: Reset(); break;
            case 7: Save(); if (listener != null) listener.onGraphics(); break;
            case 8: edit(false); if (listener != null) listener.onCapture(); return;
            default: edit(false); return;
        }
        Place();
        invalidate();
    }

    /* The control under a touch (or near enough). */
    private Control At(float x, float y) {
        for (int i = controls.length - 1; i >= 0; --i)
            if (Live(controls[i]) && controls[i].hit(x, y)) return controls[i];
        return null;
    }

    /* The d-pad's directions under a touch: eight sectors, the diagonals two. */
    private int DpadAt(float x, float y) {
        final float dx = x - dpad.cx, dy = y - dpad.cy;
        final double d = Math.hypot(dx, dy);
        if (d > dpad.r * 1.27 || d < dpad.r * 0.18) return 0;
        final double angle = Math.toDegrees(Math.atan2(-dy, dx));      // 0 right, 90 up
        int bits = 0;
        if (angle > 22.5 && angle < 157.5) bits |= UP;
        if (angle < -22.5 && angle > -157.5) bits |= DOWN;
        if (angle > -67.5 && angle < 67.5) bits |= RIGHT;
        if (angle > 112.5 || angle < -112.5) bits |= LEFT;
        return bits;
    }

    // ---------------------------------------------------------------- drawing

    /* White at `alpha` of 255, by the player's opacity. */
    private int White(int alpha) { return Math.min(255, Math.round(alpha * opacity)) << 24 | 0xFFFFFF; }

    @Override
    protected void onDraw(Canvas canvas) {
        if (editing) canvas.drawColor(0x90000000);
        // The show/hide button, always.
        fill.setColor(0x60000000);
        final float round = toggle.height() / 2;
        canvas.drawRoundRect(toggle, round, round, fill);
        line.setColor(shown ? 0xB0FFFFFF : 0x70FFFFFF);
        canvas.drawRoundRect(toggle, round, round, line);
        DrawPadGlyph(canvas, toggle.centerX(), toggle.centerY(), toggle.height() * 0.30f, shown ? 0xD0FFFFFF : 0x80FFFFFF);
        if (!shown) return;
        if (!editing) {
            canvas.drawRoundRect(gear, round, round, fill);
            canvas.drawRoundRect(gear, round, round, line);
            DrawSliders(canvas, gear.centerX(), gear.centerY(), gear.height() * 0.24f);
        }

        for (Control c : controls) {
            if (!Live(c)) continue;
            if (c.kind == STICK) DrawStick(canvas, c);
            else if (c.kind == DPAD) DrawDpad(canvas, c);
            else DrawButton(canvas, c);
            if (!editing) continue;
            if (c.out) {
                line.setColor(0xFFFF6060);
                canvas.drawLine(c.cx - c.r * 0.7f, c.cy - c.r * 0.7f, c.cx + c.r * 0.7f, c.cy + c.r * 0.7f, line);
            }
            if (c == chosen) {
                line.setColor(0xFFFFD060);
                canvas.drawCircle(c.cx, c.cy, c.r * 1.12f, line);
            }
        }
        if (editing) DrawEditor(canvas);
    }

    private void DrawEditor(Canvas canvas) {
        for (int i = 0; i < bar.length; ++i) {
            final RectF b = bar[i];
            final boolean needs = i < 3 && chosen == null;
            fill.setColor(needs ? 0x80202020 : 0xE0303030);
            canvas.drawRoundRect(b, b.height() * 0.25f, b.height() * 0.25f, fill);
            line.setColor(needs ? 0x40FFFFFF : 0xB0FFFFFF);
            canvas.drawRoundRect(b, b.height() * 0.25f, b.height() * 0.25f, line);
            text.setColor(needs ? 0x60FFFFFF : 0xFFFFFFFF);
            text.setTextSize(b.height() * (i == 5 ? 0.30f : 0.33f));
            if (i == 5) {                       // the stick's way, below its name
                canvas.drawText(BAR[i], b.centerX(), b.centerY() - b.height() * 0.06f, text);
                text.setColor(0xFFFFD060);
                canvas.drawText(free ? "floating" : "fixed", b.centerX(), b.centerY() + b.height() * 0.30f, text);
                continue;
            }
            canvas.drawText(i == 2 && chosen != null && chosen.out ? "Show" : BAR[i], b.centerX(),
                            b.centerY() + b.height() * 0.13f, text);
        }
        text.setColor(0xFFFFFFFF);
        text.setTextSize(bar[0].height() * 0.36f);
        canvas.drawText(chosen == null ? "Drag a button to move it, tap to select it"
                                       : chosen.name + "  " + Math.round(chosen.scale * 100) + "%",
                        getWidth() / 2f, bar[0].top - bar[0].height() * 0.35f, text);
    }

    private void DrawStick(Canvas canvas, Control s) {
        final boolean taken = s.pointer >= 0, faint = s == left && free && !taken && !editing;
        final float x = taken ? s.ox : s.cx, y = taken ? s.oy : s.cy;
        fill.setColor(White(faint ? 0x14 : 0x30));
        canvas.drawCircle(x, y, s.r, fill);
        line.setColor(White(faint ? 0x38 : 0x80));
        canvas.drawCircle(x, y, s.r, line);
        fill.setColor(White(taken ? 0xA0 : faint ? 0x30 : 0x70));
        canvas.drawCircle(x + s.dx, y + s.dy, s.r * 0.45f, fill);
    }

    private void DrawDpad(Canvas canvas, Control d) {
        final float arm = d.r * 0.36f;
        line.setColor(White(0x90));
        for (int k = 0; k < 4; ++k) {
            final int bit = k == 0 ? UP : k == 1 ? RIGHT : k == 2 ? DOWN : LEFT;
            canvas.save();
            canvas.rotate(90 * k, d.cx, d.cy);
            path.reset();
            path.moveTo(d.cx - arm, d.cy - d.r);
            path.lineTo(d.cx + arm, d.cy - d.r);
            path.lineTo(d.cx + arm, d.cy - arm * 0.9f);
            path.lineTo(d.cx, d.cy - arm * 0.1f);
            path.lineTo(d.cx - arm, d.cy - arm * 0.9f);
            path.close();
            fill.setColor(White((held & bit) != 0 ? 0x90 : 0x40));
            canvas.drawPath(path, fill);
            canvas.drawPath(path, line);
            canvas.restore();
        }
    }

    /* Which of the two menu screens each opens: 'b' the bag, 'm' the map. */
    private static final char SELECT_SCREEN = 'b', L1_SCREEN = 'm';

    private void DrawButton(Canvas canvas, Control b) {
        fill.setColor(White((held & b.bit) != 0 ? 0x90 : 0x38));
        canvas.drawCircle(b.cx, b.cy, b.r, fill);
        line.setColor(White(0x90));
        canvas.drawCircle(b.cx, b.cy, b.r, line);
        // The signs: drawn in a square 20 across, its middle the button's.
        canvas.save();
        canvas.translate(b.cx, b.cy);
        canvas.scale(b.r / 16f, b.r / 16f);
        ink.setColor(White(0xE8));
        ink.setStrokeWidth(1.7f);
        fill.setColor(White(0xE8));
        switch (b.bit) {
            case SQUARE: DrawSword(canvas); DrawNumber(canvas, "1"); break;
            case TRIANGLE: DrawSword(canvas); DrawNumber(canvas, "2"); break;
            case CIRCLE: DrawRunner(canvas); break;
            case CROSS: DrawHand(canvas); break;
            case R1: DrawSeated(canvas); break;
            case R2: DrawDismiss(canvas); break;
            case START:
                canvas.drawRect(-5.5f, -7, -1.8f, 7, fill);
                canvas.drawRect(1.8f, -7, 5.5f, 7, fill);
                break;
            case SELECT: DrawScreen(canvas, SELECT_SCREEN); break;
            case L1: DrawScreen(canvas, L1_SCREEN); break;
            default:
                text.setColor(White(0xE8));
                text.setTextSize(12);
                canvas.drawText(b.name, 0, 4.3f, text);
        }
        canvas.restore();
    }

    private void Lines(Canvas canvas, float... p) {
        path.reset();
        path.moveTo(p[0], p[1]);
        for (int i = 2; i < p.length; i += 2) path.lineTo(p[i], p[i + 1]);
        canvas.drawPath(path, ink);
    }

    private void DrawNumber(Canvas canvas, String n) {
        text.setColor(White(0xE8));
        text.setTextSize(9);
        canvas.drawText(n, 6.5f, 10, text);
    }

    private void DrawSword(Canvas canvas) {
        Lines(canvas, -3, 5, 8, -5.5f, 9, -10, 5, -8.5f, -5.5f, 2.5f);      // the blade
        Lines(canvas, -7.5f, 0.5f, -1, 7);      // the guard
        Lines(canvas, -4.8f, 4.3f, -9, 8.8f);   // the grip
    }

    private void DrawRunner(Canvas canvas) {
        canvas.drawCircle(4, -8.5f, 2.3f, fill);
        ink.setStrokeWidth(2.4f);
        Lines(canvas, 2, -4.5f, -1.5f, 2);                      // the body
        Lines(canvas, -1.5f, 2, 3.5f, 4, 2, 9.5f);              // the leg before
        Lines(canvas, -1.5f, 2, -4, 6.5f, -9, 6);               // the leg behind
        Lines(canvas, 2, -4.5f, 5, -0.5f, 9, -1.5f);            // the arms
        Lines(canvas, 2, -4.5f, -3.5f, -4.5f, -6, -0.5f);
    }

    private void DrawHand(Canvas canvas) {
        ink.setStrokeWidth(2.6f);
        canvas.drawLine(-4.2f, -5.5f, -4.2f, 2, ink);           // the fingers
        canvas.drawLine(-0.8f, -8.5f, -0.8f, 2, ink);
        canvas.drawLine(2.6f, -7.5f, 2.6f, 2, ink);
        canvas.drawLine(6, -4.5f, 6, 2, ink);
        canvas.drawLine(-8.5f, 0.5f, -4, 5.5f, ink);            // the thumb
        box.set(-5.4f, 0.5f, 7.3f, 9.5f);
        canvas.drawRoundRect(box, 3.5f, 3.5f, fill);
    }

    private void DrawSeated(Canvas canvas) {
        canvas.drawCircle(0, -6.5f, 2.5f, fill);
        ink.setStrokeWidth(2.2f);
        Lines(canvas, 0, -2.5f, 0, 4);
        Lines(canvas, 0, -2, -4.5f, 1.5f, -7, 5);               // the arms, to the knees
        Lines(canvas, 0, -2, 4.5f, 1.5f, 7, 5);
        Lines(canvas, 0, 4, -7.5f, 7, 4, 8.5f);                 // the legs, crossed
        Lines(canvas, 0, 4, 7.5f, 7, -4, 8.5f);
    }

    /* A summoning's talisman, struck out. */
    private void DrawDismiss(Canvas canvas) {
        box.set(-4.5f, -9, 4.5f, 9);
        canvas.drawRoundRect(box, 1, 1, ink);
        canvas.drawLine(-1.8f, -5.5f, 1.8f, -5.5f, ink);
        canvas.drawLine(0, -5.5f, 0, 5.5f, ink);
        canvas.drawLine(-8.5f, 8, 8.5f, -8, ink);
    }

    private void DrawScreen(Canvas canvas, char which) {
        if (which == 'm') {                     // a folded map
            Lines(canvas, -9, -5, -3, -8, 3, -5, 9, -8, 9, 5, 3, 8, -3, 5, -9, 8, -9, -5);
            canvas.drawLine(-3, -8, -3, 5, ink);
            canvas.drawLine(3, -5, 3, 8, ink);
        } else {                                // a bag
            box.set(-8, -3, 8, 9);
            canvas.drawRoundRect(box, 2.5f, 2.5f, ink);
            box.set(-4, -9, 4, 3);
            canvas.drawArc(box, 180, 180, false, ink);
            canvas.drawLine(-8, 2, 8, 2, ink);
        }
    }

    /* Three sliders: the editor's sign. */
    private void DrawSliders(Canvas canvas, float cx, float cy, float s) {
        for (int i = -1; i <= 1; ++i) {
            final float y = cy + i * s, knob = cx + (i == 0 ? -0.6f : 0.6f) * s;
            canvas.drawLine(cx - 1.5f * s, y, cx + 1.5f * s, y, line);
            fill.setColor(0xFFFFFFFF);
            canvas.drawCircle(knob, y, s * 0.36f, fill);
        }
    }

    /* A small controller's outline: the show/hide button's sign. */
    private void DrawPadGlyph(Canvas canvas, float cx, float cy, float s, int colour) {
        final Paint glyph = new Paint(line);
        glyph.setColor(colour);
        box.set(cx - s * 1.6f, cy - s * 0.8f, cx + s * 1.6f, cy + s * 0.8f);
        canvas.drawRoundRect(box, s * 0.8f, s * 0.8f, glyph);
        canvas.drawLine(cx - s * 1.0f, cy, cx - s * 0.4f, cy, glyph);
        canvas.drawLine(cx - s * 0.7f, cy - s * 0.3f, cx - s * 0.7f, cy + s * 0.3f, glyph);
        canvas.drawCircle(cx + s * 0.8f, cy - s * 0.15f, s * 0.12f, glyph);
        canvas.drawCircle(cx + s * 0.5f, cy + s * 0.2f, s * 0.12f, glyph);
    }
}
