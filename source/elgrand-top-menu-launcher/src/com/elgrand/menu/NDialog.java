package com.elgrand.menu;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Pop-ups drawn in the same Nissan style as the screens. */
final class NDialog {
    interface Choice { void chose(int which); }
    interface Text { void entered(String s); }

    private static LinearLayout panel(final Context c, String title, final float u) {
        LinearLayout p = new LinearLayout(c) {
            final Paint bp = new Paint();
            { setWillNotDraw(false); }
            @Override protected void dispatchDraw(Canvas cv) {
                super.dispatchDraw(cv);
                bp.setStyle(Paint.Style.STROKE); bp.setStrokeWidth(3 * u); bp.setColor(0xFF5A5A5E);
                cv.drawRect(1.5f * u, 1.5f * u, getWidth() - 1.5f * u, getHeight() - 1.5f * u, bp);
            }
        };
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackground(Style.bg(c));
        int pad = (int) (30 * u);
        p.setPadding(pad, (int) (6 * u), pad, pad);
        HeaderView h = new HeaderView(c, title, false);
        h.titleU = 44f;
        p.addView(h, new LinearLayout.LayoutParams(-1, (int) (100 * u)));
        return p;
    }

    private static Dialog show(Context c, View content, float u) {
        final Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(content);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0));
        w.setLayout((int) (720 * u), ViewGroup.LayoutParams.WRAP_CONTENT);
        w.setDimAmount(0.7f);
        d.show();
        return d;
    }

    static void choose(Context c, String title, String[] opts, final Choice cb) {
        final float u = Style.u(c);
        LinearLayout p = panel(c, title, u);
        final Dialog[] holder = new Dialog[1];
        int bh = (int) (82 * u);
        final int maxH = (int) (c.getResources().getDisplayMetrics().heightPixels * 0.92f - 140 * u);
        android.widget.ScrollView sv = new android.widget.ScrollView(c) {
            @Override protected void onMeasure(int ws, int hs) {
                super.onMeasure(ws, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST));
            }
        };
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout items = new LinearLayout(c); items.setOrientation(LinearLayout.VERTICAL);
        sv.addView(items);
        p.addView(sv);
        for (int i = 0; i < opts.length; i++) {
            final int which = i;
            NButton b = new NButton(c).label(opts[i]);
            b.textFrac = 0.4f;
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (holder[0] != null) holder[0].dismiss();
                cb.chose(which);
            }});
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, bh);
            lp.topMargin = (int) (8 * u);
            items.addView(b, lp);
        }
        holder[0] = show(c, p, u);
        if (items.getChildCount() > 0) items.getChildAt(0).requestFocus();
    }

    static void input(Context c, String title, String initial, final Text cb) {
        final float u = Style.u(c);
        LinearLayout p = panel(c, title, u);
        final EditText et = new EditText(c);
        et.setText(initial); et.setSelectAllOnFocus(true); et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        et.setImeOptions(EditorInfo.IME_ACTION_DONE);
        et.setTypeface(Style.font(c)); et.setTextColor(0xFFF2F2F2);
        et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 38 * u);
        et.setBackgroundColor(0xFF0A0A0A);
        int pd = (int) (14 * u); et.setPadding(pd, pd, pd, pd);
        p.addView(et, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));
        final Dialog[] holder = new Dialog[1];
        final Runnable ok = new Runnable() { public void run() {
            String s = et.getText().toString().trim();
            holder[0].dismiss();
            cb.entered(s);
        }};
        et.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent e) { ok.run(); return true; }
        });
        NButton b = new NButton(c).label("OK");
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { ok.run(); } });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, (int) (82 * u));
        lp.topMargin = (int) (16 * u);
        p.addView(b, lp);
        holder[0] = show(c, p, u);
        holder[0].getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        et.requestFocus();
    }
}
