package com.elgrand.menu;

import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.Scroller;

/** E51 spec button screen: 2 x 3 plates per page (columns 30u, rows 18u apart).
 *  v5.2 (spec section 4, standing rule): pages are stacked top to bottom - swipe UP / DOWN
 *  (one flick or a 15% drag = one page, snap in 160 ms); with the remote, moving off the bottom
 *  row brings the next page in. */
class PagedGrid extends ViewGroup {
    static final int COLS = 2, ROWS = 3, PER = COLS * ROWS;
    interface PageListener { void page(int index, int count); }
    PageListener listener;

    private final Scroller scroller;
    private final int slop, minFling;
    private VelocityTracker vt;
    private float downX, downY, startScroll;
    private int stride() { return getHeight() + rg(); }   // one page = the grid height plus a row gap
    private boolean dragging;
    private int page;

    PagedGrid(Context c) {
        super(c);
        scroller = new Scroller(c, new DecelerateInterpolator());
        ViewConfiguration vc = ViewConfiguration.get(c);
        slop = vc.getScaledTouchSlop(); minFling = vc.getScaledMinimumFlingVelocity() * 4;
        setClipChildren(true);
    }

    int pages() { return Math.max(1, (getChildCount() + PER - 1) / PER); }
    int page() { return page; }

    private float u() { return Style.u(getContext()); }
    private int cg() { return (int) (Style.COL_GAP * u()); }
    private int rg() { return Style.homeGap(getContext()); }

    @Override protected void onMeasure(int ws, int hs) {
        int W = MeasureSpec.getSize(ws), H = MeasureSpec.getSize(hs);
        setMeasuredDimension(W, H);
        int cw = (W - cg()) / COLS, rh = (H - (ROWS - 1) * rg()) / ROWS;
        for (int i = 0; i < getChildCount(); i++)
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(rh, MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int W = r - l, H = b - t, cw = (W - cg()) / COLS, rh = (H - (ROWS - 1) * rg()) / ROWS;
        for (int i = 0; i < getChildCount(); i++) {
            int p = i / PER, k = i % PER, col = k % COLS, row = k / COLS;
            int x = col * (cw + cg()), y = p * (H + rg()) + row * (rh + rg());
            getChildAt(i).layout(x, y, x + cw, y + rh);
        }
        if (page >= pages()) page = pages() - 1;
        if (scroller.isFinished()) scrollTo(0, page * (H + rg()));
    }

    void goTo(int p, boolean animate) {
        p = Math.max(0, Math.min(pages() - 1, p));
        boolean changed = p != page;
        page = p;
        int target = p * stride();
        if (animate) { scroller.forceFinished(true); scroller.startScroll(0, getScrollY(), 0, target - getScrollY(), 160); invalidate(); }
        else { scroller.forceFinished(true); scrollTo(0, target); }
        if (listener != null && (changed || !animate)) listener.page(page, pages());
    }

    @Override public void computeScroll() {
        if (scroller.computeScrollOffset()) { scrollTo(0, scroller.getCurrY()); postInvalidateOnAnimation(); }
    }

    /** Remote / D-pad: bring the page holding the focused plate into view. */
    @Override public void requestChildFocus(View child, View focused) {
        super.requestChildFocus(child, focused);
        int i = indexOfChild(child);
        if (i >= 0 && i / PER != page) goTo(i / PER, true);
    }

    // ---------------- swipe ----------------
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY(); startScroll = getScrollY(); dragging = false;
                if (!scroller.isFinished()) { scroller.forceFinished(true); dragging = true; }
                track(e); break;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (!dragging && pages() > 1 && Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx)) dragging = true;
                track(e); break;
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                if (!dragging) release();
                break;
        }
        return dragging;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        track(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: return true;
            case MotionEvent.ACTION_MOVE: {
                float y = startScroll - (e.getY() - downY);
                float max = (pages() - 1) * stride();
                if (y < 0) y /= 3; else if (y > max) y = max + (y - max) / 3;   // gentle resistance at the ends
                scrollTo(0, (int) y);
                return true;
            }
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: {
                vt.computeCurrentVelocity(1000);
                float v = vt.getYVelocity(), moved = e.getY() - downY;
                int p = page;
                if (Math.abs(v) > minFling || Math.abs(moved) > getHeight() * 0.15f) p = moved < 0 ? page + 1 : page - 1;   // one flick = one page
                goTo(p, true);
                dragging = false; release();
                return true;
            }
        }
        return true;
    }

    private void track(MotionEvent e) { if (vt == null) vt = VelocityTracker.obtain(); vt.addMovement(e); }
    private void release() { if (vt != null) { vt.recycle(); vt = null; } }
}
